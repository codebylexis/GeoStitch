package geostitch.mesh;

import java.util.ArrayList;
import java.util.List;

/** Splits a simple, roughly planar polygon into triangles by ear clipping. */
final class PolygonTriangulator {
    private PolygonTriangulator() {}

    /** Returns triangles as triples of the given vertex indices, or null if no valid split exists. */
    static List<int[]> triangulate(List<double[]> positions, int[] polygon) {
        if (polygon.length == 3) return List.of(polygon);

        // Newell's method: a normal that is robust for non-convex and slightly bent polygons.
        double[] normal = new double[3];
        double[] origin = positions.get(polygon[0]);
        for (int i = 0; i < polygon.length; i++) {
            double[] a = Vec3.sub(positions.get(polygon[i]), origin);
            double[] b = Vec3.sub(positions.get(polygon[(i + 1) % polygon.length]), origin);
            normal = Vec3.addScaled(normal, Vec3.cross(a, b), 1);
        }

        List<Integer> rest = new ArrayList<>();
        for (int v : polygon) rest.add(v);
        List<int[]> triangles = new ArrayList<>();
        while (rest.size() > 3) {
            int ear = findBestEar(positions, rest, normal);
            if (ear < 0) return null;
            int n = rest.size();
            triangles.add(new int[] {rest.get((ear + n - 1) % n), rest.get(ear), rest.get((ear + 1) % n)});
            rest.remove(ear);
        }
        triangles.add(new int[] {rest.get(0), rest.get(1), rest.get(2)});
        return triangles;
    }

    /** The clippable corner whose triangle is best shaped, which avoids needless slivers. */
    private static int findBestEar(List<double[]> positions, List<Integer> rest, double[] normal) {
        int n = rest.size();
        int best = -1;
        double bestQuality = 0;
        for (int i = 0; i < n; i++) {
            double[] a = positions.get(rest.get((i + n - 1) % n));
            double[] b = positions.get(rest.get(i));
            double[] c = positions.get(rest.get((i + 1) % n));
            double longest = Math.max(Vec3.distance(a, b), Math.max(Vec3.distance(b, c), Vec3.distance(c, a)));
            double quality = side(a, b, c, normal) / (longest * longest);
            if (!(quality > bestQuality)) continue;
            boolean empty = true;
            for (int j = 0; j < n && empty; j++) {
                if (j == i || j == (i + 1) % n || j == (i + n - 1) % n) continue;
                double[] p = positions.get(rest.get(j));
                empty = side(a, b, p, normal) < 0 || side(b, c, p, normal) < 0 || side(c, a, p, normal) < 0;
            }
            if (empty) {
                best = i;
                bestQuality = quality;
            }
        }
        return best;
    }

    /** Positive when p lies left of the line a-b, seen against the normal. */
    private static double side(double[] a, double[] b, double[] p, double[] normal) {
        return Vec3.dot(Vec3.cross(Vec3.sub(b, a), Vec3.sub(p, a)), normal);
    }
}
