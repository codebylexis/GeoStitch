package geostitch.mesh;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Removes detail that is much finer than a stitch, by merging the ends of short edges.
 *
 * <p>The shortest edge goes first. One of its ends is moved onto the other, so all
 * remaining vertices lie on the original surface. A merge is skipped if it would change
 * the topology, turn a triangle noticeably (which keeps creases) or create a long edge.
 */
public final class MeshSimplifier {
    /** Cosine of the largest angle by which one merge may turn a triangle. */
    private static final double MIN_NORMAL_AGREEMENT = 0.9;
    private static final double MIN_QUALITY = 0.05;

    private record Edge(int a, int b, double length) {}

    /** The simplified mesh and the new index of the vertex that had to be kept. */
    public record Result(TriangleMesh mesh, int kept) {}

    private final TriangleMesh original;
    private final double minEdge;
    private final int kept;
    private final int[][] triangles;
    private final List<Set<Integer>> incident = new ArrayList<>();
    private final PriorityQueue<Edge> shortest = new PriorityQueue<>((p, q) -> {
        int byLength = Double.compare(p.length, q.length);
        if (byLength != 0) return byLength;
        return p.a != q.a ? Integer.compare(p.a, q.a) : Integer.compare(p.b, q.b);
    });

    private MeshSimplifier(TriangleMesh mesh, double minEdge, int kept) {
        this.original = mesh;
        this.minEdge = minEdge;
        this.kept = kept;
        triangles = new int[mesh.triangleCount()][];
        for (int t = 0; t < triangles.length; t++) triangles[t] = mesh.triangle(t).clone();
        for (int v = 0; v < mesh.vertexCount(); v++) {
            Set<Integer> around = new HashSet<>();
            for (int t : mesh.trianglesAt(v)) around.add(t);
            incident.add(around);
        }
    }

    /** Merges edges shorter than {@code minEdge} of a closed mesh. The vertex {@code kept} survives. */
    public static Result simplify(TriangleMesh mesh, double minEdge, int kept) {
        MeshSimplifier simplifier = new MeshSimplifier(mesh, minEdge, kept);
        for (long key : mesh.edges().keySet()) {
            simplifier.enqueue(TriangleMesh.edgeStart(key), TriangleMesh.edgeEnd(key));
        }
        while (!simplifier.shortest.isEmpty()) {
            Edge edge = simplifier.shortest.poll();
            if (!simplifier.tryMerge(edge.a, edge.b)) simplifier.tryMerge(edge.b, edge.a);
        }
        return simplifier.result();
    }

    private void enqueue(int a, int b) {
        double length = original.edgeLength(a, b);
        if (length < minEdge) shortest.add(new Edge(Math.min(a, b), Math.max(a, b), length));
    }

    /** Moves {@code removed} onto {@code target} if they are still neighbors and nothing speaks against it. */
    private boolean tryMerge(int target, int removed) {
        if (removed == kept) return false;
        Set<Integer> around = incident.get(removed);
        Set<Integer> neighbors = neighbors(removed);
        if (!neighbors.contains(target)) return false;
        // On a closed surface, exactly the two corners opposite the edge may be shared.
        Set<Integer> shared = neighbors(target);
        shared.retainAll(neighbors);
        if (shared.size() != 2) return false;
        for (int v : shared) if (incident.get(v).size() <= 3) return false;

        for (int t : around) {
            int[] tri = triangles[t];
            if (contains(tri, target)) continue;
            int[] moved = replace(tri, removed, target);
            double[] before = areaVector(tri);
            double[] after = areaVector(moved);
            double area = Vec3.norm(after);
            double longest = longestEdge(moved);
            if (longest > Math.max(2 * minEdge, longestEdge(tri))
                    || !(area > MIN_QUALITY * longest * longest)
                    || Vec3.dot(before, after) < MIN_NORMAL_AGREEMENT * Vec3.norm(before) * area) {
                return false;
            }
        }

        for (int t : new ArrayList<>(around)) {
            int[] tri = triangles[t];
            if (contains(tri, target)) {
                for (int v : tri) incident.get(v).remove(t);
                triangles[t] = null;
            } else {
                triangles[t] = replace(tri, removed, target);
                incident.get(target).add(t);
            }
        }
        around.clear();
        for (int v : neighbors(target)) enqueue(target, v);
        return true;
    }

    private Set<Integer> neighbors(int v) {
        Set<Integer> result = new HashSet<>();
        for (int t : incident.get(v)) for (int w : triangles[t]) if (w != v) result.add(w);
        return result;
    }

    private static boolean contains(int[] tri, int v) {
        return tri[0] == v || tri[1] == v || tri[2] == v;
    }

    private static int[] replace(int[] tri, int from, int to) {
        int[] result = tri.clone();
        for (int k = 0; k < 3; k++) if (result[k] == from) result[k] = to;
        return result;
    }

    private double[] areaVector(int[] tri) {
        double[] a = original.position(tri[0]);
        return Vec3.cross(Vec3.sub(original.position(tri[1]), a), Vec3.sub(original.position(tri[2]), a));
    }

    private double longestEdge(int[] tri) {
        return Math.max(original.edgeLength(tri[0], tri[1]),
                Math.max(original.edgeLength(tri[1], tri[2]), original.edgeLength(tri[2], tri[0])));
    }

    private Result result() {
        int[] index = new int[original.vertexCount()];
        List<double[]> positions = new ArrayList<>();
        for (int v = 0; v < index.length; v++) {
            if (incident.get(v).isEmpty()) continue;
            index[v] = positions.size();
            positions.add(original.position(v));
        }
        int[][] remaining = Arrays.stream(triangles).filter(t -> t != null)
                .map(t -> new int[] {index[t[0]], index[t[1]], index[t[2]]}).toArray(int[][]::new);
        return new Result(new TriangleMesh(positions.toArray(new double[0][]), remaining), index[kept]);
    }
}
