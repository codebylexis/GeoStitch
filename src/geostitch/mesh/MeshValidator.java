package geostitch.mesh;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;

/**
 * Checks that a mesh is a single closed surface without handles (a deformed
 * sphere), which is what the seam cut and the rows rely on.
 */
public final class MeshValidator {
    /** Smallest accepted ratio of twice the area to the squared longest edge. */
    private static final double MIN_TRIANGLE_QUALITY = 1e-10;

    private MeshValidator() {}

    /** Returns the mesh with all triangles facing outward, or throws a MeshException saying what is wrong. */
    public static TriangleMesh validate(TriangleMesh mesh) {
        if (mesh.triangleCount() == 0) throw new MeshException("The mesh has no triangles.");
        checkAreas(mesh);
        checkEdges(mesh);
        checkVertexFans(mesh);
        TriangleMesh oriented = orientAndCheckConnected(mesh);
        int euler = mesh.vertexCount() - mesh.edges().size() + mesh.triangleCount();
        if (euler != 2) {
            throw new MeshException("The mesh has " + (2 - euler) / 2
                    + " handle(s), like a donut or a mug. Only shapes without handles are supported.");
        }
        return oriented;
    }

    private static void checkAreas(TriangleMesh mesh) {
        int bad = 0;
        for (int t = 0; t < mesh.triangleCount(); t++) {
            int[] tri = mesh.triangle(t);
            double longest = Math.max(mesh.edgeLength(tri[0], tri[1]),
                    Math.max(mesh.edgeLength(tri[1], tri[2]), mesh.edgeLength(tri[2], tri[0])));
            if (!(2 * mesh.area(t) > MIN_TRIANGLE_QUALITY * longest * longest)) bad++;
        }
        if (bad > 0) {
            throw new MeshException("The mesh has " + bad
                    + " zero-area triangle(s). Merge duplicate vertices and remove degenerate faces.");
        }
    }

    private static void checkEdges(TriangleMesh mesh) {
        int open = 0;
        int crowded = 0;
        for (int[] triangles : mesh.edges().values()) {
            if (triangles.length == 1) open++;
            if (triangles.length > 2) crowded++;
        }
        if (crowded > 0) {
            throw new MeshException("The mesh is not manifold: " + crowded
                    + " edge(s) belong to more than two triangles.");
        }
        if (open > 0) {
            throw new MeshException("The mesh is not closed: " + open
                    + " edge(s) border a hole. Fill the holes first.");
        }
    }

    /** On a manifold, the triangles around each vertex form a single ring. */
    private static void checkVertexFans(TriangleMesh mesh) {
        for (int v = 0; v < mesh.vertexCount(); v++) {
            int[] incident = mesh.trianglesAt(v);
            Set<Integer> reached = new HashSet<>();
            Deque<Integer> pending = new ArrayDeque<>();
            pending.add(incident[0]);
            reached.add(incident[0]);
            while (!pending.isEmpty()) {
                for (int w : mesh.triangle(pending.remove())) {
                    if (w == v) continue;
                    for (int next : mesh.trianglesOnEdge(v, w)) {
                        if (reached.add(next)) pending.add(next);
                    }
                }
            }
            if (reached.size() != incident.length) {
                throw new MeshException("The mesh is not manifold: separate parts touch at the single point "
                        + Arrays.toString(mesh.position(v)) + ".");
            }
        }
    }

    private static TriangleMesh orientAndCheckConnected(TriangleMesh mesh) {
        int n = mesh.triangleCount();
        int[][] oriented = new int[n][];
        Deque<Integer> pending = new ArrayDeque<>();
        oriented[0] = mesh.triangle(0).clone();
        pending.add(0);
        int reached = 1;
        while (!pending.isEmpty()) {
            int[] tri = oriented[pending.remove()];
            for (int k = 0; k < 3; k++) {
                int a = tri[k];
                int b = tri[(k + 1) % 3];
                for (int next : mesh.trianglesOnEdge(a, b)) {
                    if (oriented[next] == null) {
                        // The neighbor has to run along the shared edge in the opposite direction.
                        oriented[next] = new int[] {b, a, mesh.oppositeCorner(next, a, b)};
                        pending.add(next);
                        reached++;
                    }
                }
            }
        }
        if (reached < n) {
            throw new MeshException("The mesh has several disconnected parts (" + reached + " of " + n
                    + " triangles are connected). Export one part at a time.");
        }
        Set<Long> directed = new HashSet<>();
        double volume = 0;
        double[] origin = mesh.position(0);
        for (int[] tri : oriented) {
            for (int k = 0; k < 3; k++) {
                if (!directed.add(((long) tri[k] << 32) | tri[(k + 1) % 3])) {
                    throw new MeshException("The mesh has no consistent inside and outside.");
                }
            }
            volume += Vec3.dot(Vec3.sub(mesh.position(tri[0]), origin), Vec3.cross(
                    Vec3.sub(mesh.position(tri[1]), origin), Vec3.sub(mesh.position(tri[2]), origin)));
        }
        double[][] positions = new double[mesh.vertexCount()][];
        for (int v = 0; v < positions.length; v++) positions[v] = mesh.position(v);
        if (volume < 0) {
            for (int[] tri : oriented) {
                int swap = tri[1];
                tri[1] = tri[2];
                tri[2] = swap;
            }
        }
        return new TriangleMesh(positions, oriented);
    }
}
