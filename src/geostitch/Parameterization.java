package geostitch;

import geostitch.geodesic.CutMesh;
import geostitch.geodesic.GeodesicDistance;
import geostitch.geodesic.Seam;
import geostitch.geodesic.SeedSelector;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.TriangleMesh;
import geostitch.pattern.CrochetPattern;
import geostitch.pattern.Row;
import geostitch.pattern.RowSlicer;
import geostitch.solver.Solver;
import geostitch.solver.SolverResult;
import geostitch.solver.StitchEnergy;

import java.util.List;
import java.util.logging.Logger;

/** The complete computation, from a mesh to rows and a pattern. Uses no graphics. */
public record Parameterization(CutMesh cut, SolverResult solution, List<Row> rows, CrochetPattern pattern) {
    private static final Logger LOG = Logger.getLogger(Parameterization.class.getName());

    /** Rows made when no stitch height is given. */
    private static final int DEFAULT_ROWS = 20;

    /**
     * @param seedPoint    the first row starts at the vertex closest to this point; null for the lowest vertex
     * @param stitchWidth  in model units; null for as wide as high
     * @param stitchHeight in model units; null for a height that gives about 20 rows
     */
    public static Parameterization compute(TriangleMesh input, double[] seedPoint,
                                           Double stitchWidth, Double stitchHeight, Solver solver) {
        long start = System.nanoTime();
        TriangleMesh mesh = MeshValidator.validate(input);
        int seed = seedPoint == null ? SeedSelector.lowest(mesh) : SeedSelector.closestTo(mesh, seedPoint);
        double[] f = GeodesicDistance.compute(mesh, seed);
        CutMesh cut = CutMesh.cut(mesh, Seam.trace(mesh, f), f);

        StitchEnergy energy = new StitchEnergy(cut);
        SolverResult solution = solver.solve(energy, Math.max(1000, 10 * energy.size()));
        LOG.info(() -> "Solver " + solution);
        if (!solution.converged()) {
            throw new IllegalStateException("The solver did not finish: " + solution.stopReason() + ".");
        }

        double height = stitchHeight != null ? stitchHeight
                : f[Seam.farthestVertex(f)] / (DEFAULT_ROWS + 0.5);
        double width = stitchWidth != null ? stitchWidth : height;
        List<Row> rows = RowSlicer.slice(cut, solution.g(), height, width);
        CrochetPattern pattern = CrochetPattern.fromRows(rows, width, height);
        LOG.info(() -> String.format("Computed %d vertices in %d ms",
                mesh.vertexCount(), (System.nanoTime() - start) / 1_000_000));
        return new Parameterization(cut, solution, rows, pattern);
    }
}
