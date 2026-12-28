package geostitch.solver;

import geostitch.geodesic.CutMesh;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;

/**
 * The objective F(g) = sum over triangles of area * (tau . grad(g) - 1)^2.
 *
 * <p>tau is the unit direction along the row: the triangle normal crossed with the
 * normalized gradient of f. F is zero when g grows by exactly one unit per unit of
 * length along every row. It is quadratic in g, with g = 0 on the start side of
 * the seam and at both of its ends.
 */
public final class StitchEnergy {
    private final int[][] triangles;
    /** Triangle areas, or 0 for skipped triangles. */
    private final double[] weight;
    /** tau . grad(phi_k) for each triangle and corner k. */
    private final double[][] slope;
    private final boolean[] fixed;

    public StitchEnergy(CutMesh cut) {
        TriangleMesh mesh = cut.mesh();
        int count = mesh.triangleCount();
        triangles = new int[count][];
        weight = new double[count];
        slope = new double[count][3];
        fixed = new boolean[mesh.vertexCount()];
        for (int v : cut.startSide()) fixed[v] = true;

        for (int t = 0; t < count; t++) {
            triangles[t] = mesh.triangle(t);
            if (!(mesh.area(t) > 0)) continue;
            double[] gradF = mesh.gradient(t, cut.f());
            double length = Vec3.norm(gradF);
            // f is a distance, so its slope is about 1; far below that no row direction exists.
            if (!(length > 1e-9)) continue;
            double[] tau = Vec3.cross(mesh.normal(t), Vec3.scale(gradF, 1 / length));
            double[][] hats = mesh.hatGradients(t);
            for (int k = 0; k < 3; k++) slope[t][k] = Vec3.dot(tau, hats[k]);
            weight[t] = mesh.area(t);
        }
    }

    public int size() {
        return fixed.length;
    }

    public boolean isFixed(int vertex) {
        return fixed[vertex];
    }

    private double alongRow(int t, double[] g) {
        int[] tri = triangles[t];
        return slope[t][0] * g[tri[0]] + slope[t][1] * g[tri[1]] + slope[t][2] * g[tri[2]];
    }

    public double value(double[] g) {
        double sum = 0;
        for (int t = 0; t < triangles.length; t++) {
            double error = alongRow(t, g) - 1;
            sum += weight[t] * error * error;
        }
        return sum;
    }

    /**
     * F(g + alpha * step) - F(g), computed without subtracting two nearly equal
     * numbers, so the line search still works close to the minimum.
     */
    public double change(double[] g, double[] step, double alpha) {
        double sum = 0;
        for (int t = 0; t < triangles.length; t++) {
            double delta = alpha * alongRow(t, step);
            sum += weight[t] * delta * (2 * (alongRow(t, g) - 1) + delta);
        }
        return sum;
    }

    /** Gradient of F; entries of fixed vertices are 0. */
    public double[] gradient(double[] g) {
        return accumulate(g, 1);
    }

    /** The constant Hessian of F times a vector that is 0 at fixed vertices. */
    public double[] hessianTimes(double[] x) {
        return accumulate(x, 0);
    }

    private double[] accumulate(double[] x, double target) {
        double[] result = new double[size()];
        for (int t = 0; t < triangles.length; t++) {
            double factor = 2 * weight[t] * (alongRow(t, x) - target);
            for (int k = 0; k < 3; k++) {
                if (!fixed[triangles[t][k]]) result[triangles[t][k]] += factor * slope[t][k];
            }
        }
        return result;
    }

    public double[] hessianDiagonal() {
        double[] result = new double[size()];
        for (int t = 0; t < triangles.length; t++) {
            for (int k = 0; k < 3; k++) {
                if (!fixed[triangles[t][k]]) {
                    result[triangles[t][k]] += 2 * weight[t] * slope[t][k] * slope[t][k];
                }
            }
        }
        return result;
    }

    /** Area-weighted root mean square of tau . grad(g) - 1: the typical relative stitch-width error. */
    public double rmsError(double[] g) {
        double area = 0;
        for (double w : weight) area += w;
        return Math.sqrt(value(g) / area);
    }
}
