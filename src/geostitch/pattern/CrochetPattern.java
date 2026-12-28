package geostitch.pattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Written single-crochet instructions in US terms, worked in closed rounds from the start point outwards. */
public final class CrochetPattern {
    /** Fewer stitches than this cannot be worked as a round. */
    private static final int MIN_STITCHES = 3;
    /** An opening of at most this many stitches can be gathered instead of being decreased sharply. */
    private static final int GATHERED_STITCHES = 14;
    private static final int COMFORTABLE_RING = 10;
    private static final int COMFORTABLE_SHAPING = 3;
    private static final int MAX_TOTAL_STITCHES = 200_000;
    private static final int MAX_ROW_STITCHES = 5_000;

    private final double stitchWidth;
    private final double stitchHeight;
    private final int[] counts;
    /** Entry i holds the steps from row i to row i + 1, as described in {@link StitchMatcher}. */
    private final List<int[]> steps;

    private CrochetPattern(double stitchWidth, double stitchHeight, int[] counts, List<int[]> steps) {
        this.stitchWidth = stitchWidth;
        this.stitchHeight = stitchHeight;
        this.counts = counts;
        this.steps = steps;
    }

    public static CrochetPattern fromRows(List<Row> rows, double stitchWidth, double stitchHeight) {
        int[] counts = stitchCounts(rows.stream().mapToDouble(Row::length).toArray(), stitchWidth);
        return new CrochetPattern(stitchWidth, stitchHeight, counts, StitchMatcher.match(rows, counts));
    }

    /** Stitches per row. Tiny rows at the far end are left out, because the opening is gathered. */
    static int[] stitchCounts(double[] lengths, double stitchWidth) {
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
        while (rows > 0 && counts[rows - 1] < MIN_STITCHES) rows--;
        while (rows > 1 && counts[rows - 2] <= GATHERED_STITCHES && counts[rows - 2] > 2 * counts[rows - 1]) rows--;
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

    /** Remarks about instructions that are hard to crochet. Empty for most patterns. */
    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        if (counts[0] > COMFORTABLE_RING) {
            warnings.add("Row 1 has " + counts[0] + " stitches, which is a lot for a magic ring. "
                    + "Use a smaller stitch height or wider stitches.");
        }
        for (int i = 0; i < steps.size(); i++) {
            int largest = Arrays.stream(steps.get(i)).map(Math::abs).max().orElse(1);
            if (largest > COMFORTABLE_SHAPING) {
                warnings.add("Row " + (i + 2) + " needs " + largest + (counts[i + 1] > counts[i]
                        ? " stitches in one stitch." : " stitches joined into one.")
                        + " Use a stitch height closer to the stitch width, or a smoother model.");
            }
        }
        return warnings;
    }

    /** Writes steps as text, with repeats in parentheses. */
    static String describe(int[] steps) {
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
        int i = 0;
        while (i < kinds.size()) {
            int repeats = 1;
            while (samePair(kinds, times, i, i + 2 * repeats)) repeats++;
            if (repeats > 1) {
                parts.add("(" + run(kinds.get(i), times.get(i)) + ", " + run(kinds.get(i + 1), times.get(i + 1))
                        + ") × " + repeats);
                i += 2 * repeats;
            } else {
                parts.add(run(kinds.get(i), times.get(i)));
                i++;
            }
        }
        return String.join(", ", parts);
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

    public String toText(String title) {
        StringBuilder body = new StringBuilder();
        body.append("Row 1: ").append(counts[0]).append(" sc in a magic ring [").append(counts[0]).append("]\n");
        for (int i = 1; i < counts.length; i++) {
            body.append("Row ").append(i + 1).append(": ").append(describe(steps.get(i - 1)))
                    .append(" [").append(counts[i]).append("]\n");
        }
        String instructions = body.toString();

        StringBuilder text = new StringBuilder();
        text.append("Crochet pattern: ").append(title).append('\n');
        text.append(String.format(Locale.ROOT, "Stitch size: %.4g wide, %.4g high (model units)\n",
                stitchWidth, stitchHeight));
        text.append(counts.length).append(" rows, ").append(totalStitches()).append(" stitches\n\n");
        text.append("US crochet terms (US single crochet = UK double crochet)\n");
        text.append("sc = single crochet\n");
        if (instructions.contains("inc")) text.append("inc = 2 sc in the same stitch\n");
        if (instructions.contains("dec")) text.append("dec = single crochet 2 stitches together\n");
        if (instructions.matches("(?s).*inc\\d.*")) text.append("incN = N sc in the same stitch\n");
        if (instructions.matches("(?s).*dec\\d.*")) text.append("decN = single crochet N stitches together\n");
        text.append("[n] = stitches in the finished row\n");
        text.append("Work every row as a closed round, right-handed, with the outside facing you.\n");
        text.append("Stuff before the opening gets small.\n\n");
        for (String warning : warnings()) text.append("Warning: ").append(warning).append('\n');
        if (!warnings().isEmpty()) text.append('\n');
        text.append(instructions);
        text.append("Cut the yarn, gather the last ").append(counts[counts.length - 1])
                .append(" stitches and pull closed.\n");
        return text.toString();
    }
}
