package geostitch.solver;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.logging.Logger;

/**
 * Full-memory BFGS with an Armijo line search. It reaches the same minimum as
 * {@link ConjugateGradientSolver}, which is the default because BFGS stores a
 * dense n x n matrix and takes far longer (15 to 20 seconds at 2,500 vertices).
 */
public final class BfgsSolver implements Solver {
    private static final Logger LOG = Logger.getLogger(BfgsSolver.class.getName());

    static final double SUFFICIENT_DECREASE = 1e-4;
    static final double BACKTRACKING_FACTOR = 0.5;
    static final int MAX_BACKTRACKS = 60;
    /** The update is skipped unless y.s exceeds this fraction of |y||s|. */
    private static final double MIN_CURVATURE = 1e-10;
    private static final int MAX_VERTICES = 3_000;

    private final DoubleConsumer energyListener;

    public BfgsSolver() {
        this(value -> {});
    }

    /** @param energyListener receives F before the first step and after every step */
    BfgsSolver(DoubleConsumer energyListener) {
        this.energyListener = energyListener;
    }

    @Override
    public SolverResult solve(StitchEnergy energy, int maxIterations) {
        int n = energy.size();
        if (n > MAX_VERTICES) {
            throw new IllegalArgumentException("The mesh has " + n + " vertices, too many for the BFGS solver (limit "
                    + MAX_VERTICES + "). Use the cg solver.");
        }
        // Fixed vertices take no part, so the matrix only covers the free ones.
        int[] free = freeVertices(energy);
        double[][] h = identity(free.length);
        double[] g = new double[n];
        double[] gradient = energy.gradient(g);
        double tolerance = GRADIENT_TOLERANCE * Vectors.norm(gradient);
        energyListener.accept(energy.value(g));

        for (int iteration = 0; ; iteration++) {
            double norm = Vectors.norm(gradient);
            if (!Double.isFinite(norm)) {
                return SolverResult.of(energy, g, StopReason.NOT_FINITE, iteration);
            }
            if (norm <= tolerance) {
                return SolverResult.of(energy, g, StopReason.CONVERGED, iteration);
            }
            if (iteration >= maxIterations) {
                return SolverResult.of(energy, g, StopReason.MAX_ITERATIONS, iteration);
            }
            int step = iteration;
            LOG.fine(() -> "step " + step + ": gradient norm " + norm);

            double[] reduced = gather(gradient, free);
            double[] p = Vectors.negate(multiply(h, reduced));
            if (!(Vectors.dot(reduced, p) < 0)) {
                h = identity(free.length);
                p = Vectors.negate(reduced);
            }
            double[] direction = scatter(p, free, n);
            double alpha = lineSearch(energy, g, direction, Vectors.dot(reduced, p));
            if (alpha == 0) {
                return SolverResult.of(energy, g, StopReason.LINE_SEARCH_FAILED, iteration);
            }

            Vectors.addTo(g, direction, alpha);
            double[] newGradient = energy.gradient(g);
            double[] s = new double[free.length];
            Vectors.addTo(s, p, alpha);
            double[] y = gather(newGradient, free);
            Vectors.addTo(y, reduced, -1);
            updateInverseHessian(h, s, y);
            gradient = newGradient;
            energyListener.accept(energy.value(g));
        }
    }

    /** One step length for the whole vector, or 0 if none gives a sufficient decrease. */
    static double lineSearch(StitchEnergy energy, double[] g, double[] direction, double slope) {
        double alpha = 1;
        for (int i = 0; i <= MAX_BACKTRACKS; i++) {
            if (energy.change(g, direction, alpha) <= SUFFICIENT_DECREASE * alpha * slope) return alpha;
            alpha *= BACKTRACKING_FACTOR;
        }
        return 0;
    }

    /**
     * Updates H in place so that H y = s. Returns false, leaving H unchanged, when
     * y.s is not clearly positive, because H would no longer be positive definite.
     */
    static boolean updateInverseHessian(double[][] h, double[] s, double[] y) {
        double ys = Vectors.dot(y, s);
        if (!(ys > MIN_CURVATURE * Vectors.norm(y) * Vectors.norm(s))) return false;
        double[] hy = multiply(h, y);
        double scale = (1 + Vectors.dot(y, hy) / ys) / ys;
        for (int i = 0; i < s.length; i++) {
            for (int j = 0; j < s.length; j++) {
                h[i][j] += scale * s[i] * s[j] - (hy[i] * s[j] + s[i] * hy[j]) / ys;
            }
        }
        return true;
    }

    static double[][] identity(int n) {
        double[][] h = new double[n][n];
        for (int i = 0; i < n; i++) h[i][i] = 1;
        return h;
    }

    static double[] multiply(double[][] h, double[] x) {
        double[] result = new double[x.length];
        for (int i = 0; i < x.length; i++) result[i] = Vectors.dot(h[i], x);
        return result;
    }

    private static int[] freeVertices(StitchEnergy energy) {
        List<Integer> free = new ArrayList<>();
        for (int v = 0; v < energy.size(); v++) {
            if (!energy.isFixed(v)) free.add(v);
        }
        return free.stream().mapToInt(Integer::intValue).toArray();
    }

    private static double[] gather(double[] full, int[] free) {
        double[] result = new double[free.length];
        for (int i = 0; i < free.length; i++) result[i] = full[free[i]];
        return result;
    }

    private static double[] scatter(double[] reduced, int[] free, int n) {
        double[] result = new double[n];
        for (int i = 0; i < free.length; i++) result[free[i]] = reduced[i];
        return result;
    }
}
