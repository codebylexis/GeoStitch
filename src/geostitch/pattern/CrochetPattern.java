package geostitch.pattern;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Written single-crochet instructions, worked in closed rounds from the seed outwards. */
public final class CrochetPattern {
    /** Fewer stitches than this cannot be worked as a round. */
    private static final int MIN_STITCHES = 3;

    private final double stitchWidth;
    private final double stitchHeight;
    private final int[] counts;

    private CrochetPattern(double stitchWidth, double stitchHeight, int[] counts) {
        this.stitchWidth = stitchWidth;
        this.stitchHeight = stitchHeight;
        this.counts = counts;
    }

    public static CrochetPattern fromRows(List<Row> rows, double stitchWidth, double stitchHeight) {
        return fromLengths(rows.stream().mapToDouble(Row::length).toArray(), stitchWidth, stitchHeight);
    }

    static CrochetPattern fromLengths(double[] lengths, double stitchWidth, double stitchHeight) {
        int[] counts = new int[lengths.length];
        for (int i = 0; i < counts.length; i++) {
            counts[i] = Math.toIntExact(Math.round(lengths[i] / stitchWidth));
        }
        // The surface closes to a point; tiny last rows are replaced by gathering the opening.
        int rows = counts.length;
        while (rows > 0 && counts[rows - 1] < MIN_STITCHES) rows--;
        if (rows == 0) {
            throw new PatternException("The stitches are too wide: no row has room for " + MIN_STITCHES + " of them.");
        }
        for (int i = 0; i < rows; i++) {
            if (counts[i] < MIN_STITCHES) {
                throw new PatternException("Row " + (i + 1) + " has room for only " + counts[i]
                        + " stitch(es). Use narrower stitches, or a larger stitch height if this is row 1.");
            }
        }
        return new CrochetPattern(stitchWidth, stitchHeight, Arrays.copyOf(counts, rows));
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

    /**
     * Instructions that turn a row of {@code from} stitches into one of {@code to}
     * stitches, with the increases or decreases spread evenly.
     */
    static String transition(int from, int to) {
        boolean increasing = to >= from;
        int groups = Math.min(from, to);
        int perGroup = Math.max(from, to) / groups;
        int special = Math.max(from, to) % groups;
        String name = increasing ? "inc" : "dec";
        String plainName = stitchName(name, perGroup);
        if (special == 0) return groups + " " + plainName;

        // Every special stitch follows a run of plain ones; run lengths differ by at most one.
        String specialName = stitchName(name, perGroup + 1);
        int plain = groups - special;
        int longRuns = plain % special;
        List<String> parts = new ArrayList<>();
        if (longRuns > 0) parts.add(repeat(plain / special + 1, plainName, specialName, longRuns));
        parts.add(repeat(plain / special, plainName, specialName, special - longRuns));
        return String.join(", ", parts);
    }

    private static String repeat(int run, String plain, String special, int times) {
        if (run == 0) return times == 1 ? special : times + " " + special;
        String unit = (run == 1 ? plain : run + " " + plain) + ", " + special;
        return times == 1 ? unit : "(" + unit + ") × " + times;
    }

    private static String stitchName(String kind, int size) {
        return size == 1 ? "sc" : size == 2 ? kind : kind + size;
    }

    public String toText(String title) {
        StringBuilder body = new StringBuilder();
        body.append("Row 1: ").append(counts[0]).append(" sc in a magic ring [").append(counts[0]).append("]\n");
        for (int i = 1; i < counts.length; i++) {
            body.append("Row ").append(i + 1).append(": ").append(transition(counts[i - 1], counts[i]))
                    .append(" [").append(counts[i]).append("]\n");
        }
        String instructions = body.toString();

        StringBuilder text = new StringBuilder();
        text.append("Crochet pattern: ").append(title).append('\n');
        text.append(String.format(Locale.ROOT, "Stitch size: %.4g wide, %.4g high (model units)%n",
                stitchWidth, stitchHeight).replace("\r", ""));
        text.append(counts.length).append(" rows, ").append(totalStitches()).append(" stitches\n\n");
        text.append("sc = single crochet\n");
        if (instructions.contains("inc")) text.append("inc = 2 sc in the same stitch\n");
        if (instructions.contains("dec")) text.append("dec = single crochet 2 stitches together\n");
        if (instructions.matches("(?s).*inc\\d.*")) text.append("incN = N sc in the same stitch\n");
        if (instructions.matches("(?s).*dec\\d.*")) text.append("decN = single crochet N stitches together\n");
        text.append("[n] = stitches in the finished row\n");
        text.append("Work every row as a closed round. Stuff before the opening gets small.\n\n");
        text.append(instructions);
        text.append("Cut the yarn, gather the last ").append(counts[counts.length - 1])
                .append(" stitches and pull closed.\n");
        return text.toString();
    }
}
