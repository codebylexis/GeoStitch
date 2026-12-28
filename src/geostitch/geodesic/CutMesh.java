package geostitch.geodesic;

import geostitch.mesh.TriangleMesh;

import java.util.Arrays;

/**
 * A mesh cut open along the seam. Every seam vertex except the two ends exists
 * twice: the original on the start side, where g = 0, and a copy on the end
 * side, where g is free and becomes the length of the row.
 */
public final class CutMesh {
    private final TriangleMesh mesh;
    private final int[] startSide;
    private final int[] endSide;
    private final double[] f;

    private CutMesh(TriangleMesh mesh, int[] startSide, int[] endSide, double[] f) {
        this.mesh = mesh;
        this.startSide = startSide;
        this.endSide = endSide;
        this.f = f;
    }

    /** Cuts a closed, outward-facing mesh along a path of edges and extends f to the copies. */
    public static CutMesh cut(TriangleMesh closed, int[] path, double[] f) {
        int n = closed.vertexCount();
        int copies = path.length - 2;
        double[][] positions = new double[n + copies][];
        for (int v = 0; v < n; v++) positions[v] = closed.position(v);
        double[] cutF = Arrays.copyOf(f, n + copies);
        int[][] triangles = new int[closed.triangleCount()][];
        for (int t = 0; t < triangles.length; t++) triangles[t] = closed.triangle(t).clone();

        int[] endSide = path.clone();
        for (int i = 1; i <= copies; i++) {
            int v = path[i];
            int copy = n + i - 1;
            endSide[i] = copy;
            positions[copy] = closed.position(v);
            cutF[copy] = f[v];

            // Walk around v from the previous seam vertex to the next one. With outward-facing
            // triangles this covers the right of the path, where rows end: g grows along
            // normal x grad(f), which points left.
            int from = path[i - 1];
            while (from != path[i + 1]) {
                int t = triangleWithDirectedEdge(closed, v, from);
                for (int k = 0; k < 3; k++) {
                    if (closed.triangle(t)[k] == v) triangles[t][k] = copy;
                }
                from = closed.oppositeCorner(t, v, from);
            }
        }
        return new CutMesh(new TriangleMesh(positions, triangles), path.clone(), endSide, cutF);
    }

    private static int triangleWithDirectedEdge(TriangleMesh mesh, int a, int b) {
        for (int t : mesh.trianglesOnEdge(a, b)) {
            int[] tri = mesh.triangle(t);
            for (int k = 0; k < 3; k++) {
                if (tri[k] == a && tri[(k + 1) % 3] == b) return t;
            }
        }
        throw new IllegalArgumentException("Mesh is not closed and consistently oriented");
    }

    public TriangleMesh mesh() {
        return mesh;
    }

    /** Seam vertices from seed to farthest vertex on the side where rows start. */
    public int[] startSide() {
        return startSide;
    }

    /** The same vertices on the side where rows end; both ends are shared with the start side. */
    public int[] endSide() {
        return endSide;
    }

    /** Geodesic distance for every vertex of the cut mesh. */
    public double[] f() {
        return f;
    }
}
