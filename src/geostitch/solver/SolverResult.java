package geostitch.solver;

/**
 * Final state of a solver run, measured after the last step.
 *
 * @param g             stitch coordinate per vertex of the cut mesh
 * @param stopReason    why the solver stopped
 * @param iterations    number of steps taken
 * @param energy        F(g)
 * @param rmsError      area-weighted RMS of tau . grad(g) - 1
 * @param gradientNorm  norm of the gradient of F
 */
public record SolverResult(double[] g, StopReason stopReason, int iterations,
                           double energy, double rmsError, double gradientNorm) {

    static SolverResult of(StitchEnergy energy, double[] g, StopReason reason, int iterations) {
        return new SolverResult(g, reason, iterations, energy.value(g), energy.rmsError(g),
                Vectors.norm(energy.gradient(g)));
    }

    public boolean converged() {
        return stopReason == StopReason.CONVERGED;
    }

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT,
                "%s after %d iterations, energy %.6g, RMS error %.4g, gradient norm %.3g",
                stopReason, iterations, energy, rmsError, gradientNorm);
    }
}
