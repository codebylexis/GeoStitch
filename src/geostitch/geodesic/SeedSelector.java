package geostitch.geodesic;

import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Chooses the vertex where the first row starts. */
public final class SeedSelector {
    private SeedSelector() {}

    /** The lowest vertex. On a flat base, the vertex closest to the middle of the base. */
    public static int lowest(TriangleMesh mesh) {
        double[][] bounds = mesh.bounds();
        double limit = bounds[0][1] + 1e-6 * (bounds[1][1] - bounds[0][1]);
        List<Integer> base = new ArrayList<>();
        double[] center = new double[3];
        for (int v = 0; v < mesh.vertexCount(); v++) {
            if (mesh.position(v)[1] <= limit) {
                base.add(v);
                center = Vec3.addScaled(center, mesh.position(v), 1);
            }
        }
        return closest(mesh, base, Vec3.scale(center, 1.0 / base.size()));
    }

    /**
     * Starting points worth trying, best first: the lowest vertex, then the two ends of
     * the shape. From the ends, a long shape is worked lengthwise and rows rarely split.
     */
    public static List<Integer> candidates(TriangleMesh mesh) {
        double[][] bounds = mesh.bounds();
        int end = farthestFrom(mesh, Vec3.lerp(bounds[0], bounds[1], 0.5));
        int otherEnd = farthestFrom(mesh, mesh.position(end));
        boolean endIsLower = mesh.position(end)[1] <= mesh.position(otherEnd)[1];
        return Stream.of(lowest(mesh), endIsLower ? end : otherEnd, endIsLower ? otherEnd : end)
                .distinct().toList();
    }

    /** The vertex farthest from a point in a straight line. */
    private static int farthestFrom(TriangleMesh mesh, double[] point) {
        double[] distance = new double[mesh.vertexCount()];
        for (int v = 0; v < distance.length; v++) distance[v] = Vec3.distance(mesh.position(v), point);
        return largest(mesh, distance);
    }

    /**
     * The vertex with the largest value. Values that only differ by rounding count as equal
     * and are decided by position, so the choice does not depend on vertex order.
     */
    static int largest(TriangleMesh mesh, double[] values) {
        double limit = Arrays.stream(values).max().orElseThrow() * (1 - 1e-9);
        int best = -1;
        for (int v = 0; v < values.length; v++) {
            if (values[v] >= limit
                    && (best < 0 || Arrays.compare(mesh.position(v), mesh.position(best)) < 0)) best = v;
        }
        return best;
    }

    public static int closestTo(TriangleMesh mesh, double[] point) {
        List<Integer> all = new ArrayList<>();
        for (int v = 0; v < mesh.vertexCount(); v++) all.add(v);
        return closest(mesh, all, point);
    }

    private static int closest(TriangleMesh mesh, List<Integer> candidates, double[] point) {
        double shortest = candidates.stream().mapToDouble(v -> Vec3.distance(mesh.position(v), point))
                .min().orElseThrow();
        double[][] bounds = mesh.bounds();
        double limit = shortest + 1e-9 * Vec3.distance(bounds[0], bounds[1]);
        // As in largest(), ties are decided by position.
        return candidates.stream().filter(v -> Vec3.distance(mesh.position(v), point) <= limit)
                .min(Comparator.comparing(mesh::position, Arrays::compare)).orElseThrow();
    }
}
