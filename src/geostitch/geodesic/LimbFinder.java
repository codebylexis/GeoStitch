package geostitch.geodesic;

import geostitch.mesh.MeshCutter;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Finds parts that stick out of a shape, such as arms and ears, and cuts them off.
 *
 * <p>The tip of a limb is a point farther from the start than everything around it. From
 * the tip, curves of equal distance run around the limb. Going outwards, the squared length
 * of the curve divided by the area inside falls along the limb, because the area grows while
 * the curve stays about as long. Beyond the joint, the curve quickly gets longer and the
 * ratio rises again. The limb is cut off where the ratio is smallest. On a ball without
 * limbs the ratio only falls, from 4 pi at the tip to 2 pi at the equator.
 */
public final class LimbFinder {
    /** Limbs shorter than this many times the detail are left on the body. */
    private static final int MIN_LENGTH = 2;
    /** Tips that rise by less than this many times the detail are roughness of the surface. */
    private static final double MIN_RISE = 0.5;
    /** Largest ratio at a joint; shallow bumps have more. */
    private static final double MAX_RATIO = 7.5;
    /** Limbs whose area and joint differ by less than this fraction at equal length are made alike. */
    private static final double PAIR_TOLERANCE = 0.2;
    /** Largest difference between the lengths found for such a pair, in multiples of the detail. */
    private static final double PAIR_LENGTH = 2.5;

    /**
     * @param mesh     the limb, closed with a flat cap at the joint
     * @param tip      the point where it starts
     * @param length   distance from the tip to the joint
     * @param around   length of the joint
     * @param area     area of the limb without the cap
     * @param joint    points of the curve along which it was cut off
     * @param body     the rest of the shape, closed with a flat cap
     */
    public record Limb(TriangleMesh mesh, double[] tip, double length, double around, double area,
                       List<double[]> joint, TriangleMesh body) {
        public double[] jointCenter() {
            double[] center = new double[3];
            for (double[] p : joint) center = Vec3.addScaled(center, p, 1.0 / joint.size());
            return center;
        }
    }

    private record Joint(int tip, double[] distance, double level, double around, double area) {}

    private LimbFinder() {}

    /**
     * The smallest limb, or null if there is none. Small ones come first because they can sit on larger ones.
     *
     * @param rowHeight limbs are cut off after whole rows
     * @param detail  size of the smallest features to look at, at least the row height. If this does not
     *                depend on the stitches, the same model is split in the same way at every size
     * @param earlier limbs that were already cut off; a similar one gets the same length
     * @param growth  factor by which the ratio has to grow beyond the joint; more than 1
     * @param stubs   whether to cut off what is left of an earlier limb at its joint, too
     */
    public static Limb find(TriangleMesh mesh, double rowHeight, double detail, List<Limb> earlier,
                            double growth, boolean stubs) {
        List<Joint> joints = new ArrayList<>();
        for (int tip : tips(mesh, MIN_RISE * detail)) {
            Joint joint = joint(mesh, tip, rowHeight, detail, growth);
            if (joint != null && (stubs || !isStub(mesh, joint, earlier))) joints.add(joint);
        }
        joints.sort(Comparator.comparingDouble(Joint::area));
        for (Joint joint : joints) {
            Limb limb = cut(mesh, joint);
            if (limb == null) continue;
            // The tip depends on where the distances were measured from. The point opposite the
            // joint does not, so that a left and a right arm start at the same place.
            double[] fromJoint = GeodesicDistance.compute(limb.mesh,
                    SeedSelector.closestTo(limb.mesh, limb.jointCenter()));
            double[] opposite = limb.mesh.position(Seam.farthestVertex(limb.mesh, fromJoint));
            Joint centered = joint(mesh, SeedSelector.closestTo(mesh, opposite), rowHeight, detail, growth);
            if (centered == null || centered.area > 1.5 * joint.area) return limb;
            Limb better = cut(mesh, likeEarlier(mesh, centered, detail, earlier));
            if (better == null) better = cut(mesh, centered);
            return better != null ? better : limb;
        }
        return null;
    }

    /** Whether a limb starts in the opening of an earlier one and is not much larger, as a head with ears would be. */
    private static boolean isStub(TriangleMesh mesh, Joint joint, List<Limb> earlier) {
        for (Limb limb : earlier) {
            double[] center = limb.jointCenter();
            double radius = limb.joint.stream().mapToDouble(p -> Vec3.distance(p, center)).max().orElseThrow();
            if (Vec3.distance(mesh.position(joint.tip), center) < 1.2 * radius
                    && joint.area < 2 * limb.area) return true;
        }
        return false;
    }

    /** The same joint, or one at the length of an earlier limb if that makes both alike. */
    private static Joint likeEarlier(TriangleMesh mesh, Joint joint, double detail, List<Limb> earlier) {
        for (Limb limb : earlier) {
            if (Math.abs(limb.length - joint.level) > PAIR_LENGTH * detail) continue;
            double[] measured = lengthAndArea(mesh, joint.distance, limb.length);
            if (Math.abs(measured[0] / limb.around - 1) < PAIR_TOLERANCE
                    && Math.abs(measured[1] / limb.area - 1) < PAIR_TOLERANCE) {
                return new Joint(joint.tip, joint.distance, limb.length, measured[0], measured[1]);
            }
        }
        return joint;
    }

    private static Limb cut(TriangleMesh mesh, Joint joint) {
        MeshCutter.Halves halves = MeshCutter.cut(mesh, joint.distance, joint.level);
        return halves == null ? null : new Limb(halves.inside(), mesh.position(joint.tip), joint.level,
                joint.around, joint.area, halves.curve(), halves.outside());
    }

    /** The first joint on the way outwards from a tip, or null. */
    private static Joint joint(TriangleMesh mesh, int tip, double rowHeight, double detail, double growth) {
        double totalArea = 0;
        for (int t = 0; t < mesh.triangleCount(); t++) totalArea += mesh.area(t);
        double[] distance = GeodesicDistance.compute(mesh, tip);
        double longest = Arrays.stream(distance).max().orElseThrow();
        // A limb must not branch itself.
        double split = firstSplit(mesh, distance, MIN_RISE * detail);
        double smallest = Double.POSITIVE_INFINITY;
        Joint joint = null;
        boolean rising = false;
        for (int i = MIN_LENGTH; i * detail < longest; i++) {
            double[] measured = lengthAndArea(mesh, distance, i * detail);
            double ratio = measured[0] * measured[0] / measured[1];
            if (ratio < smallest) {
                smallest = ratio;
                rising = false;
                joint = new Joint(tip, distance, i * detail, measured[0], measured[1]);
            } else if (smallest <= MAX_RATIO && (rising || ratio > growth * smallest)) {
                // Look one step further: if the ratio falls again, this was only roughness.
                if (!rising) {
                    rising = true;
                    continue;
                }
                if (joint.level >= split || joint.area >= totalArea / 2) return null;
                // Cut after whole rows, so that nothing is lost at the joint and pairs come out equal.
                double level = Math.rint(joint.level / rowHeight) * rowHeight;
                double[] rounded = lengthAndArea(mesh, distance, level);
                return new Joint(tip, distance, level, rounded[0], rounded[1]);
            }
        }
        return null;
    }

    /** Local maxima of the distance from the lowest point that rise clearly above their surroundings, and both ends. */
    private static List<Integer> tips(TriangleMesh mesh, double minRise) {
        int start = SeedSelector.lowest(mesh);
        double[] f = GeodesicDistance.compute(mesh, start);
        List<Integer> tips = new ArrayList<>(List.of(start, Seam.farthestVertex(mesh, f)));
        for (Peak peak : peaks(mesh, f, minRise)) if (!tips.contains(peak.vertex)) tips.add(peak.vertex);
        return tips;
    }

    /** Where the curves of equal distance first split into separate loops. */
    private static double firstSplit(TriangleMesh mesh, double[] distance, double minRise) {
        return peaks(mesh, distance, minRise).stream().mapToDouble(Peak::base).min().orElse(Double.POSITIVE_INFINITY);
    }

    /** @param base value at which the surroundings of the peak meet those of a higher one */
    private record Peak(int vertex, double base) {}

    /** All local maxima that rise by more than minRise above their base, except the highest one. */
    private static List<Peak> peaks(TriangleMesh mesh, double[] f, double minRise) {
        List<Peak> peaks = new ArrayList<>();
        // Add the vertices from far to near. Every maximum starts an island; where two islands
        // meet, the lower one ends.
        int[] order = IntStream.range(0, f.length).boxed()
                .sorted(Comparator.comparingDouble((Integer v) -> -f[v])).mapToInt(Integer::intValue).toArray();
        int[] island = new int[f.length];
        Arrays.fill(island, -1);
        for (int v : order) {
            island[v] = v;
            for (int t : mesh.trianglesAt(v)) {
                for (int w : mesh.triangle(t)) {
                    if (island[w] < 0) continue;
                    int a = peak(island, v);
                    int b = peak(island, w);
                    if (a == b) continue;
                    int lower = f[a] < f[b] || (f[a] == f[b] && a == v) ? a : b;
                    if (f[lower] - f[v] > minRise) peaks.add(new Peak(lower, f[v]));
                    island[lower] = lower == a ? b : a;
                }
            }
        }
        return peaks;
    }

    private static int peak(int[] island, int v) {
        while (island[v] != v) {
            island[v] = island[island[v]];
            v = island[v];
        }
        return v;
    }

    /** Length of a level curve and the area where the values are below the level. */
    private static double[] lengthAndArea(TriangleMesh mesh, double[] values, double level) {
        double length = 0;
        double area = 0;
        for (int t = 0; t < mesh.triangleCount(); t++) {
            int[] tri = mesh.triangle(t);
            int below = 0;
            for (int v : tri) if (values[v] < level) below++;
            if (below == 0) continue;
            if (below == 3) {
                area += mesh.area(t);
                continue;
            }
            // The corner that is alone on its side, and the curve across the triangle.
            int k = 0;
            while ((values[tri[k]] < level) != (below == 1)) k++;
            int a = tri[k];
            double s = (level - values[a]) / (values[tri[(k + 1) % 3]] - values[a]);
            double u = (level - values[a]) / (values[tri[(k + 2) % 3]] - values[a]);
            length += Vec3.distance(Vec3.lerp(mesh.position(a), mesh.position(tri[(k + 1) % 3]), s),
                    Vec3.lerp(mesh.position(a), mesh.position(tri[(k + 2) % 3]), u));
            area += mesh.area(t) * (below == 1 ? s * u : 1 - s * u);
        }
        return new double[] {length, area};
    }
}
