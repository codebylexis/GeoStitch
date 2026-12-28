package geostitch.mesh;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Merges vertices that share a position, using a hash grid keyed on rounded
 * coordinates. Rounding makes 0.0 and -0.0 the same; checking neighboring cells
 * catches close pairs that fall on either side of a cell border.
 */
final class VertexWelder {
    /** Merge distance as a fraction of the bounding-box diagonal. */
    private static final double RELATIVE_TOLERANCE = 1e-7;

    private record Cell(long x, long y, long z) {}

    private VertexWelder() {}

    /** Welds the vertices used by the triangles; unused vertices are dropped. */
    static TriangleMesh weld(List<double[]> positions, List<int[]> triangles) {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (int[] tri : triangles) {
            for (int v : tri) {
                for (int i = 0; i < 3; i++) {
                    lo[i] = Math.min(lo[i], positions.get(v)[i]);
                    hi[i] = Math.max(hi[i], positions.get(v)[i]);
                }
            }
        }
        double tolerance = Math.max(Vec3.distance(lo, hi) * RELATIVE_TOLERANCE, Double.MIN_NORMAL);

        Map<Cell, List<Integer>> grid = new HashMap<>();
        List<double[]> welded = new ArrayList<>();
        int[] remap = new int[positions.size()];
        Arrays.fill(remap, -1);
        int[][] result = new int[triangles.size()][3];
        for (int t = 0; t < result.length; t++) {
            for (int k = 0; k < 3; k++) {
                int v = triangles.get(t)[k];
                if (remap[v] < 0) {
                    remap[v] = findOrAdd(positions.get(v), lo, tolerance, grid, welded);
                }
                result[t][k] = remap[v];
            }
        }
        return new TriangleMesh(welded.toArray(new double[0][]), result);
    }

    private static int findOrAdd(double[] p, double[] origin, double tolerance,
                                 Map<Cell, List<Integer>> grid, List<double[]> welded) {
        long x = Math.round((p[0] - origin[0]) / tolerance);
        long y = Math.round((p[1] - origin[1]) / tolerance);
        long z = Math.round((p[2] - origin[2]) / tolerance);
        for (long i = x - 1; i <= x + 1; i++) {
            for (long j = y - 1; j <= y + 1; j++) {
                for (long k = z - 1; k <= z + 1; k++) {
                    for (int v : grid.getOrDefault(new Cell(i, j, k), List.of())) {
                        if (Vec3.distance(welded.get(v), p) <= tolerance) return v;
                    }
                }
            }
        }
        welded.add(p);
        grid.computeIfAbsent(new Cell(x, y, z), c -> new ArrayList<>()).add(welded.size() - 1);
        return welded.size() - 1;
    }
}
