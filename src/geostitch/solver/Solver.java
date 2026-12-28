package geostitch.solver;

/** Minimizes a {@link StitchEnergy}, starting from g = 0. */
public interface Solver {
    /** Convergence threshold on the gradient norm, relative to its norm at g = 0. */
    double GRADIENT_TOLERANCE = 1e-8;

    SolverResult solve(StitchEnergy energy, int maxIterations);
}
