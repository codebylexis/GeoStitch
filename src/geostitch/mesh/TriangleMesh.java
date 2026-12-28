package geostitch.mesh;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * An indexed triangle mesh. A vertex is identified by its index, never by its
 * position, so the two copies of a cut seam vertex stay distinct.
 */
public final class TriangleMesh {
    private final double[][] positions;
    private final int[][] triangles;
    private final int[][] vertexTriangles;
    private final Map<Long, int[]> edgeTriangles = new HashMap<>();
    private final double[] areas;
    private final double[][] normals;

    public TriangleMesh(double[][] positions, int[][] triangles) {
        this.positions = positions;
        this.triangles = triangles;
        this.vertexTriangles = new int[positions.length][];
        this.areas = new double[triangles.length];
        this.normals = new double[triangles.length][];

        List<List<Integer>> incident = new ArrayList<>();
        for (int v = 0; v < positions.length; v++) incident.add(new ArrayList<>());
        for (int t = 0; t < triangles.length; t++) {
            int[] tri = triangles[t];
            double[] n = Vec3.cross(
                    Vec3.sub(positions[tri[1]], positions[tri[0]]),
                    Vec3.sub(positions[tri[2]], positions[tri[0]]));
            double length = Vec3.norm(n);
            areas[t] = length / 2;
            normals[t] = length > 0 ? Vec3.scale(n, 1 / length) : new double[3];
            for (int k = 0; k < 3; k++) {
                incident.get(tri[k]).add(t);
                int triangle = t;
                edgeTriangles.merge(edgeKey(tri[k], tri[(k + 1) % 3]), new int[] {triangle},
                        TriangleMesh::concat);
            }
        }
        for (int v = 0; v < positions.length; v++) {
            vertexTriangles[v] = incident.get(v).stream().mapToInt(Integer::intValue).toArray();
        }
    }

    private static int[] concat(int[] a, int[] b) {
        int[] joined = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, joined, a.length, b.length);
        return joined;
    }

    /** Key identifying the undirected edge between two vertices. */
    public static long edgeKey(int a, int b) {
        return ((long) Math.min(a, b) << 32) | Math.max(a, b);
    }

    public static int edgeStart(long key) {
        return (int) (key >>> 32);
    }

    public static int edgeEnd(long key) {
        return (int) key;
    }

    public int vertexCount() {
        return positions.length;
    }

    public int triangleCount() {
        return triangles.length;
    }

    public double[] position(int vertex) {
        return positions[vertex];
    }

    /** The three corner indices of a triangle. Callers must not modify the array. */
    public int[] triangle(int t) {
        return triangles[t];
    }

    public int[] trianglesAt(int vertex) {
        return vertexTriangles[vertex];
    }

    /** Triangles sharing an edge, empty if the vertices are not adjacent. */
    public int[] trianglesOnEdge(int a, int b) {
        return edgeTriangles.getOrDefault(edgeKey(a, b), new int[0]);
    }

    /** Every edge mapped to its triangles. */
    public Map<Long, int[]> edges() {
        return edgeTriangles;
    }

    public boolean adjacent(int a, int b) {
        return edgeTriangles.containsKey(edgeKey(a, b));
    }

    public double area(int t) {
        return areas[t];
    }

    /** Unit normal, or the zero vector for a triangle without area. */
    public double[] normal(int t) {
        return normals[t];
    }

    public double edgeLength(int a, int b) {
        return Vec3.distance(positions[a], positions[b]);
    }

    /** The corner of triangle t that is neither a nor b. */
    public int oppositeCorner(int t, int a, int b) {
        for (int v : triangles[t]) {
            if (v != a && v != b) return v;
        }
        throw new IllegalArgumentException("Triangle " + t + " repeats a vertex");
    }

    /**
     * Gradients of the three linear hat functions on triangle t. With corners
     * p0, p1, p2, unit normal u and area A,
     * grad(phi_k) = u x (p[k+2] - p[k+1]) / (2A), indices modulo 3.
     */
    public double[][] hatGradients(int t) {
        int[] tri = triangles[t];
        double[][] gradients = new double[3][];
        for (int k = 0; k < 3; k++) {
            double[] edge = Vec3.sub(positions[tri[(k + 2) % 3]], positions[tri[(k + 1) % 3]]);
            gradients[k] = Vec3.scale(Vec3.cross(normals[t], edge), 1 / (2 * areas[t]));
        }
        return gradients;
    }

    /** Gradient on triangle t of the piecewise-linear function with the given vertex values. */
    public double[] gradient(int t, double[] values) {
        double[][] hats = hatGradients(t);
        double[] sum = new double[3];
        for (int k = 0; k < 3; k++) sum = Vec3.addScaled(sum, hats[k], values[triangles[t][k]]);
        return sum;
    }

    /** Lower and upper corners of the bounding box. */
    public double[][] bounds() {
        double[] lo = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        double[] hi = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (double[] p : positions) {
            for (int i = 0; i < 3; i++) {
                lo[i] = Math.min(lo[i], p[i]);
                hi[i] = Math.max(hi[i], p[i]);
            }
        }
        return new double[][] {lo, hi};
    }
}
