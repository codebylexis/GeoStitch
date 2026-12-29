package geostitch;

import geostitch.geodesic.CutMesh;
import geostitch.geodesic.GeodesicDistance;
import geostitch.geodesic.Seam;
import geostitch.geodesic.SeedSelector;
import geostitch.mesh.MeshRefiner;
import geostitch.mesh.MeshSimplifier;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.CrochetPattern;
import geostitch.pattern.PatternException;
import geostitch.pattern.Row;
import geostitch.pattern.RowSlicer;
import geostitch.pattern.UnsuitableStartException;
import geostitch.solver.Solver;
import geostitch.solver.SolverException;
import geostitch.solver.SolverResult;
import geostitch.solver.StitchEnergy;

import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/** One piece worked in rounds: rows and a pattern for a surface without branches. Uses no graphics. */
public record Parameterization(CutMesh cut, SolverResult solution, List<Row> rows, CrochetPattern pattern) {
    private static final Logger LOG = Logger.getLogger(Parameterization.class.getName());

    /** Rows made when no stitch height is given. */
    private static final int DEFAULT_ROWS = 20;

    /** Longest accepted triangle edge in stitches; the smaller ones are tried if the result is inaccurate. */
    private static final double[] EDGE_STITCHES = {2, 1, 0.5};

    /** Meshes with more vertices than this are simplified if many edges are shorter than MIN_EDGE_STITCHES. */
    private static final int DENSE_VERTICES = 5_000;
    private static final double MIN_EDGE_STITCHES = 0.5;

    /** Largest accepted RMS stitch-width error, and largest accepted error of the row lengths. */
    static final double MAX_ERROR = 0.15;

    /**
     * @param mesh         a mesh returned by {@link geostitch.mesh.MeshValidator#validate}
     * @param seedPoint    the first row starts at the vertex closest to this point; null to choose automatically
     * @param stitchWidth  in model units; null for as wide as high
     * @param stitchHeight in model units; null for a height that gives about 20 rows
     * @throws UnsuitableStartException if no starting point works, usually because the shape branches
     */
    public static Parameterization compute(TriangleMesh mesh, double[] seedPoint,
                                           Double stitchWidth, Double stitchHeight, Solver solver) {
        long start = System.nanoTime();
        TriangleMesh base = withInnerVertices(mesh);
        Parameterization result;
        if (seedPoint == null) {
            result = fromBestStart(base, stitchWidth, stitchHeight, solver);
        } else {
            try {
                result = from(base, SeedSelector.closestTo(base, seedPoint), stitchWidth, stitchHeight,
                        Double.POSITIVE_INFINITY, solver);
            } catch (UnsuitableStartException e) {
                Parameterization other = fromBestStart(base, stitchWidth, stitchHeight, solver);
                throw new PatternException(e.getMessage() + " Try --seed " + format(other.start())
                        + ", or leave out --seed.");
            }
        }
        result.log(start);
        return result;
    }

    /**
     * Computes a piece with an open end, such as a limb.
     *
     * @param tip    the first row starts at the vertex closest to this point
     * @param length distance from the tip at which the piece ends
     */
    static Parameterization computeOpen(TriangleMesh mesh, double[] tip, double length,
                                        double stitchWidth, double stitchHeight, Solver solver) {
        long start = System.nanoTime();
        TriangleMesh base = withInnerVertices(mesh);
        Parameterization result = from(base, SeedSelector.closestTo(base, tip), stitchWidth, stitchHeight,
                length, solver);
        result.log(start);
        return result;
    }

    /** A few vertices inside large faces give better starting points and distances. */
    private static TriangleMesh withInnerVertices(TriangleMesh mesh) {
        double[][] bounds = mesh.bounds();
        return MeshRefiner.refine(mesh, Vec3.distance(bounds[0], bounds[1]) / 10);
    }

    private void log(long start) {
        LOG.info(() -> String.format("Computed %d vertices in %d ms. Solver %s",
                cut.mesh().vertexCount(), (System.nanoTime() - start) / 1_000_000, solution));
    }

    private static Parameterization fromBestStart(TriangleMesh mesh, Double width, Double height, Solver solver) {
        UnsuitableStartException first = null;
        for (int seed : SeedSelector.candidates(mesh)) {
            try {
                Parameterization result = from(mesh, seed, width, height, Double.POSITIVE_INFINITY, solver);
                if (first != null) {
                    LOG.info("The lowest point is not a suitable start. Starting at "
                            + format(mesh.position(seed)) + " instead.");
                }
                return result;
            } catch (UnsuitableStartException e) {
                if (first == null) first = e;
            }
        }
        throw new UnsuitableStartException(first.getMessage() + " Other starting points did not work either.");
    }

    private static Parameterization from(TriangleMesh base, int seed, Double stitchWidth, Double stitchHeight,
                                         double end, Solver solver) {
        double height = stitchHeight != null ? stitchHeight : defaultHeight(base, seed);
        double width = stitchWidth != null ? stitchWidth : height;
        double stitch = Math.min(width, height);
        if (base.vertexCount() > DENSE_VERTICES) {
            MeshSimplifier.Result simpler = MeshSimplifier.simplify(base, MIN_EDGE_STITCHES * stitch, seed);
            base = simpler.mesh();
            seed = simpler.kept();
        }

        double error = 0;
        for (double edgeStitches : EDGE_STITCHES) {
            TriangleMesh mesh = MeshRefiner.refine(base, edgeStitches * stitch);
            double[] f = GeodesicDistance.compute(mesh, seed);
            CutMesh cut = CutMesh.cut(mesh, Seam.trace(mesh, f), f);
            StitchEnergy energy = new StitchEnergy(cut);
            // Splitting rows only depend on f, so find them before the expensive part.
            RowSlicer.slice(cut, new double[energy.size()], height, width, end);

            SolverResult solution = solver.solve(energy, Math.max(1000, 10 * energy.size()));
            if (!solution.converged()) {
                throw new SolverException("The solver did not finish: " + solution.stopReason() + ".");
            }
            List<Row> rows = RowSlicer.slice(cut, solution.g(), height, width, end);
            error = Math.max(solution.rmsError(), rowLengthError(rows));
            if (error <= MAX_ERROR) {
                boolean open = end != Double.POSITIVE_INFINITY;
                return new Parameterization(cut, solution, rows, CrochetPattern.fromRows(rows, width, height, open));
            }
        }
        throw new UnsuitableStartException(String.format(Locale.ROOT,
                "The stitches cannot be laid out accurately on this surface (error %.0f %%, limit %.0f %%).",
                100 * error, 100 * MAX_ERROR));
    }

    /** Difference between the solved and the measured row lengths, relative to the total length. */
    static double rowLengthError(List<Row> rows) {
        double difference = 0;
        double total = 0;
        for (Row row : rows) {
            difference += Math.abs(row.length() - row.measuredLength());
            total += row.measuredLength();
        }
        return difference / total;
    }

    private static double defaultHeight(TriangleMesh mesh, int seed) {
        double[] f = GeodesicDistance.compute(mesh, seed);
        return f[Seam.farthestVertex(mesh, f)] / (DEFAULT_ROWS + 0.5);
    }

    /** The same piece worked from the instructions of a similar one. */
    Parameterization withPattern(CrochetPattern other) {
        return new Parameterization(cut, solution, rows, other);
    }

    /** The point where the first row starts. */
    public double[] start() {
        return cut.mesh().position(cut.startSide()[0]);
    }

    private static String format(double[] p) {
        return String.format(Locale.ROOT, "%.6g,%.6g,%.6g", p[0], p[1], p[2]);
    }
}
