package geostitch.mesh;

import geostitch.TestMeshes;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class MeshValidatorTest {

    private static void assertRejected(String expected, double[][] positions, int[][] triangles) {
        String message = assertThrows(MeshException.class,
                () -> MeshValidator.validate(new TriangleMesh(positions, triangles))).getMessage();
        assertTrue(message.contains(expected), message);
    }

    private static double[][] octahedronPositions() {
        return TestMeshes.positions(TestMeshes.octahedron());
    }

    private static int[][] octahedronTriangles() {
        return TestMeshes.triangles(TestMeshes.octahedron());
    }

    /** Appends a second octahedron, with vertex i of it stored at index 6 + i. */
    private static double[][] twoOctahedra() {
        double[][] positions = Arrays.copyOf(octahedronPositions(), 12);
        for (int v = 0; v < 6; v++) positions[6 + v] = Vec3.addScaled(positions[v], new double[] {0, 2, 0}, 1);
        return positions;
    }

    private static int[][] twoOctahedraTriangles() {
        int[][] triangles = Arrays.copyOf(octahedronTriangles(), 16);
        for (int t = 0; t < 8; t++) triangles[8 + t] = Arrays.stream(triangles[t]).map(v -> v + 6).toArray();
        return triangles;
    }

    @Test
    void openMesh() {
        assertRejected("not closed", octahedronPositions(), Arrays.copyOf(octahedronTriangles(), 7));
    }

    @Test
    void disconnectedMesh() {
        assertRejected("disconnected", twoOctahedra(), twoOctahedraTriangles());
    }

    @Test
    void zeroAreaTriangle() {
        double[][] positions = octahedronPositions();
        positions[0] = Vec3.lerp(positions[1], positions[2], 0.5);
        assertRejected("zero-area", positions, octahedronTriangles());
    }

    @Test
    void edgeWithThreeTriangles() {
        double[][] positions = Arrays.copyOf(octahedronPositions(), 7);
        positions[6] = new double[] {3, -3, 3};
        int[][] triangles = Arrays.copyOf(octahedronTriangles(), 9);
        triangles[8] = new int[] {0, 1, 6};
        assertRejected("more than two triangles", positions, triangles);
    }

    @Test
    void partsTouchingAtOnePoint() {
        int[][] triangles = twoOctahedraTriangles();
        // The bottom of the upper octahedron (6) is the top of the lower one (5).
        for (int[] tri : triangles) for (int k = 0; k < 3; k++) if (tri[k] == 6) tri[k] = 5;
        assertRejected("single point", twoOctahedra(), triangles);
    }

    @Test
    void torusHasAHandle() {
        int n = 12;
        double[][] positions = new double[n * n][];
        int[][] triangles = new int[2 * n * n][];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double a = 2 * Math.PI * i / n;
                double b = 2 * Math.PI * j / n;
                double r = 3 + Math.cos(b);
                positions[i * n + j] = new double[] {r * Math.cos(a), Math.sin(b), r * Math.sin(a)};
                int right = (i + 1) % n * n;
                int up = (j + 1) % n;
                triangles[2 * (i * n + j)] = new int[] {i * n + j, right + j, right + up};
                triangles[2 * (i * n + j) + 1] = new int[] {i * n + j, right + up, i * n + up};
            }
        }
        assertRejected("1 handle", positions, triangles);
    }

    @Test
    void mixedOrientationIsRepairedToFaceOutward() {
        int[][] triangles = octahedronTriangles();
        for (int t = 0; t < triangles.length; t += 2) {
            triangles[t] = new int[] {triangles[t][0], triangles[t][2], triangles[t][1]};
        }
        TriangleMesh mesh = MeshValidator.validate(new TriangleMesh(octahedronPositions(), triangles));
        for (int t = 0; t < mesh.triangleCount(); t++) {
            assertTrue(Vec3.dot(mesh.normal(t), mesh.position(mesh.triangle(t)[0])) > 0);
        }
    }

    @Test
    void gradientOfALinearFunctionIsExact() {
        TriangleMesh mesh = TestMeshes.blob();
        double[] slope = {0.3, -1.2, 2.5};
        double[] values = Arrays.stream(TestMeshes.positions(mesh)).mapToDouble(p -> Vec3.dot(p, slope)).toArray();
        for (int t = 0; t < mesh.triangleCount(); t++) {
            double[] n = mesh.normal(t);
            double[] tangential = Vec3.addScaled(slope, n, -Vec3.dot(slope, n));
            assertArrayEquals(tangential, mesh.gradient(t, values), 1e-9);
        }
    }
}
