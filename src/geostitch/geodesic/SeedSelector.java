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
        int farthest = 0;
        for (int v = 1; v < mesh.vertexCount(); v++) {
            if (Vec3.distance(mesh.position(v), point) > Vec3.distance(mesh.position(farthest), point)) farthest = v;
        }
        return farthest;
    }

    public static int closestTo(TriangleMesh mesh, double[] point) {
        List<Integer> all = new ArrayList<>();
        for (int v = 0; v < mesh.vertexCount(); v++) all.add(v);
        return closest(mesh, all, point);
    }

    private static int closest(TriangleMesh mesh, List<Integer> candidates, double[] point) {
        // Ties are broken by position so the choice does not depend on vertex order.
        return candidates.stream().min(Comparator
                .comparingDouble((Integer v) -> Vec3.distance(mesh.position(v), point))
                .thenComparing(mesh::position, Arrays::compare)).orElseThrow();
    }
}
