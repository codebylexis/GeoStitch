package geostitch.solver;

import java.util.logging.Logger;

/**
 * Solves the linear least-squares problem directly with preconditioned conjugate
 * gradients. Memory is linear in the mesh size.
 */
public final class ConjugateGradientSolver implements Solver {
    private static final Logger LOG = Logger.getLogger(ConjugateGradientSolver.class.getName());

    /** Steps between recomputing the residual, which removes accumulated rounding error. */
    private static final int REFRESH_INTERVAL = 50;

    @Override
    public SolverResult solve(StitchEnergy energy, int maxIterations) {
        int n = energy.size();
        double[] diagonal = energy.hessianDiagonal();
        double[] g = new double[n];
        double[] residual = Vectors.negate(energy.gradient(g));
        double tolerance = GRADIENT_TOLERANCE * Vectors.norm(residual);
        double[] z = precondition(residual, diagonal);
        double[] direction = z.clone();
        double rz = Vectors.dot(residual, z);

        for (int iteration = 0; ; iteration++) {
            double norm = Vectors.norm(residual);
            if (!Double.isFinite(norm)) {
                return SolverResult.of(energy, g, StopReason.NOT_FINITE, iteration);
            }
            if (norm <= tolerance) {
                // Confirm with the true gradient; the running residual drifts slightly.
                residual = Vectors.negate(energy.gradient(g));
                if (Vectors.norm(residual) <= tolerance) {
                    return SolverResult.of(energy, g, StopReason.CONVERGED, iteration);
                }
                z = precondition(residual, diagonal);
                direction = z.clone();
                rz = Vectors.dot(residual, z);
            }
            if (iteration >= maxIterations) {
                return SolverResult.of(energy, g, StopReason.MAX_ITERATIONS, iteration);
            }
            int step = iteration;
            LOG.fine(() -> "step " + step + ": gradient norm " + norm);

            double[] hd = energy.hessianTimes(direction);
            double alpha = rz / Vectors.dot(direction, hd);
            Vectors.addTo(g, direction, alpha);
            if ((iteration + 1) % REFRESH_INTERVAL == 0) {
                residual = Vectors.negate(energy.gradient(g));
            } else {
                Vectors.addTo(residual, hd, -alpha);
            }
            z = precondition(residual, diagonal);
            double next = Vectors.dot(residual, z);
            double beta = next / rz;
            rz = next;
            for (int i = 0; i < n; i++) direction[i] = z[i] + beta * direction[i];
        }
    }

    private static double[] precondition(double[] residual, double[] diagonal) {
        double[] z = new double[residual.length];
        // A zero diagonal means a fixed vertex or one with only skipped triangles: leave it at 0.
        for (int i = 0; i < z.length; i++) z[i] = diagonal[i] > 0 ? residual[i] / diagonal[i] : 0;
        return z;
    }
}
