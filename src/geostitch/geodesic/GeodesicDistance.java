package geostitch.geodesic;

import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Geodesic distance from one vertex by fast marching (Kimmel and Sethian, 1998).
 *
 * <p>Like Dijkstra's algorithm it settles vertices in order of distance, but a
 * vertex is also updated through the interior of a triangle: from the distances
 * at two corners the source is unfolded into the triangle's plane, and the
 * straight-line distance to the third corner follows. Paths are therefore not
 * restricted to mesh edges. Obtuse corners are handled by unfolding neighboring
 * triangles until a vertex splits the angle into two acute ones.
 */
public final class GeodesicDistance {
    private static final int MAX_UNFOLDINGS = 50;

    /** Computes the distance at {@code target} from those at a and b, in a flat triangle. */
    private record Stencil(int a, int b, int target, double ab, double aTarget, double bTarget) {}

    private record Entry(int vertex, double distance) {}

    private GeodesicDistance() {}

    public static double[] compute(TriangleMesh mesh, int seed) {
        int n = mesh.vertexCount();
        List<List<Stencil>> stencils = buildStencils(mesh);
        double[] distance = new double[n];
        Arrays.fill(distance, Double.POSITIVE_INFINITY);
        boolean[] settled = new boolean[n];
        PriorityQueue<Entry> queue = new PriorityQueue<>((p, q) -> Double.compare(p.distance, q.distance));
        distance[seed] = 0;
        queue.add(new Entry(seed, 0));

        while (!queue.isEmpty()) {
            int v = queue.poll().vertex;
            // Improved vertices are queued again instead of being removed; skip the stale entries.
            if (settled[v]) continue;
            settled[v] = true;
            for (Stencil s : stencils.get(v)) {
                if (settled[s.target]) continue;
                double candidate = distance[v] + (s.a == v ? s.aTarget : s.bTarget);
                if (settled[s.a] && settled[s.b]) {
                    candidate = Math.min(candidate, throughTriangle(s, distance[s.a], distance[s.b]));
                }
                if (candidate < distance[s.target]) {
                    distance[s.target] = candidate;
                    queue.add(new Entry(s.target, candidate));
                }
            }
        }
        return fillDips(mesh, seed, distance);
    }

    /**
     * Raises false local minima, so that every vertex has a neighbor closer to the seed.
     * They occur where unfolding gives a vertex a smaller distance than all its neighbors.
     */
    private static double[] fillDips(TriangleMesh mesh, int seed, double[] f) {
        double[] filled = new double[f.length];
        boolean[] seen = new boolean[f.length];
        PriorityQueue<Entry> queue = new PriorityQueue<>((p, q) -> Double.compare(p.distance, q.distance));
        seen[seed] = true;
        queue.add(new Entry(seed, 0));
        while (!queue.isEmpty()) {
            int v = queue.poll().vertex;
            for (int t : mesh.trianglesAt(v)) {
                for (int w : mesh.triangle(t)) {
                    if (seen[w]) continue;
                    seen[w] = true;
                    filled[w] = Math.max(f[w], filled[v] + 1e-6 * mesh.edgeLength(v, w));
                    queue.add(new Entry(w, filled[w]));
                }
            }
        }
        return filled;
    }

    /** Distance at the target along a straight ray crossing edge ab, or infinity if no ray does. */
    private static double throughTriangle(Stencil s, double da, double db) {
        // Coordinates with a at the origin, b on the x axis, the target above and the source below.
        double sx = (da * da - db * db + s.ab * s.ab) / (2 * s.ab);
        double depthSquared = da * da - sx * sx;
        // Rounding can push a source that lies exactly on the line ab slightly past it.
        if (depthSquared < -1e-12 * s.ab * s.ab) return Double.POSITIVE_INFINITY;
        double depth = Math.sqrt(Math.max(0, depthSquared));
        double tx = (s.aTarget * s.aTarget - s.bTarget * s.bTarget + s.ab * s.ab) / (2 * s.ab);
        double ty = Math.sqrt(Math.max(0, s.aTarget * s.aTarget - tx * tx));
        double crossing = sx + (tx - sx) * depth / (depth + ty);
        if (!(crossing >= 0 && crossing <= s.ab)) return Double.POSITIVE_INFINITY;
        return Math.hypot(tx - sx, ty + depth);
    }

    /** Lists, for each vertex, the stencils that use its distance. */
    private static List<List<Stencil>> buildStencils(TriangleMesh mesh) {
        List<List<Stencil>> byVertex = new ArrayList<>();
        for (int v = 0; v < mesh.vertexCount(); v++) byVertex.add(new ArrayList<>());
        for (int t = 0; t < mesh.triangleCount(); t++) {
            int[] tri = mesh.triangle(t);
            for (int k = 0; k < 3; k++) {
                int c = tri[k];
                int a = tri[(k + 1) % 3];
                int b = tri[(k + 2) % 3];
                add(byVertex, new Stencil(a, b, c,
                        mesh.edgeLength(a, b), mesh.edgeLength(a, c), mesh.edgeLength(b, c)));
                double[] ca = Vec3.sub(mesh.position(a), mesh.position(c));
                double[] cb = Vec3.sub(mesh.position(b), mesh.position(c));
                if (Vec3.dot(ca, cb) < 0) splitObtuseCorner(mesh, t, c, a, b, byVertex);
            }
        }
        return byVertex;
    }

    private static void add(List<List<Stencil>> byVertex, Stencil s) {
        byVertex.get(s.a).add(s);
        byVertex.get(s.b).add(s);
    }

    private static void splitObtuseCorner(TriangleMesh mesh, int t, int c, int a, int b,
                                          List<List<Stencil>> byVertex) {
        double[] pa = {0, 0};
        double[] pb = {mesh.edgeLength(a, b), 0};
        double[] pc = apex(pa, pb, mesh.edgeLength(a, c), mesh.edgeLength(b, c), 1);
        int left = a;
        int right = b;
        double[] pLeft = pa;
        double[] pRight = pb;
        int current = t;
        for (int step = 0; step < MAX_UNFOLDINGS; step++) {
            int[] sharing = mesh.trianglesOnEdge(left, right);
            if (sharing.length < 2) return;
            current = sharing[0] == current ? sharing[1] : sharing[0];
            int d = mesh.oppositeCorner(current, left, right);
            double[] pd = apex(pLeft, pRight, mesh.edgeLength(left, d), mesh.edgeLength(right, d), -1);
            boolean acuteWithA = dot(pd, pa, pc) > 0;
            boolean acuteWithB = dot(pd, pb, pc) > 0;
            if (acuteWithA && acuteWithB) {
                if (d == c || d == a || d == b) return;
                double cd = distance(pc, pd);
                add(byVertex, new Stencil(a, d, c, distance(pa, pd), distance(pa, pc), cd));
                add(byVertex, new Stencil(d, b, c, distance(pd, pb), cd, distance(pb, pc)));
                return;
            }
            // Keep the unfolded edge that still faces the gap between the two acute ranges.
            if (acuteWithA) {
                left = d;
                pLeft = pd;
            } else {
                right = d;
                pRight = pd;
            }
        }
    }

    /** Third corner of a planar triangle on edge pq; side +1 is left of p to q and -1 is right. */
    private static double[] apex(double[] p, double[] q, double toP, double toQ, int side) {
        double length = distance(p, q);
        double along = (toP * toP - toQ * toQ + length * length) / (2 * length);
        double away = side * Math.sqrt(Math.max(0, toP * toP - along * along));
        double ux = (q[0] - p[0]) / length;
        double uy = (q[1] - p[1]) / length;
        return new double[] {p[0] + along * ux - away * uy, p[1] + along * uy + away * ux};
    }

    private static double dot(double[] p, double[] q, double[] origin) {
        return (p[0] - origin[0]) * (q[0] - origin[0]) + (p[1] - origin[1]) * (q[1] - origin[1]);
    }

    private static double distance(double[] p, double[] q) {
        return Math.hypot(p[0] - q[0], p[1] - q[1]);
    }
}
