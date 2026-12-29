package geostitch.mesh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.logging.Logger;

/**
 * Splits long edges at their midpoints without changing the surface.
 *
 * <p>The longest edge of the mesh is always split first, together with the two
 * triangles next to it. It is then the longest edge of both, which keeps the
 * angles of the new triangles from degenerating (Rivara, 1984).
 */
public final class MeshRefiner {
    private static final Logger LOG = Logger.getLogger(MeshRefiner.class.getName());

    /** Refinement stops here, so that tiny stitches cannot exhaust the memory. */
    private static final int MAX_VERTICES = 60_000;

    private record Edge(long key, double length) {}

    private final List<double[]> positions = new ArrayList<>();
    private final List<int[]> triangles = new ArrayList<>();
    private final Map<Long, int[]> edges = new HashMap<>();
    private final PriorityQueue<Edge> longest = new PriorityQueue<>((p, q) -> {
        int byLength = Double.compare(q.length, p.length);
        return byLength != 0 ? byLength : Long.compare(p.key, q.key);
    });

    private MeshRefiner(TriangleMesh mesh) {
        for (int v = 0; v < mesh.vertexCount(); v++) positions.add(mesh.position(v));
        for (int t = 0; t < mesh.triangleCount(); t++) triangles.add(mesh.triangle(t).clone());
        mesh.edges().forEach((key, sharing) -> edges.put(key, sharing.clone()));
    }

    /**
     * Refines a closed mesh until no edge is longer than {@code maxEdge}. Existing
     * vertices keep their index and position.
     */
    public static TriangleMesh refine(TriangleMesh mesh, double maxEdge) {
        MeshRefiner refiner = new MeshRefiner(mesh);
        for (long key : mesh.edges().keySet()) refiner.enqueue(key, maxEdge);
        if (refiner.longest.isEmpty()) return mesh;
        while (!refiner.longest.isEmpty() && refiner.positions.size() < MAX_VERTICES) {
            refiner.split(refiner.longest.poll().key, maxEdge);
        }
        if (!refiner.longest.isEmpty()) {
            LOG.warning(String.format(Locale.ROOT, "Stopped splitting triangles at %d vertices. The longest edge is "
                    + "%.3g instead of %.3g, so rows may be less accurate. Use larger stitches to avoid this.",
                    MAX_VERTICES, refiner.longest.peek().length, maxEdge));
        }
        return new TriangleMesh(refiner.positions.toArray(new double[0][]),
                refiner.triangles.toArray(new int[0][]));
    }

    private void enqueue(long key, double maxEdge) {
        double length = Vec3.distance(positions.get(TriangleMesh.edgeStart(key)),
                positions.get(TriangleMesh.edgeEnd(key)));
        if (length > maxEdge) longest.add(new Edge(key, length));
    }

    private void split(long key, double maxEdge) {
        int a = TriangleMesh.edgeStart(key);
        int b = TriangleMesh.edgeEnd(key);
        int m = positions.size();
        positions.add(Vec3.lerp(positions.get(a), positions.get(b), 0.5));
        int[] sharing = edges.remove(key);
        int[] halves = new int[sharing.length];
        for (int i = 0; i < sharing.length; i++) {
            // The old triangle keeps corner a, the new one gets corner b.
            int t = sharing[i];
            int half = triangles.size();
            halves[i] = half;
            int[] original = triangles.get(t);
            int[] copy = original.clone();
            int c = -1;
            for (int k = 0; k < 3; k++) {
                if (original[k] == b) {
                    original[k] = m;
                } else if (original[k] == a) {
                    copy[k] = m;
                } else {
                    c = original[k];
                }
            }
            triangles.add(copy);
            int[] side = edges.get(TriangleMesh.edgeKey(b, c));
            for (int k = 0; k < side.length; k++) if (side[k] == t) side[k] = half;
            addEdge(m, c, new int[] {t, half}, maxEdge);
        }
        addEdge(a, m, sharing, maxEdge);
        addEdge(m, b, halves, maxEdge);
    }

    private void addEdge(int a, int b, int[] sharing, double maxEdge) {
        long key = TriangleMesh.edgeKey(a, b);
        edges.put(key, sharing);
        enqueue(key, maxEdge);
    }
}
