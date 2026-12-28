package geostitch.solver;

import geostitch.TestMeshes;
import geostitch.geodesic.CutMesh;
import geostitch.geodesic.GeodesicDistance;
import geostitch.geodesic.Seam;
import geostitch.geodesic.SeedSelector;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.ObjReader;
import geostitch.mesh.TriangleMesh;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SolverTest {
    private static final double POLE_TOLERANCE = 0.12;

    private static CutMesh cut(TriangleMesh mesh) {
        double[] f = GeodesicDistance.compute(mesh, SeedSelector.lowest(mesh));
        return CutMesh.cut(mesh, Seam.trace(mesh, f), f);
    }

    private static double[] randomFree(StitchEnergy energy, long seed) {
        Random random = new Random(seed);
        double[] g = new double[energy.size()];
        for (int v = 0; v < g.length; v++) if (!energy.isFixed(v)) g[v] = random.nextGaussian();
        return g;
    }

    @Test
    void analyticGradientMatchesNumericalGradient() {
        StitchEnergy energy = new StitchEnergy(cut(TestMeshes.blob()));
        double[] g = randomFree(energy, 1);
        double[] analytic = energy.gradient(g);
        double[] numerical = new double[g.length];
        double h = 1e-4;
        for (int v = 0; v < g.length; v++) {
            if (energy.isFixed(v)) continue;
            double original = g[v];
            g[v] = original + h;
            double up = energy.value(g);
            g[v] = original - h;
            numerical[v] = (up - energy.value(g)) / (2 * h);
            g[v] = original;
        }
        double cosine = Vectors.dot(analytic, numerical) / (Vectors.norm(analytic) * Vectors.norm(numerical));
        assertTrue(cosine > 0.9999, "cosine " + cosine);
        assertEquals(1, Vectors.norm(analytic) / Vectors.norm(numerical), 1e-5);
    }

    @Test
    void changeMatchesDifferenceOfValues() {
        StitchEnergy energy = new StitchEnergy(cut(TestMeshes.blob()));
        double[] g = randomFree(energy, 2);
        double[] step = randomFree(energy, 3);
        double[] moved = g.clone();
        Vectors.addTo(moved, step, 0.3);
        double expected = energy.value(moved) - energy.value(g);
        assertEquals(expected, energy.change(g, step, 0.3), 1e-9 * Math.abs(energy.value(moved)));
    }

    @Test
    void bfgsNeverIncreasesTheEnergyAndKeepsTheSeamAtZero() {
        CutMesh cut = cut(TestMeshes.icosphere(2));
        List<Double> values = new ArrayList<>();
        SolverResult result = new BfgsSolver(values::add).solve(new StitchEnergy(cut), 5000);
        assertEquals(StopReason.CONVERGED, result.stopReason());
        assertEquals(result.iterations() + 1, values.size());
        for (int i = 1; i < values.size(); i++) {
            assertTrue(values.get(i) <= values.get(i - 1) * (1 + 1e-13), "step " + i);
        }
        for (int v : cut.startSide()) assertEquals(0.0, result.g()[v]);
    }

    @Test
    void inverseHessianUpdateSatisfiesTheSecantCondition() {
        Random random = new Random(4);
        int n = 12;
        double[][] h = BfgsSolver.identity(n);
        int updates = 0;
        for (int round = 0; round < 40; round++) {
            double[] s = random.doubles(n, -1, 1).toArray();
            double[] y = random.doubles(n, -1, 1).toArray();
            double[][] before = new double[n][];
            for (int i = 0; i < n; i++) before[i] = h[i].clone();
            if (BfgsSolver.updateInverseHessian(h, s, y)) {
                updates++;
                double[] hy = BfgsSolver.multiply(h, y);
                double scale = 0;
                for (double[] row : h) scale = Math.max(scale, Vectors.norm(row));
                assertArrayEquals(s, hy, 1e-11 * scale);
            } else {
                assertTrue(Vectors.dot(y, s) <= 1e-9);
                assertArrayEquals(before, h);
            }
        }
        assertTrue(updates > 5 && updates < 40);
    }

    @Test
    void bothSolversFindTheSameMinimum() {
        CutMesh cut = cut(TestMeshes.icosphere(2));
        StitchEnergy energy = new StitchEnergy(cut);
        SolverResult cg = new ConjugateGradientSolver().solve(energy, 5000);
        SolverResult bfgs = new BfgsSolver().solve(energy, 5000);
        assertTrue(cg.converged());
        assertTrue(bfgs.converged());
        assertArrayEquals(cg.g(), bfgs.g(), 1e-5);
        for (int v : cut.startSide()) assertEquals(0.0, cg.g()[v]);
    }

    @Test
    void stopReasonsAreReported() {
        StitchEnergy energy = new StitchEnergy(cut(TestMeshes.icosphere(2)));
        assertEquals(StopReason.MAX_ITERATIONS, new ConjugateGradientSolver().solve(energy, 3).stopReason());
        SolverResult stopped = new BfgsSolver().solve(energy, 3);
        assertEquals(StopReason.MAX_ITERATIONS, stopped.stopReason());
        assertEquals(3, stopped.iterations());
        assertEquals(energy.value(stopped.g()), stopped.energy());

        // An uphill direction can never satisfy the decrease condition.
        double[] g = new double[energy.size()];
        double[] uphill = energy.gradient(g);
        assertEquals(0, BfgsSolver.lineSearch(energy, g, uphill, -Vectors.dot(uphill, uphill)));
    }

    @Test
    void jumpAcrossTheSeamIsTheCircumferenceOnASphere() {
        // The error away from the poles shrinks with the mesh size; rows next to a pole
        // are only a few triangles around at any size.
        assertJumpMatchesCircumference(cut(TestMeshes.icosphere(3)), 0.07);
        assertJumpMatchesCircumference(cut(TestMeshes.icosphere(4)), 0.045);
        assertJumpMatchesCircumference(cut(MeshValidator.validate(ObjReader.readResource("sphere.obj"))), 0.01);
    }

    private static void assertJumpMatchesCircumference(CutMesh cut, double tolerance) {
        double[] g = new ConjugateGradientSolver().solve(new StitchEnergy(cut), 20000).g();
        double total = cut.f()[cut.endSide()[cut.endSide().length - 1]];
        for (int i = 1; i < cut.endSide().length - 1; i++) {
            double f = cut.f()[cut.endSide()[i]];
            double jump = g[cut.endSide()[i]] - g[cut.startSide()[i]];
            // The measured distance between the poles differs slightly from pi, which matters
            // close to the far pole, where the circumference depends on the distance left.
            double expected = 2 * Math.PI * Math.sin(Math.PI * f / total);
            double allowed = (f > 0.4 && f < total - 0.4 ? tolerance : Math.max(tolerance, POLE_TOLERANCE)) * expected;
            assertEquals(expected, jump, allowed, "at distance " + f);
        }
    }
}
