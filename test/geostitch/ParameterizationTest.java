package geostitch;

import geostitch.geodesic.SeedSelector;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.ObjReader;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.FabricDrift;
import geostitch.pattern.PatternException;
import geostitch.pattern.Row;
import geostitch.solver.ConjugateGradientSolver;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ParameterizationTest {

    private static Parameterization compute(TriangleMesh mesh, double[] seed, Double height) {
        return Parameterization.compute(MeshValidator.validate(mesh), seed, null, height, new ConjugateGradientSolver());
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
        assertEquals(compute(mesh, null, 0.2).pattern().instructions(),
                compute(large, null, 200.0).pattern().instructions());
    }

    @Test
    void stitchCountsFollowTheMeasuredRowLengths() {
        for (TriangleMesh mesh : new TriangleMesh[] {TestMeshes.blob(), TestMeshes.bulged()}) {
            Parameterization result = compute(mesh, null, 0.08);
            for (int r = 0; r < result.pattern().rowCount(); r++) {
                assertEquals(Math.max(3, Math.round(result.rows().get(r).measuredLength() / 0.08)),
                        result.pattern().stitches(r), 1e-9, "row " + (r + 1));
            }
        }
    }

    @Test
    void denseMeshesAreSimplifiedWithoutChangingTheRows() {
        Parameterization dense = compute(TestMeshes.icosphere(6), null, null);
        assertTrue(dense.cut().mesh().vertexCount() < 10_000, dense.cut().mesh().vertexCount() + " vertices");
        for (Row row : dense.rows()) {
            if (row.f() > Math.PI - 0.4) continue;
            double circle = 2 * Math.PI * Math.sin(row.f());
            assertEquals(circle, row.measuredLength(), 0.05 * circle);
        }
    }

    @Test
    void automaticStartDoesNotDependOnTheVertexOrder() {
        // Symmetric shapes have several equally good places to start.
        for (TriangleMesh mesh : new TriangleMesh[] {TestMeshes.octahedron(), TestMeshes.icosphere(3),
            TestMeshes.ellipsoid(4, 1, 1)}) {
            double[] expected = compute(mesh, null, null).start();
            for (int seed = 0; seed < 5; seed++) {
                double[] start = compute(TestMeshes.shuffled(mesh, seed), null, null).start();
                assertArrayEquals(expected, start, 1e-9, Arrays.toString(start));
            }
        }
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

    @Test
    void stretchedSphereNeedsAStartAtItsEnd() {
        TriangleMesh mesh = TestMeshes.ellipsoid(4, 1, 1);
        String message = assertThrows(PatternException.class,
                () -> compute(mesh, new double[] {0, -1, 0}, null)).getMessage();
        assertTrue(message.contains("splits into separate loops"), message);

        double[] start = compute(mesh, null, null).start();
        assertEquals(4, Math.abs(start[0]), 0.1);

        // The coordinates suggested by the message have to work.
        String suggested = message.replaceFirst("(?s).*--seed (\\S+), or.*", "$1");
        compute(mesh, Options.parse("--seed", suggested).seed(), null);
    }

    @Test
    void randomEllipsoidsAllWork() {
        Random random = new Random(1);
        for (int i = 0; i < 40; i++) {
            double[] s = random.doubles(3, -0.8, 0.8).map(Math::exp).toArray();
            Parameterization result = compute(TestMeshes.ellipsoid(s[0], s[1], s[2]), null, null);
            assertTrue(Parameterization.rowLengthError(result.rows()) < 0.05);
        }
    }

    @Test
    void lowPolyShapesAreRefinedUntilTheyAreAccurate() throws IOException {
        for (String obj : new String[] {TestMeshes.cylinderObj(), TestMeshes.cubeObj(false)}) {
            Parameterization result = compute(ObjReader.read(new StringReader(obj), "test"), null, null);
            assertTrue(result.solution().rmsError() < 0.1);
            assertTrue(Parameterization.rowLengthError(result.rows()) < 0.05);
        }
    }

    @Test
    void cylinderStartsInTheMiddleOfItsBaseAndHasStraightSides() throws IOException {
        Parameterization result = compute(
                ObjReader.read(new StringReader(TestMeshes.cylinderObj()), "test"), null, 0.25);
        assertArrayEquals(new double[] {0, 0, 0}, result.start(), 0.15);
        // The base takes 4 rows; from row 6 to row 15 every row is on the side.
        double perimeter = 32 * Math.sin(Math.PI / 16);
        for (int i = 5; i < 15; i++) assertEquals(perimeter, result.rows().get(i).length(), 0.03 * perimeter);
    }

    @Test
    void shapingFollowsSurfacesThatAreNotRound() {
        double[] bottom = {0, -1, 0};
        for (Parameterization result : new Parameterization[] {
            compute(TestMeshes.bulged(), bottom, 0.08), compute(TestMeshes.blob(), null, 0.08)}) {
            double drift = FabricDrift.ofPattern(result);
            assertTrue(drift < 2, "drift " + drift);
            assertTrue(drift < 0.7 * FabricDrift.ofEvenShaping(result), "drift " + drift);
        }
    }

    @Test
    void theBulgingSideGetsMoreStitches() {
        Parameterization result = compute(TestMeshes.bulged(), new double[] {0, -1, 0}, 0.155);
        int[] growth = new int[2];
        for (int r = 1; r < 12; r++) {
            Row row = result.rows().get(r);
            int stitch = 0;
            for (int step : result.pattern().steps(r)) {
                int children = Math.max(step, 1);
                double g = (stitch + children / 2.0) / result.pattern().stitches(r) * row.length();
                growth[row.at(g).position()[0] > 0 ? 1 : 0] += step > 0 ? step - 1 : step + 1;
                stitch += children;
            }
        }
        assertTrue(growth[1] >= growth[0] + 3, growth[1] + " on the bulge, " + growth[0] + " opposite");
    }

    @Test
    void roundShapesNeverMixIncreasesAndDecreasesInARow() {
        for (TriangleMesh mesh : new TriangleMesh[] {ObjReader.readResource("sphere.obj"),
            TestMeshes.icosphere(4), TestMeshes.ellipsoid(1, 2, 1), TestMeshes.ellipsoid(4, 1, 1)}) {
            for (Double size : new Double[] {null, 0.08, 0.03}) {
                Parameterization result = compute(mesh, null, size);
                for (int r = 1; r < result.pattern().rowCount(); r++) {
                    boolean growing = result.pattern().stitches(r) >= result.pattern().stitches(r - 1);
                    for (int step : result.pattern().steps(r)) assertTrue(growing ? step >= 1 : step <= 1);
                }
            }
        }
    }
}
