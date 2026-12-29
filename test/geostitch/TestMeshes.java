package geostitch;

import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.ToDoubleFunction;
import java.util.function.UnaryOperator;

/** Meshes shared by the tests. */
public final class TestMeshes {
    private TestMeshes() {}

    /** Vertices 0 = bottom, 5 = top, 1 to 4 around the equator; every edge has length sqrt(2). */
    public static TriangleMesh octahedron() {
        double[][] p = {{0, -1, 0}, {1, 0, 0}, {0, 0, 1}, {-1, 0, 0}, {0, 0, -1}, {0, 1, 0}};
        int[][] t = {{0, 1, 2}, {0, 2, 3}, {0, 3, 4}, {0, 4, 1}, {5, 2, 1}, {5, 3, 2}, {5, 4, 3}, {5, 1, 4}};
        return new TriangleMesh(p, t);
    }

    /** Unit sphere made by repeatedly splitting an icosahedron; 3 subdivisions give 642 vertices. */
    public static TriangleMesh icosphere(int subdivisions) {
        double a = (1 + Math.sqrt(5)) / 2;
        List<double[]> positions = new ArrayList<>();
        double[][] corners = {{-1, a, 0}, {1, a, 0}, {-1, -a, 0}, {1, -a, 0}, {0, -1, a}, {0, 1, a},
            {0, -1, -a}, {0, 1, -a}, {a, 0, -1}, {a, 0, 1}, {-a, 0, -1}, {-a, 0, 1}};
        for (double[] c : corners) positions.add(Vec3.scale(c, 1 / Vec3.norm(c)));
        int[][] triangles = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4},
            {11, 10, 2}, {10, 7, 6}, {7, 1, 8}, {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9},
            {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        for (int s = 0; s < subdivisions; s++) {
            Map<Long, Integer> midpoints = new HashMap<>();
            int[][] next = new int[triangles.length * 4][];
            for (int t = 0; t < triangles.length; t++) {
                int[] tri = triangles[t];
                int[] mid = new int[3];
                for (int k = 0; k < 3; k++) {
                    int u = tri[k];
                    int v = tri[(k + 1) % 3];
                    mid[k] = midpoints.computeIfAbsent(TriangleMesh.edgeKey(u, v), key -> {
                        double[] m = Vec3.lerp(positions.get(u), positions.get(v), 0.5);
                        positions.add(Vec3.scale(m, 1 / Vec3.norm(m)));
                        return positions.size() - 1;
                    });
                }
                next[4 * t] = new int[] {tri[0], mid[0], mid[2]};
                next[4 * t + 1] = new int[] {tri[1], mid[1], mid[0]};
                next[4 * t + 2] = new int[] {tri[2], mid[2], mid[1]};
                next[4 * t + 3] = mid;
            }
            triangles = next;
        }
        return new TriangleMesh(positions.toArray(new double[0][]), triangles);
    }

    /** An irregular closed blob without symmetry, so nothing depends on how ties are broken. */
    public static TriangleMesh blob() {
        Random random = new Random(7);
        return map(icosphere(3), p -> new double[] {
            1.3 * p[0] + 0.02 * random.nextGaussian(),
            1.6 * p[1] + 0.2 * p[0] * p[0] + 0.02 * random.nextGaussian(),
            p[2] * (1 + 0.2 * p[1]) + 0.02 * random.nextGaussian()});
    }

    /** A sphere stretched along the three axes. */
    public static TriangleMesh ellipsoid(double x, double y, double z) {
        return map(icosphere(3), p -> new double[] {x * p[0], y * p[1], z * p[2]});
    }

    /** A sphere with a wide bulge on the side of positive x. */
    public static TriangleMesh bulged() {
        return map(icosphere(4), p -> {
            double d = Vec3.distance(p, new double[] {1, 0, 0});
            return Vec3.scale(p, 1 + 0.4 * Math.exp(-d * d / 0.4));
        });
    }

    /** OBJ text of a cylinder of radius 1 and height 3 whose ends are single polygons. */
    public static String cylinderObj() {
        int n = 16;
        StringBuilder text = new StringBuilder();
        for (int y = 0; y <= 3; y += 3) {
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n;
                text.append("v ").append(Math.cos(a)).append(' ').append(y).append(' ').append(Math.sin(a)).append('\n');
            }
        }
        StringBuilder bottom = new StringBuilder("f");
        StringBuilder top = new StringBuilder("f");
        for (int i = 1; i <= n; i++) {
            bottom.append(' ').append(i);
            top.append(' ').append(2 * n + 1 - i);
            int next = i % n + 1;
            text.append("f ").append(i).append(' ').append(n + i).append(' ').append(n + next)
                    .append(' ').append(next).append('\n');
        }
        return text.append(bottom).append('\n').append(top).append('\n').toString();
    }

    /** OBJ text of a unit cube, optionally with every face turned inside out. */
    public static String cubeObj(boolean insideOut) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            text.append("v ").append(i >> 2).append(' ').append(i >> 1 & 1).append(' ').append(i & 1).append('\n');
        }
        int[][] faces = {{1, 2, 4, 3}, {5, 7, 8, 6}, {1, 5, 6, 2}, {3, 4, 8, 7}, {1, 3, 7, 5}, {2, 6, 8, 4}};
        for (int[] face : faces) {
            text.append('f');
            for (int k = 0; k < 4; k++) text.append(' ').append(face[insideOut ? 3 - k : k]);
            text.append('\n');
        }
        return text.toString();
    }

    /** A sphere with two horns pointing up and to the sides. */
    public static TriangleMesh horned() {
        double[] left = {-Math.sqrt(0.5), Math.sqrt(0.5), 0};
        double[] right = {Math.sqrt(0.5), Math.sqrt(0.5), 0};
        return map(icosphere(4), p -> {
            double nearest = Math.min(Vec3.distance(p, left), Vec3.distance(p, right));
            return Vec3.scale(p, 1 + 1.5 * Math.exp(-nearest * nearest / 0.08));
        });
    }

    /**
     * A teddy without fine detail: a body with a head, two ears, two arms and two legs. The
     * surface surrounds a union of balls, smoothed where they meet.
     */
    public static TriangleMesh teddy() {
        double[][] balls = {{0, 0, 0, 1}, {0, 1.45, 0, 0.8}, {-0.62, 2.2, 0, 0.3}, {0.62, 2.2, 0, 0.3},
            {-1.15, 0.35, 0, 0.3}, {-1.6, 0.5, 0, 0.3}, {-2, 0.62, 0, 0.3},
            {1.15, 0.35, 0, 0.3}, {1.6, 0.5, 0, 0.3}, {2, 0.62, 0, 0.3},
            {-0.55, -1, 0.15, 0.38}, {-0.62, -1.5, 0.15, 0.38}, {-0.65, -1.9, 0.15, 0.38},
            {0.55, -1, 0.15, 0.38}, {0.62, -1.5, 0.15, 0.38}, {0.65, -1.9, 0.15, 0.38}};
        return isosurface(p -> {
            double sum = 0;
            for (double[] b : balls) sum += Math.exp(-12 * (Math.sqrt(Math.pow(p[0] - b[0], 2)
                    + Math.pow(p[1] - b[1], 2) + Math.pow(p[2] - b[2], 2)) - b[3]));
            return -Math.log(sum) / 12;
        }, new double[] {-2.6, -2.6, -1.4}, 0.11, new int[] {48, 50, 26});
    }

    /** The zero level of a function that is negative inside, by marching tetrahedra on a grid. */
    private static TriangleMesh isosurface(ToDoubleFunction<double[]> f, double[] origin, double step, int[] size) {
        // Six tetrahedra around the diagonal of a cube; corner bits are x, y, z.
        int[][] tetrahedra = {{0, 1, 3, 7}, {0, 3, 2, 7}, {0, 2, 6, 7}, {0, 6, 4, 7}, {0, 4, 5, 7}, {0, 5, 1, 7}};
        List<double[]> positions = new ArrayList<>();
        List<int[]> triangles = new ArrayList<>();
        Map<Long, Integer> crossings = new HashMap<>();
        int nx = size[0] + 1;
        int ny = size[1] + 1;
        for (int cell = 0; cell < size[0] * size[1] * size[2]; cell++) {
            int x = cell % size[0];
            int y = cell / size[0] % size[1];
            int z = cell / size[0] / size[1];
            for (int[] corners : tetrahedra) {
                int[] id = new int[4];
                double[][] p = new double[4][];
                double[] value = new double[4];
                List<Integer> in = new ArrayList<>();
                List<Integer> out = new ArrayList<>();
                for (int k = 0; k < 4; k++) {
                    int i = x + (corners[k] & 1);
                    int j = y + (corners[k] >> 1 & 1);
                    int l = z + (corners[k] >> 2);
                    id[k] = i + nx * (j + ny * l);
                    p[k] = new double[] {origin[0] + i * step, origin[1] + j * step, origin[2] + l * step};
                    value[k] = f.applyAsDouble(p[k]);
                    (value[k] < 0 ? in : out).add(k);
                }
                if (in.isEmpty() || out.isEmpty()) continue;
                int[][] edges = in.size() == 2
                        ? new int[][] {{in.get(0), out.get(0)}, {in.get(0), out.get(1)},
                            {in.get(1), out.get(1)}, {in.get(1), out.get(0)}}
                        : in.size() == 1 ? out.stream().map(o -> new int[] {in.get(0), o}).toArray(int[][]::new)
                        : in.stream().map(i -> new int[] {i, out.get(0)}).toArray(int[][]::new);
                int[] polygon = new int[edges.length];
                for (int k = 0; k < edges.length; k++) {
                    int a = edges[k][0];
                    int b = edges[k][1];
                    polygon[k] = crossings.computeIfAbsent(TriangleMesh.edgeKey(id[a], id[b]), key -> {
                        double t = Math.max(0.05, Math.min(0.95, value[a] / (value[a] - value[b])));
                        positions.add(Vec3.lerp(p[a], p[b], t));
                        return positions.size() - 1;
                    });
                }
                double[] normal = Vec3.cross(Vec3.sub(positions.get(polygon[1]), positions.get(polygon[0])),
                        Vec3.sub(positions.get(polygon[2]), positions.get(polygon[0])));
                boolean outward = Vec3.dot(normal, Vec3.sub(p[out.get(0)], p[in.get(0)])) > 0;
                for (int k = 1; k + 1 < polygon.length; k++) {
                    triangles.add(outward ? new int[] {polygon[0], polygon[k], polygon[k + 1]}
                            : new int[] {polygon[0], polygon[k + 1], polygon[k]});
                }
            }
        }
        return new TriangleMesh(positions.toArray(new double[0][]), triangles.toArray(new int[0][]));
    }

    /** Applies a function to every position. */
    public static TriangleMesh map(TriangleMesh mesh, UnaryOperator<double[]> function) {
        double[][] positions = new double[mesh.vertexCount()][];
        for (int v = 0; v < positions.length; v++) positions[v] = function.apply(mesh.position(v));
        return new TriangleMesh(positions, triangles(mesh));
    }

    /** The same surface with vertices and triangles in random order. */
    public static TriangleMesh shuffled(TriangleMesh mesh, long seed) {
        Random random = new Random(seed);
        List<Integer> order = new ArrayList<>();
        for (int v = 0; v < mesh.vertexCount(); v++) order.add(v);
        Collections.shuffle(order, random);
        double[][] positions = new double[mesh.vertexCount()][];
        for (int v = 0; v < positions.length; v++) positions[order.get(v)] = mesh.position(v);
        List<int[]> triangles = new ArrayList<>();
        for (int[] tri : triangles(mesh)) {
            triangles.add(new int[] {order.get(tri[1]), order.get(tri[2]), order.get(tri[0])});
        }
        Collections.shuffle(triangles, random);
        return new TriangleMesh(positions, triangles.toArray(new int[0][]));
    }

    public static int[][] triangles(TriangleMesh mesh) {
        int[][] triangles = new int[mesh.triangleCount()][];
        for (int t = 0; t < triangles.length; t++) triangles[t] = mesh.triangle(t).clone();
        return triangles;
    }

    public static double[][] positions(TriangleMesh mesh) {
        double[][] positions = new double[mesh.vertexCount()][];
        for (int v = 0; v < positions.length; v++) positions[v] = mesh.position(v);
        return positions;
    }
}
