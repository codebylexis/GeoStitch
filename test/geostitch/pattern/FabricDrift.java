package geostitch.pattern;

import geostitch.Parameterization;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntFunction;

/**
 * Measures how well written steps reproduce a surface. Points are followed from an early
 * row upwards twice: along the surface, and through the stitches that they lie in. On a
 * perfect pattern both end at the same place.
 */
public final class FabricDrift {
    private static final int POINTS = 90;
    /** Index of the row in which the points start; the first measured row is the next one. */
    public static final int FIRST_ROW = 3;

    private FabricDrift() {}

    /** Largest RMS distance of any row, in stitches, for the steps of the pattern itself. */
    public static double ofPattern(Parameterization result) {
        return largest(perRow(result, false));
    }

    /** The same if all shaping were spread evenly. */
    public static double ofEvenShaping(Parameterization result) {
        return largest(perRow(result, true));
    }

    /** RMS distance in stitches for each row after {@link #FIRST_ROW}, without the last two rows. */
    public static List<Double> perRow(Parameterization result, boolean evenShaping) {
        CrochetPattern pattern = result.pattern();
        return measure(result, evenShaping
                ? r -> StitchMatcher.evenSteps(pattern.stitches(r - 1), pattern.stitches(r), r % 2 == 0) : pattern::steps);
    }

    private static double largest(List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).max().orElseThrow();
    }

    private static List<Double> measure(Parameterization result, IntFunction<int[]> steps) {
        List<Row> rows = result.rows();
        CrochetPattern pattern = result.pattern();
        // Positions along the row, as fractions; values beyond 0..1 are further turns.
        double[] surface = new double[POINTS];
        double[] fabric = new double[POINTS];
        for (int i = 0; i < POINTS; i++) surface[i] = fabric[i] = (i + 0.5) / POINTS;
        List<Double> distances = new ArrayList<>();
        // The last rows are too short to tell one side from another.
        for (int r = FIRST_ROW + 1; r < pattern.rowCount() - 2; r++) {
            Row below = rows.get(r - 1);
            Row above = rows.get(r);
            double sum = 0;
            for (int i = 0; i < POINTS; i++) {
                double turn = Math.floor(surface[i]);
                double[] position = below.at((surface[i] - turn) * below.length()).position();
                double next = turn + above.closest(position) / above.length();
                surface[i] = next - Math.rint(next - surface[i]);
                fabric[i] = follow(steps.apply(r), fabric[i] * pattern.stitches(r - 1)) / pattern.stitches(r);
                sum += surface[i] - fabric[i];
            }
            // Turning a whole row does not change the shape.
            double squares = 0;
            for (int i = 0; i < POINTS; i++) squares += Math.pow(surface[i] - fabric[i] - sum / POINTS, 2);
            distances.add(Math.sqrt(squares / POINTS) * pattern.stitches(r));
        }
        return distances;
    }

    /** Where a point at position x of the row below, in stitches, comes to lie in the row above. */
    private static double follow(int[] steps, double x) {
        double from = 0;
        double to = 0;
        for (int step : steps) {
            int parents = Math.max(-step, 1);
            int children = Math.max(step, 1);
            if (x <= from + parents) return to + (x - from) / parents * children;
            from += parents;
            to += children;
        }
        return to;
    }
}
