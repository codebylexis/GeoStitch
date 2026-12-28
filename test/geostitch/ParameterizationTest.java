package geostitch;

import geostitch.geodesic.SeedSelector;
import geostitch.mesh.ObjReader;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.PatternException;
import geostitch.pattern.Row;
import geostitch.solver.ConjugateGradientSolver;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ParameterizationTest {

    private static Parameterization compute(TriangleMesh mesh, double[] seed, Double height) {
        return Parameterization.compute(mesh, seed, null, height, new ConjugateGradientSolver());
    }

    private static void assertSameRows(Parameterization expected, Parameterization actual) {
        assertEquals(expected.rows().size(), actual.rows().size());
        for (int i = 0; i < expected.rows().size(); i++) {
            assertEquals(expected.rows().get(i).f(), actual.rows().get(i).f(), 1e-9);
            assertEquals(expected.rows().get(i).length(), actual.rows().get(i).length(), 1e-5);
            assertEquals(expected.rows().get(i).measuredLength(), actual.rows().get(i).measuredLength(), 1e-9);
        }
    }

    @Test
    void rowLengthsMatchCirclesOnBothSpheres() {
        assertRowsMatchCircles(ObjReader.readResource("sphere.obj"), 0.03);
        assertRowsMatchCircles(TestMeshes.icosphere(3), 0.1);
    }

    private static void assertRowsMatchCircles(TriangleMesh mesh, double tolerance) {
        Parameterization result = compute(mesh, null, null);
        assertEquals(20, result.rows().size());
        for (Row row : result.rows()) {
            if (row.f() > Math.PI - 0.4) continue;
            double circle = 2 * Math.PI * Math.sin(row.f());
            assertEquals(circle, row.length(), tolerance * circle);
            assertEquals(circle, row.measuredLength(), tolerance * circle);
        }
    }

    @Test
    void movingAndRotatingTheMeshChangesNothing() {
        TriangleMesh mesh = TestMeshes.blob();
        double[] seed = mesh.position(SeedSelector.lowest(mesh));
        TriangleMesh moved = TestMeshes.map(mesh, ParameterizationTest::move);
        assertSameRows(compute(mesh, seed, null), compute(moved, move(seed), null));
    }

    private static double[] move(double[] p) {
        double c = Math.cos(0.7);
        double s = Math.sin(0.7);
        double[] q = {c * p[0] - s * p[1], s * p[0] + c * p[1], p[2]};
        return new double[] {q[0] + 12, c * q[1] - s * q[2] - 40, s * q[1] + c * q[2] + 5};
    }

    @Test
    void reorderingVerticesChangesNothing() {
        TriangleMesh mesh = TestMeshes.blob();
        Parameterization expected = compute(mesh, null, null);
        for (int seed = 0; seed < 3; seed++) {
            assertSameRows(expected, compute(TestMeshes.shuffled(mesh, seed), null, null));
        }
    }

    @Test
    void scalingTheMeshAndTheStitchGivesTheSamePattern() {
        TriangleMesh mesh = TestMeshes.blob();
        TriangleMesh large = TestMeshes.map(mesh, p -> Vec3.scale(p, 1000));
        assertEquals(compute(mesh, null, 0.2).pattern().toText("").split("\n\n", 2)[1],
                compute(large, null, 200.0).pattern().toText("").split("\n\n", 2)[1]);
    }

    @Test
    void branchingShapeIsRejected() {
        String message = assertThrows(PatternException.class,
                () -> compute(TestMeshes.horned(), null, null)).getMessage();
        assertTrue(message.contains("separate loops"), message);
    }

    @Test
    void stitchHeightHasToFitTheSurface() {
        assertThrows(PatternException.class, () -> compute(TestMeshes.icosphere(2), null, 50.0));
        assertThrows(PatternException.class, () -> compute(TestMeshes.icosphere(2), null, 1e-6));
    }
}
