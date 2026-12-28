package geostitch.solver;

/** Operations on vectors with one entry per mesh vertex. */
final class Vectors {
    private Vectors() {}

    static double dot(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += a[i] * b[i];
        return sum;
    }

    static double norm(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    /** a += s * b. */
    static void addTo(double[] a, double[] b, double s) {
        for (int i = 0; i < a.length; i++) a[i] += s * b[i];
    }

    static double[] negate(double[] a) {
        double[] result = new double[a.length];
        for (int i = 0; i < a.length; i++) result[i] = -a[i];
        return result;
    }
}
