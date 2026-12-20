/** Records the final state of a BFGS optimization run for logging and comparison. */
public class Params {
    int totalEpochs;      // number of BFGS epochs actually run before stopping
    double sumOfErrors;   // sum_v (rotatedGradF_v . gradG_v - 1)^2 at the final epoch
    double meanOfErrors;  // sumOfErrors divided by the vertex count
    double c;             // Armijo sufficient-decrease parameter used for this run
    double rho;           // Armijo backtracking factor used for this run

    /** Overwrites every field with the results of the latest BFGS run. */
    public void update(int totalEpochs, double sumOfErrors, double meanOfErrors, double c, double rho) {
        this.totalEpochs = totalEpochs;
        this.sumOfErrors = sumOfErrors;
        this.meanOfErrors = meanOfErrors;
        this.c = c;
        this.rho = rho;
    }

    @Override
    public String toString() {
        return "epochs: " + totalEpochs
                + " sum of errors: " + sumOfErrors
                + " mean error: " + meanOfErrors
                + " c: " + c
                + " rho: " + rho;
    }
}
