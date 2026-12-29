package geostitch.pattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Decides which stitches of a row are worked into which stitches of the row below.
 *
 * <p>The result for each row is a list of steps in working order: 1 is a plain stitch,
 * k &gt; 1 puts k stitches into the same stitch, and -k joins k stitches into one.
 *
 * <p>Evenly spread shaping is easy to read and to work, but it always makes a round shape.
 * Where the surface widens more on one side, stitches would drift away from the place on
 * the surface where they belong. The drift that even shaping causes is added up over all
 * rows first. If it stays small, the shape is round and all shaping is even. Otherwise the
 * drift of every single stitch is tracked, and rows are aligned with the surface by dynamic
 * time warping, which puts the shaping where the surface needs it.
 */
final class StitchMatcher {
    /**
     * A shape counts as round while even shaping drifts by at most this many stitches, or
     * by this fraction of the row if that is more. The flat triangles of a mesh cause up to
     * about 5 % on spheres; clearly one-sided shapes go well beyond that.
     */
    private static final double ROUND_DRIFT = 2;
    private static final double ROUND_DRIFT_FRACTION = 0.06;
    /**
     * On small pieces such as arms, the shape hardly shows where the shaping is, and rows that are
     * easy to work matter more. They count as round up to this fraction of the row.
     */
    private static final int SMALL_ROW = 30;
    private static final double SMALL_DRIFT_FRACTION = 0.2;
    /** On other shapes, a row is aligned with the surface once a stitch drifts by more than this. */
    private static final double MAX_DRIFT = 1;
    private static final double MAX_DRIFT_FRACTION = 0.02;
    /** Cost of an increase or decrease; prevents pairs that cancel each other for little gain. */
    private static final double SHAPING_PENALTY = 4;

    private StitchMatcher() {}

    /** Returns the steps from each row to the next, for the given numbers of stitches. */
    static List<int[]> match(List<Row> rows, int[] counts) {
        List<double[]> offsets = new ArrayList<>();
        for (int r = 1; r < counts.length; r++) {
            offsets.add(offsets(rows.get(r - 1), counts[r - 1], rows.get(r), counts[r]));
        }
        boolean round = isRound(offsets, counts);
        List<int[]> result = new ArrayList<>();
        double[] drift = new double[counts[0]];
        for (int r = 1; r < counts.length; r++) {
            // Shifting every other row keeps increases and decreases from lining up in a ridge.
            int[] steps = evenSteps(counts[r - 1], counts[r], r % 2 == 0);
            if (!round) {
                double[] target = targets(offsets.get(r - 1), drift, counts[r]);
                drift = drift(steps, target, counts[r]);
                if (largest(drift) > Math.max(MAX_DRIFT, MAX_DRIFT_FRACTION * counts[r])) {
                    steps = warp(target, counts[r]);
                    drift = drift(steps, target, counts[r]);
                }
            }
            result.add(steps);
        }
        return result;
    }

    private static double largest(double[] values) {
        return Arrays.stream(values).map(Math::abs).max().orElse(0);
    }

    /** Adds up the drift if every row were stretched uniformly, which is what even shaping aims at. */
    private static boolean isRound(List<double[]> offsets, int[] counts) {
        boolean small = Arrays.stream(counts).max().orElseThrow() <= SMALL_ROW;
        double fraction = small ? SMALL_DRIFT_FRACTION : ROUND_DRIFT_FRACTION;
        double[] drift = new double[counts[0]];
        for (int r = 1; r < counts.length; r++) {
            int m = counts[r - 1];
            double scale = (double) counts[r] / m;
            double[] total = offsets.get(r - 1).clone();
            for (int i = 0; i < m; i++) total[i] += drift[i] * scale;
            if (largest(total) > Math.max(ROUND_DRIFT, fraction * counts[r])) return false;
            drift = new double[counts[r]];
            for (int j = 0; j < drift.length; j++) {
                double position = Math.max(0, Math.min(m - 1, (j + 0.5) / scale - 0.5));
                int i = Math.min((int) position, m - 2);
                drift[j] = total[i] + (position - i) * (total[i + 1] - total[i]);
            }
        }
        return true;
    }

    /** Where each stitch below belongs on the new row, in stitches from its start. */
    private static double[] targets(double[] offset, double[] drift, int count) {
        int m = offset.length;
        double scale = (double) count / m;
        double[] target = new double[m];
        for (int i = 0; i < m; i++) {
            target[i] = Math.max(0, Math.min(count, (i + 0.5 + drift[i]) * scale + offset[i]));
        }
        return target;
    }

    /** For each new stitch, how far ahead of it its place on the surface is, in stitches. */
    private static double[] drift(int[] steps, double[] target, int count) {
        double[] drift = new double[count];
        int i = 0;
        int j = 0;
        for (int step : steps) {
            int parents = Math.max(-step, 1);
            int children = Math.max(step, 1);
            double mean = Arrays.stream(target, i, i + parents).average().orElseThrow();
            for (int k = 0; k < children; k++) drift[j + k] = mean - (j + children / 2.0);
            i += parents;
            j += children;
        }
        return drift;
    }

    /**
     * For each stitch below, the closest place on the row above, relative to where a
     * uniform stretch would put it. The mean is removed: it only means that the seam runs
     * at an angle, and turning a whole row does not change the shape.
     */
    private static double[] offsets(Row below, int belowCount, Row above, int count) {
        double[] offset = new double[belowCount];
        double reference = 0;
        double sum = 0;
        for (int i = 0; i < belowCount; i++) {
            double fraction = (i + 0.5) / belowCount;
            double closest = above.closest(below.at(fraction * below.length()).position()) / above.length();
            // Rows are closed, so take the turn that is nearest to the previous stitch's offset.
            double difference = closest - fraction;
            difference -= Math.rint(difference - reference);
            reference = difference;
            offset[i] = difference * count;
            sum += offset[i];
        }
        for (int i = 0; i < belowCount; i++) offset[i] -= sum / belowCount;
        return offset;
    }

    /** Shaping spread evenly over the row, in groups that read like a usual pattern. */
    static int[] evenSteps(int from, int to) {
        int sign = to >= from ? 1 : -1;
        int groups = Math.min(from, to);
        int size = Math.max(from, to) / groups;
        int special = Math.max(from, to) % groups;
        int[] steps = new int[groups];
        Arrays.fill(steps, step(sign, size));
        // Every special stitch follows a run of plain ones; run lengths differ by at most one.
        int plain = groups - special;
        int position = -1;
        for (int i = 0; i < special; i++) {
            position += plain / special + (i < plain % special ? 1 : 0) + 1;
            steps[position] = step(sign, size + 1);
        }
        return steps;
    }

    /** The same, optionally shifted by half the distance between two increases or decreases. */
    static int[] evenSteps(int from, int to, boolean shifted) {
        int[] steps = evenSteps(from, to);
        int run = 0;
        while (run < steps.length && steps[run] == steps[0]) run++;
        if (!shifted || run == steps.length) return steps;
        // Half of the first run moves to the end of the row.
        int moved = run / 2;
        int[] result = new int[steps.length];
        for (int i = 0; i < steps.length; i++) result[i] = steps[(i + moved) % steps.length];
        return result;
    }

    private static int step(int sign, int size) {
        return size == 1 ? 1 : sign * size;
    }

    /**
     * Dynamic time warping: the steps that put the n stitches of the new row as close as
     * possible to the targets of the stitches they are worked into.
     */
    static int[] warp(double[] target, int n) {
        int m = target.length;
        int maxSize = Math.max(2, (Math.max(m, n) + Math.min(m, n) - 1) / Math.min(m, n));
        double[][] total = new double[m + 1][n + 1];
        short[][] taken = new short[m + 1][n + 1];
        for (double[] line : total) Arrays.fill(line, Double.POSITIVE_INFINITY);
        total[0][0] = 0;
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                double sum = 0;
                for (int size = 1; size <= Math.min(maxSize, i); size++) {
                    // Joins stitches i - size to i - 1 into stitch j - 1; size 1 is a plain stitch.
                    double distance = j - 0.5 - target[i - size];
                    sum += distance * distance;
                    double candidate = total[i - size][j - 1] + sum + SHAPING_PENALTY * (size - 1);
                    if (candidate < total[i][j]) {
                        total[i][j] = candidate;
                        taken[i][j] = (short) (size == 1 ? 1 : -size);
                    }
                }
                for (int size = 2; size <= Math.min(maxSize, j); size++) {
                    double distance = j - size / 2.0 - target[i - 1];
                    double candidate = total[i - 1][j - size] + distance * distance + SHAPING_PENALTY * (size - 1);
                    if (candidate < total[i][j]) {
                        total[i][j] = candidate;
                        taken[i][j] = (short) size;
                    }
                }
            }
        }
        List<Integer> steps = new ArrayList<>();
        for (int i = m, j = n; i > 0; ) {
            int step = taken[i][j];
            steps.add(step);
            i -= Math.max(-step, 1);
            j -= Math.max(step, 1);
        }
        int[] result = new int[steps.size()];
        for (int k = 0; k < result.length; k++) result[k] = steps.get(result.length - 1 - k);
        return result;
    }
}
