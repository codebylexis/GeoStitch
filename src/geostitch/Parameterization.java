package geostitch;

import geostitch.geodesic.CutMesh;
import geostitch.geodesic.GeodesicDistance;
import geostitch.geodesic.Seam;
import geostitch.geodesic.SeedSelector;
import geostitch.mesh.MeshRefiner;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.CrochetPattern;
import geostitch.pattern.PatternException;
import geostitch.pattern.Row;
import geostitch.pattern.RowSlicer;
import geostitch.pattern.UnsuitableStartException;
import geostitch.solver.Solver;
import geostitch.solver.SolverResult;
import geostitch.solver.StitchEnergy;

import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

/** The complete computation, from a mesh to rows and a pattern. Uses no graphics. */
public record Parameterization(CutMesh cut, SolverResult solution, List<Row> rows, CrochetPattern pattern) {
    private static final Logger LOG = Logger.getLogger(Parameterization.class.getName());

    /** Rows made when no stitch height is given. */
    private static final int DEFAULT_ROWS = 20;

    /** Longest accepted triangle edge in stitches; the smaller ones are tried if the result is inaccurate. */
    private static final double[] EDGE_STITCHES = {2, 1, 0.5};

    /** Largest accepted RMS stitch-width error, and largest accepted error of the row lengths. */
    static final double MAX_ERROR = 0.15;

    /**
     * @param mesh         a mesh returned by {@link geostitch.mesh.MeshValidator#validate}
     * @param seedPoint    the first row starts at the vertex closest to this point; null to choose automatically
     * @param stitchWidth  in model units; null for as wide as high
     * @param stitchHeight in model units; null for a height that gives about 20 rows
     */
    public static Parameterization compute(TriangleMesh mesh, double[] seedPoint,
                                           Double stitchWidth, Double stitchHeight, Solver solver) {
        long start = System.nanoTime();
        // A few vertices inside large faces give better starting points and distances.
        double[][] bounds = mesh.bounds();
        TriangleMesh base = MeshRefiner.refine(mesh, Vec3.distance(bounds[0], bounds[1]) / 10);

        Parameterization result;
        if (seedPoint == null) {
            result = fromBestStart(base, stitchWidth, stitchHeight, solver);
        } else {
            try {
                result = from(base, SeedSelector.closestTo(base, seedPoint), stitchWidth, stitchHeight, solver);
            } catch (UnsuitableStartException e) {
                throw new PatternException(e.getMessage() + " " + advice(base, stitchWidth, stitchHeight, solver));
            }
        }
        LOG.info(() -> String.format("Computed %d vertices in %d ms. Solver %s",
                result.cut.mesh().vertexCount(), (System.nanoTime() - start) / 1_000_000, result.solution));
        return result;
    }

    private static Parameterization fromBestStart(TriangleMesh mesh, Double width, Double height, Solver solver) {
        UnsuitableStartException first = null;
        for (int seed : SeedSelector.candidates(mesh)) {
            try {
                Parameterization result = from(mesh, seed, width, height, solver);
                if (first != null) {
                    LOG.info("The lowest point is not a suitable start. Starting at "
                            + format(mesh.position(seed)) + " instead.");
                }
                return result;
            } catch (UnsuitableStartException e) {
                if (first == null) first = e;
            }
        }
        throw new PatternException(first.getMessage()
                + " Other starting points did not work either. Split the model into parts and make one pattern for each.");
    }

    private static String advice(TriangleMesh mesh, Double width, Double height, Solver solver) {
        try {
            Parameterization other = fromBestStart(mesh, width, height, solver);
            return "Try --seed " + format(other.start()) + ", or leave out --seed.";
        } catch (PatternException e) {
            return "Other starting points did not work either. Split the model into parts and make one pattern for each.";
        }
    }

    private static Parameterization from(TriangleMesh base, int seed, Double stitchWidth, Double stitchHeight,
                                         Solver solver) {
        double error = 0;
        for (double edgeStitches : EDGE_STITCHES) {
            double[] f = GeodesicDistance.compute(base, seed);
            double roughHeight = stitchHeight != null ? stitchHeight : defaultHeight(f);
            double roughWidth = stitchWidth != null ? stitchWidth : roughHeight;
            TriangleMesh mesh = MeshRefiner.refine(base, edgeStitches * Math.min(roughWidth, roughHeight));
            if (mesh != base) f = GeodesicDistance.compute(mesh, seed);
            double height = stitchHeight != null ? stitchHeight : defaultHeight(f);
            double width = stitchWidth != null ? stitchWidth : height;

            CutMesh cut = CutMesh.cut(mesh, Seam.trace(mesh, f), f);
            StitchEnergy energy = new StitchEnergy(cut);
            // Splitting rows only depend on f, so find them before the expensive part.
            RowSlicer.slice(cut, new double[energy.size()], height, width);

            SolverResult solution = solver.solve(energy, Math.max(1000, 10 * energy.size()));
            if (!solution.converged()) {
                throw new IllegalStateException("The solver did not finish: " + solution.stopReason() + ".");
            }
            List<Row> rows = RowSlicer.slice(cut, solution.g(), height, width);
            error = Math.max(solution.rmsError(), rowLengthError(rows));
            if (error <= MAX_ERROR) {
                return new Parameterization(cut, solution, rows, CrochetPattern.fromRows(rows, width, height));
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

    private static double defaultHeight(double[] f) {
        return f[Seam.farthestVertex(f)] / (DEFAULT_ROWS + 0.5);
    }

    /** The point where the first row starts. */
    public double[] start() {
        return cut.mesh().position(cut.startSide()[0]);
    }

    private static String format(double[] p) {
        return String.format(Locale.ROOT, "%.6g,%.6g,%.6g", p[0], p[1], p[2]);
    }
}
