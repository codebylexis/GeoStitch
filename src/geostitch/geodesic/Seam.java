package geostitch.geodesic;

import geostitch.mesh.MeshException;
import geostitch.mesh.TriangleMesh;

import java.util.ArrayList;
import java.util.List;

/** Finds the path of mesh edges along which the surface is cut open. */
public final class Seam {
    private Seam() {}

    public static int farthestVertex(double[] f) {
        int farthest = 0;
        for (int v = 1; v < f.length; v++) {
            if (f[v] > f[farthest]) farthest = v;
        }
        return farthest;
    }

    /**
     * Path from the seed to the farthest vertex. It is traced backwards by steepest
     * descent of f, so f strictly increases along it and every row crosses it once.
     */
    public static int[] trace(TriangleMesh mesh, double[] f) {
        List<Integer> path = new ArrayList<>();
        int current = farthestVertex(f);
        path.add(current);
        while (f[current] > 0) {
            int next = -1;
            double steepest = 0;
            for (int t : mesh.trianglesAt(current)) {
                for (int w : mesh.triangle(t)) {
                    if (w == current) continue;
                    double slope = (f[current] - f[w]) / mesh.edgeLength(current, w);
                    if (slope > steepest) {
                        steepest = slope;
                        next = w;
                    }
                }
            }
            if (next < 0) throw new IllegalStateException("Distance has a local minimum away from the seed");
            current = next;
            path.add(current);
        }

        // Skip detours around a single triangle: its three corners would all lie on the seam.
        List<Integer> direct = new ArrayList<>();
        int i = path.size() - 1;
        direct.add(path.get(i));
        while (i > 0) {
            int j = 0;
            while (!mesh.adjacent(path.get(i), path.get(j))) j++;
            i = j;
            direct.add(path.get(i));
        }
        if (direct.size() < 3) {
            throw new MeshException("The mesh is too coarse: the first and last points are neighbors. Subdivide it.");
        }
        return direct.stream().mapToInt(Integer::intValue).toArray();
    }
}
