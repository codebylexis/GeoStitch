package geostitch;

import geostitch.geodesic.GeodesicDistance;
import geostitch.geodesic.LimbFinder;
import geostitch.geodesic.Seam;
import geostitch.geodesic.SeedSelector;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.PatternException;
import geostitch.pattern.Row;
import geostitch.pattern.UnsuitableStartException;
import geostitch.solver.Solver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.logging.Logger;

/**
 * The complete result for a model: one piece, or a body and limbs that are sewn together.
 * The body comes first.
 */
public record Assembly(List<Part> parts) {
    private static final Logger LOG = Logger.getLogger(Assembly.class.getName());
    private static final int MAX_LIMBS = 16;
    /** Rows of the whole model when no stitch height is given and it has several parts. */
    private static final int DEFAULT_ROWS = 30;

    /** How clearly a joint has to stand out. If a split does not work, the next value is tried. */
    private static final double[] JOINT_GROWTH = {1.1, 1.2};

    /**
     * @param result the piece, in the coordinates of the model
     * @param seam   where the piece is sewn on; null for the body
     */
    public record Part(Parameterization result, Joint seam) {
        public boolean open() {
            return seam != null;
        }
    }

    /**
     * Where a limb is sewn on. All numbers start at 1.
     *
     * @param part     the part it is sewn to
     * @param firstRow lowest row of that part under the edge of the limb
     * @param lastRow  highest row under the edge
     * @param row      row under the middle of the opening; outside of firstRow to lastRow if the limb
     *                 covers the start or the gathered end of the other part
     * @param stitch   stitch of that row under the middle of the opening
     */
    public record Joint(int part, int firstRow, int lastRow, int row, int stitch) {}

    /** Parameters as in {@link Parameterization#compute}. Shapes that branch are split into parts. */
    public static Assembly compute(TriangleMesh mesh, double[] seedPoint,
                                   Double stitchWidth, Double stitchHeight, Solver solver) {
        try {
            return new Assembly(List.of(new Part(
                    Parameterization.compute(mesh, seedPoint, stitchWidth, stitchHeight, solver), null)));
        } catch (UnsuitableStartException e) {
            return split(mesh, seedPoint != null, stitchWidth, stitchHeight, solver, e);
        }
    }

    private static Assembly split(TriangleMesh mesh, boolean seedGiven, Double stitchWidth, Double stitchHeight,
                                  Solver solver, UnsuitableStartException reason) {
        double height = stitchHeight != null ? stitchHeight : defaultHeight(mesh);
        double width = stitchWidth != null ? stitchWidth : height;
        PatternException problem = reason;
        for (double growth : JOINT_GROWTH) {
            try {
                Assembly result = split(mesh, width, height, growth, solver);
                if (result == null) continue;
                if (seedGiven) LOG.warning("--seed was ignored, because the model was split into parts.");
                LOG.info("The shape branches and was split into " + result.parts.size() + " parts.");
                return result;
            } catch (PatternException e) {
                problem = e;
            }
        }
        throw new PatternException(problem.getMessage() + " The model could not be split into parts automatically. "
                + "Split it in a 3D editor and make one pattern for each part.");
    }

    /** Returns null if there are no limbs. */
    private static Assembly split(TriangleMesh mesh, double width, double height, double growth, Solver solver) {
        // Cut off every limb, even if the body would work sooner: then arms and ears come in equal pairs.
        List<LimbFinder.Limb> limbs = new ArrayList<>();
        TriangleMesh body = cutLimbs(mesh, height, limbs, growth, false);
        if (limbs.isEmpty()) return null;
        Parameterization main;
        try {
            main = computeBody(body, width, height, solver);
        } catch (UnsuitableStartException e) {
            // What is left at the joints can be in the way.
            body = cutLimbs(body, height, limbs, growth, true);
            main = computeBody(body, width, height, solver);
        }
        // Largest first, which also puts the two of a pair next to each other.
        limbs.sort(Comparator.comparingDouble(LimbFinder.Limb::area).reversed());

        List<Parameterization> results = new ArrayList<>(List.of(main));
        for (LimbFinder.Limb limb : limbs) {
            results.add(Parameterization.computeOpen(limb.mesh(), limb.tip(), limb.length(), width, height, solver));
        }
        List<Part> parts = new ArrayList<>(List.of(new Part(main, null)));
        for (int i = 0; i < limbs.size(); i++) {
            parts.add(new Part(results.get(i + 1), joint(results, i + 1, limbs.get(i))));
        }
        return new Assembly(List.copyOf(parts));
    }

    /** Adds the limbs of a mesh to the list and returns the rest of it. */
    private static TriangleMesh cutLimbs(TriangleMesh mesh, double rowHeight, List<LimbFinder.Limb> limbs,
                                         double growth, boolean stubs) {
        TriangleMesh rest = mesh;
        while (limbs.size() < MAX_LIMBS) {
            LimbFinder.Limb limb = LimbFinder.find(rest, rowHeight, limbs, growth, stubs);
            if (limb == null) break;
            limbs.add(limb);
            rest = limb.body();
        }
        return rest;
    }

    /** Starts below the middle if possible, because the lowest point can be the edge of a leg's joint. */
    private static Parameterization computeBody(TriangleMesh body, double width, double height, Solver solver) {
        double[] center = new double[3];
        double area = 0;
        for (int t = 0; t < body.triangleCount(); t++) {
            for (int v : body.triangle(t)) center = Vec3.addScaled(center, body.position(v), body.area(t) / 3);
            area += body.area(t);
        }
        center = Vec3.scale(center, 1 / area);
        double[] start = null;
        double lowest = Double.MAX_VALUE;
        for (int v = 0; v < body.vertexCount(); v++) {
            double[] p = body.position(v);
            // Being in the middle matters more than being low.
            double score = p[1] + 3 * Math.hypot(p[0] - center[0], p[2] - center[2]);
            if (score < lowest) {
                lowest = score;
                start = p;
            }
        }
        try {
            return Parameterization.compute(body, start, width, height, solver);
        } catch (PatternException e) {
            return Parameterization.compute(body, null, width, height, solver);
        }
    }

    private static double defaultHeight(TriangleMesh mesh) {
        double[] f = GeodesicDistance.compute(mesh, SeedSelector.lowest(mesh));
        return f[Seam.farthestVertex(mesh, f)] / (DEFAULT_ROWS + 0.5);
    }

    private record Place(double distance, int row, int stitch) {}

    /** Finds the part that lies under the opening of a limb, and the stitches there. */
    private static Joint joint(List<Parameterization> parts, int limbIndex, LimbFinder.Limb limb) {
        double[] middle = limb.jointCenter();
        Joint best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < parts.size(); i++) {
            if (i == limbIndex) continue;
            TreeSet<Integer> rows = new TreeSet<>();
            double distance = 0;
            for (double[] p : limb.joint()) {
                Place place = closest(parts.get(i), p);
                rows.add(place.row);
                distance += place.distance;
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                Place center = closest(parts.get(i), middle);
                best = new Joint(i + 1, rows.first(), rows.last(), center.row, center.stitch);
            }
        }
        return best;
    }

    private static Place closest(Parameterization part, double[] point) {
        Place best = null;
        for (int r = 0; r < part.pattern().rowCount(); r++) {
            Row row = part.rows().get(r);
            double g = row.closest(point);
            double distance = Vec3.distance(row.at(g).position(), point);
            if (best == null || distance < best.distance) {
                int count = part.pattern().stitches(r);
                int stitch = (int) Math.min(count - 1, Math.floor(g / row.length() * count));
                best = new Place(distance, r + 1, Math.max(0, stitch) + 1);
            }
        }
        return best;
    }

    public int totalRows() {
        return parts.stream().mapToInt(p -> p.result.pattern().rowCount()).sum();
    }

    public int totalStitches() {
        return parts.stream().mapToInt(p -> p.result.pattern().totalStitches()).sum();
    }

    /** Remarks about instructions that are hard to crochet. */
    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            String prefix = parts.size() == 1 ? "" : "Part " + (i + 1) + ": ";
            for (String warning : parts.get(i).result.pattern().warnings()) warnings.add(prefix + warning);
        }
        return warnings;
    }
}
