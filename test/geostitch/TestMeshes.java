package geostitch;

import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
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
