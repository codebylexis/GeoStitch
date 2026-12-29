package geostitch.pattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Written single-crochet instructions in US terms, worked in closed rounds from the start point outwards. */
public final class CrochetPattern {
    /** Fewer stitches than this cannot be worked as a round. */
    private static final int MIN_STITCHES = 3;
    /** An opening of at most this many stitches can be gathered instead of being decreased sharply. */
    private static final int GATHERED_STITCHES = 14;
    private static final int COMFORTABLE_RING = 10;
    private static final int COMFORTABLE_SHAPING = 3;
    /** Rows with more parts than this show running stitch counts. */
    private static final int MAX_UNCOUNTED_PARTS = 4;
    /** Two pieces are alike if no row differs by more stitches than this, or by this fraction. */
    private static final int ALIKE_STITCHES = 2;
    private static final double ALIKE_FRACTION = 0.15;
    /** A row is narrow if it has less than this fraction of the stitches before and after it. */
    private static final double NARROW_FRACTION = 0.9;
    private static final int MAX_TOTAL_STITCHES = 200_000;
    private static final int MAX_ROW_STITCHES = 5_000;

    private final double stitchWidth;
    private final double stitchHeight;
    private final boolean open;
    private final int[] counts;
    /** Entry i holds the steps from row i to row i + 1, as described in {@link StitchMatcher}. */
    private final List<int[]> steps;

    CrochetPattern(double stitchWidth, double stitchHeight, boolean open, int[] counts, List<int[]> steps) {
        this.stitchWidth = stitchWidth;
        this.stitchHeight = stitchHeight;
        this.open = open;
        this.counts = counts;
        this.steps = steps;
    }

    /** @param open whether the last row stays open, to be sewn to another piece, instead of being gathered */
    public static CrochetPattern fromRows(List<Row> rows, double stitchWidth, double stitchHeight, boolean open) {
        int[] counts = stitchCounts(rows.stream().mapToDouble(Row::measuredLength).toArray(), stitchWidth, open);
        return new CrochetPattern(stitchWidth, stitchHeight, open, counts, StitchMatcher.match(rows, counts));
    }

    /** Stitches per row. Tiny rows at a closed far end are left out, because the opening is gathered. */
    static int[] stitchCounts(double[] lengths, double stitchWidth, boolean open) {
        int[] counts = new int[lengths.length];
        long total = 0;
        for (int i = 0; i < counts.length; i++) {
            double count = Math.rint(lengths[i] / stitchWidth);
            total += (long) count;
            if (count > MAX_ROW_STITCHES || total > MAX_TOTAL_STITCHES) {
                throw new PatternException("The stitches are too small: the pattern would have more than "
                        + (count > MAX_ROW_STITCHES ? MAX_ROW_STITCHES + " stitches in a row."
                        : MAX_TOTAL_STITCHES + " stitches."));
            }
            counts[i] = (int) count;
        }
        int rows = counts.length;
        while (!open && rows > 0 && counts[rows - 1] < MIN_STITCHES) rows--;
        while (!open && rows > 1 && counts[rows - 2] <= GATHERED_STITCHES && counts[rows - 2] > 2 * counts[rows - 1]) rows--;
        if (!open && rows > 1 && counts[rows - 2] <= 2 * GATHERED_STITCHES
                && counts[rows - 1] <= GATHERED_STITCHES / 2 && counts[rows - 2] > 2 * counts[rows - 1]) {
            // Joining every two stitches is the sharpest comfortable decrease; gathering does the rest.
            counts[rows - 1] = (counts[rows - 2] + 1) / 2;
        }
        if (rows == 0) {
            throw new PatternException("The stitches are too wide: no row has room for " + MIN_STITCHES + " of them.");
        }
        for (int i = 0; i < rows; i++) {
            if (counts[i] < MIN_STITCHES) {
                throw new PatternException("Row " + (i + 1) + " has room for only " + counts[i]
                        + " stitch(es). Use narrower stitches, or a larger stitch height if this is row 1.");
            }
        }
        return Arrays.copyOf(counts, rows);
    }

    public int rowCount() {
        return counts.length;
    }

    /** Stitches in a row; row 0 is the first. */
    public int stitches(int row) {
        return counts[row];
    }

    public int totalStitches() {
        return Arrays.stream(counts).sum();
    }

    /** How a row is worked into the one below; row 1 is the first that has one below. */
    public int[] steps(int row) {
        return steps.get(row - 1).clone();
    }

    /** How many stitches are added or removed by increases and decreases, which is a measure of effort. */
    public int shaping() {
        return steps.stream().flatMapToInt(Arrays::stream).map(step -> Math.abs(step) - 1).sum();
    }

    /** Whether two pieces are so similar that they can be worked from the same instructions. */
    public boolean isLike(CrochetPattern other) {
        if (open != other.open || counts.length != other.counts.length) return false;
        for (int i = 0; i < counts.length; i++) {
            double tolerance = Math.max(ALIKE_STITCHES, ALIKE_FRACTION * counts[i]);
            if (Math.abs(counts[i] - other.counts[i]) > tolerance) return false;
        }
        return true;
    }

    /**
     * The first row, counted from 1, at which the piece is narrow between two clearly wider places,
     * like a neck; 0 if there is none.
     */
    public int narrowRow() {
        int narrowest = 0;
        int widest = 0;
        for (int i = 0; i < counts.length; i++) {
            if (counts[i] >= counts[widest]) {
                widest = narrowest = i;
            } else if (counts[i] < counts[narrowest]) {
                narrowest = i;
            }
            int limit = Math.min(counts[i], counts[widest]);
            if (limit > GATHERED_STITCHES && counts[narrowest] < NARROW_FRACTION * limit) return narrowest + 1;
        }
        return 0;
    }

    /** Remarks about instructions that are hard to crochet. Empty for most patterns. */
    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        if (counts[0] > COMFORTABLE_RING) {
            warnings.add("Row 1 has " + counts[0] + " stitches, which is a lot for a magic ring. "
                    + "Use a smaller stitch height or wider stitches.");
        }
        for (int i = 0; i < steps.size(); i++) {
            int largest = 1;
            for (int step : steps.get(i)) if (Math.abs(step) > Math.abs(largest)) largest = step;
            if (Math.abs(largest) > COMFORTABLE_SHAPING) {
                warnings.add("Row " + (i + 2) + " needs " + Math.abs(largest) + (largest > 0
                        ? " stitches in one stitch." : " stitches joined into one.")
                        + " Use a stitch height closer to the stitch width, or a smoother model.");
            }
        }
        return warnings;
    }

    /** Writes steps as text, with repeats in parentheses. */
    static String describe(int[] steps) {
        return describe(steps, Integer.MAX_VALUE);
    }

    /**
     * Writes steps as text. If there are more than {@code maxParts} parts, each one is followed
     * by the number of stitches worked so far in curly braces, which makes it easy to keep one's place.
     */
    static String describe(int[] steps, int maxParts) {
        // Run-length encoding: names[i] is worked times[i] times in a row.
        List<Integer> kinds = new ArrayList<>();
        List<Integer> times = new ArrayList<>();
        for (int step : steps) {
            int last = kinds.size() - 1;
            if (last >= 0 && kinds.get(last) == step) {
                times.set(last, times.get(last) + 1);
            } else {
                kinds.add(step);
                times.add(1);
            }
        }
        List<String> parts = new ArrayList<>();
        List<Integer> worked = new ArrayList<>();
        int stitches = 0;
        int i = 0;
        while (i < kinds.size()) {
            int repeats = 1;
            while (samePair(kinds, times, i, i + 2 * repeats)) repeats++;
            // Repeats usually end with the increase or decrease, so start one stitch later if nothing is lost.
            if (repeats > 1 && kinds.get(i) != 1 && samePair(kinds, times, i + 1, i + 2 * repeats - 1)) repeats = 1;
            if (repeats > 1) {
                parts.add("(" + run(kinds.get(i), times.get(i)) + ", " + run(kinds.get(i + 1), times.get(i + 1))
                        + ") × " + repeats);
                stitches += repeats * (made(kinds.get(i), times.get(i)) + made(kinds.get(i + 1), times.get(i + 1)));
                i += 2 * repeats;
            } else {
                parts.add(run(kinds.get(i), times.get(i)));
                stitches += made(kinds.get(i), times.get(i));
                i++;
            }
            worked.add(stitches);
        }
        if (parts.size() > maxParts) {
            // The total at the end of the row follows in square brackets anyway.
            for (int k = 0; k < parts.size() - 1; k++) parts.set(k, parts.get(k) + " {" + worked.get(k) + "}");
        }
        return String.join(", ", parts);
    }

    /** Stitches in the new row that a run of equal steps makes. */
    private static int made(int step, int times) {
        return times * Math.max(step, 1);
    }

    private static boolean samePair(List<Integer> kinds, List<Integer> times, int a, int b) {
        return b + 1 < kinds.size()
                && kinds.get(a).equals(kinds.get(b)) && times.get(a).equals(times.get(b))
                && kinds.get(a + 1).equals(kinds.get(b + 1)) && times.get(a + 1).equals(times.get(b + 1));
    }

    private static String run(int step, int times) {
        int size = Math.abs(step);
        String name = size == 1 ? "sc" : (step > 0 ? "inc" : "dec") + (size == 2 ? "" : size);
        return times == 1 ? name : times + " " + name;
    }

    public double stitchWidth() {
        return stitchWidth;
    }

    public double stitchHeight() {
        return stitchHeight;
    }

    /** The instructions row by row, one line each, including how to finish. */
    public String instructions() {
        StringBuilder text = new StringBuilder();
        text.append("Row 1: ").append(counts[0]).append(" sc in a magic ring [").append(counts[0]).append("]\n");
        for (int i = 1; i < counts.length; i++) {
            text.append("Row ").append(i + 1).append(": ").append(describe(steps.get(i - 1), MAX_UNCOUNTED_PARTS))
                    .append(" [").append(counts[i]).append("]\n");
        }
        if (open) {
            text.append("Leave a long tail for sewing. Stuff the piece and leave it open.\n");
        } else {
            text.append("Cut the yarn, gather the last ").append(counts[counts.length - 1])
                    .append(" stitches and pull closed.\n");
        }
        return text.toString();
    }
}
