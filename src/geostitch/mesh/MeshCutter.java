package geostitch.mesh;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Cuts a closed mesh in two along a level curve and closes both halves with a flat cap. */
public final class MeshCutter {
    /** Vertices closer to the curve than this fraction of their shortest edge are moved onto it. */
    private static final double SNAP = 0.1;

    /**
     * @param inside  the closed part where the values are below the level
     * @param outside the closed rest
     * @param curve   points of the cut, in order
     */
    public record Halves(TriangleMesh inside, TriangleMesh outside, List<double[]> curve) {}

    private final double level;
    private final double[] values;
    private final List<double[]> positions = new ArrayList<>();
    private final Map<Long, Integer> crossings = new HashMap<>();
    private final List<int[]> inside = new ArrayList<>();
    private final List<int[]> outside = new ArrayList<>();

    private MeshCutter(TriangleMesh mesh, double[] values, double level) {
        this.level = level;
        this.values = values.clone();
        for (int v = 0; v < mesh.vertexCount(); v++) {
            positions.add(mesh.position(v));
            double shortest = Double.MAX_VALUE;
            for (int t : mesh.trianglesAt(v)) {
                for (int w : mesh.triangle(t)) if (w != v) shortest = Math.min(shortest, mesh.edgeLength(v, w));
            }
            if (Math.abs(values[v] - level) < SNAP * shortest) this.values[v] = level;
        }
    }

    /** Returns null unless the level curve is a single loop that separates the mesh into two valid halves. */
    public static Halves cut(TriangleMesh mesh, double[] values, double level) {
        MeshCutter cutter = new MeshCutter(mesh, values, level);
        for (int t = 0; t < mesh.triangleCount(); t++) cutter.split(mesh.triangle(t));
        List<Integer> loop = cutter.boundaryLoop();
        if (loop == null) return null;
        try {
            return new Halves(cutter.closed(cutter.inside, loop, true), cutter.closed(cutter.outside, loop, false),
                    loop.stream().map(cutter.positions::get).toList());
        } catch (MeshException e) {
            return null;
        }
    }

    private int side(int v) {
        return Double.compare(valueOf(v), level);
    }

    private void split(int[] tri) {
        for (int k = 0; k < 3; k++) {
            int a = tri[k];
            int b = tri[(k + 1) % 3];
            int c = tri[(k + 2) % 3];
            if (side(a) * side(b) < 0) {
                // Split at the crossing of ab; the half that still crosses is split again.
                int m = crossing(a, b);
                split(new int[] {a, m, c});
                split(new int[] {m, b, c});
                return;
            }
        }
        int side = side(tri[0]) != 0 ? side(tri[0]) : side(tri[1]) != 0 ? side(tri[1]) : side(tri[2]);
        (side < 0 ? inside : outside).add(tri);
    }

    private int crossing(int a, int b) {
        return crossings.computeIfAbsent(TriangleMesh.edgeKey(a, b), key -> {
            double t = (level - valueOf(a)) / (valueOf(b) - valueOf(a));
            positions.add(Vec3.lerp(positions.get(a), positions.get(b), t));
            return positions.size() - 1;
        });
    }

    private double valueOf(int v) {
        return v < values.length ? values[v] : level;
    }

    /** Boundary of the inside in the direction of its triangles, or null if it is not one simple loop. */
    private List<Integer> boundaryLoop() {
        Map<Long, int[]> open = new HashMap<>();
        for (int[] tri : inside) {
            for (int k = 0; k < 3; k++) {
                int a = tri[k];
                int b = tri[(k + 1) % 3];
                long key = TriangleMesh.edgeKey(a, b);
                if (open.remove(key) == null) open.put(key, new int[] {a, b});
            }
        }
        Map<Integer, Integer> next = new HashMap<>();
        for (int[] edge : open.values()) if (next.put(edge[0], edge[1]) != null) return null;
        if (next.size() < 3) return null;
        List<Integer> loop = new ArrayList<>();
        int start = next.keySet().stream().min(Integer::compare).orElseThrow();
        Integer current = start;
        do {
            loop.add(current);
            current = next.get(current);
        } while (current != null && current != start && loop.size() <= next.size());
        return current != null && loop.size() == next.size() ? loop : null;
    }

    private TriangleMesh closed(List<int[]> part, List<Integer> loop, boolean forwards) {
        double[] center = new double[3];
        for (int v : loop) center = Vec3.addScaled(center, positions.get(v), 1.0 / loop.size());
        List<double[]> used = new ArrayList<>();
        Map<Integer, Integer> index = new HashMap<>();
        List<int[]> triangles = new ArrayList<>();
        for (int[] tri : part) {
            int[] copy = new int[3];
            for (int k = 0; k < 3; k++) {
                copy[k] = index.computeIfAbsent(tri[k], v -> {
                    used.add(positions.get(v));
                    return used.size() - 1;
                });
            }
            triangles.add(copy);
        }
        int middle = used.size();
        used.add(center);
        for (int i = 0; i < loop.size(); i++) {
            int a = index.get(loop.get(i));
            int b = index.get(loop.get((i + 1) % loop.size()));
            triangles.add(forwards ? new int[] {b, a, middle} : new int[] {a, b, middle});
        }
        return MeshValidator.validate(new TriangleMesh(used.toArray(new double[0][]), triangles.toArray(new int[0][])));
    }
}
