package geostitch;

import geostitch.mesh.TriangleMesh;
import geostitch.pattern.CrochetPattern;
import geostitch.pattern.Gauge;

import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

/** Writes the complete pattern: sizes, abbreviations, all parts and how to join them. */
final class PatternText {
    /**
     * Yarn in one single crochet, in stitch widths. Published measurements give 4.6 cm for
     * worsted yarn and 7 cm for a 6.5 mm hook, which is about seven to eight stitch widths.
     */
    private static final double YARN_PER_STITCH = 7.5;
    private static final double CM_PER_INCH = 2.54;
    private static final double METERS_PER_YARD = 0.9144;

    private PatternText() {}

    /**
     * @param size gauge and scale, or null if the stitch size is given in model units
     */
    static String write(String title, TriangleMesh mesh, Assembly assembly, FinishedSize size) {
        List<Assembly.Part> parts = assembly.parts();
        CrochetPattern first = parts.get(0).result().pattern();
        StringBuilder text = new StringBuilder();
        text.append("Crochet pattern: ").append(title).append("\n\n");
        double[][] bounds = mesh.bounds();
        double[] extent = new double[3];
        for (int k = 0; k < 3; k++) extent[k] = bounds[1][k] - bounds[0][k];
        if (size == null) {
            text.append(String.format(Locale.ROOT, "Stitch size: %.4g wide, %.4g high (model units)\n",
                    first.stitchWidth(), first.stitchHeight()));
            text.append(String.format(Locale.ROOT, "Finished size: %.4g high, %.4g wide, %.4g deep (model units)\n",
                    extent[1], extent[0], extent[2]));
        } else {
            text.append("Gauge: ").append(size.gauge().text()).append('\n');
            text.append("Finished size: about ").append(size.format(extent[1])).append(" high, ")
                    .append(size.format(extent[0])).append(" wide, ").append(size.format(extent[2])).append(" deep\n");
            double meters = assembly.totalStitches() * YARN_PER_STITCH * size.gauge().stitchWidth() / 100;
            text.append(String.format(Locale.ROOT, "Yarn: roughly %.0f m (%.0f yd), plus about 20 %% to be safe\n",
                    Math.ceil(meters), Math.ceil(meters / METERS_PER_YARD)));
        }
        if (parts.size() > 1) text.append("Parts: ").append(parts.size())
                .append(" (left and right as in the viewer)\n");
        text.append("Total: ").append(assembly.totalRows()).append(" rows, ")
                .append(assembly.totalStitches()).append(" stitches\n\n");

        StringBuilder body = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            // Parts with the same instructions follow each other and are written once.
            if (parts.get(i).first() != i + 1) continue;
            int next = i + 1;
            while (next < parts.size() && parts.get(next).first() == i + 1) next++;
            CrochetPattern pattern = parts.get(i).result().pattern();
            if (i > 0) body.append('\n');
            if (parts.size() > 1) {
                body.append(heading(parts, i, next)).append(": ").append(pattern.rowCount()).append(" rows, ")
                        .append(pattern.totalStitches()).append(" stitches").append(next - i > 1 ? " each\n" : "\n");
            }
            body.append(pattern.instructions());
        }
        String instructions = body.toString();
        appendLegend(text, instructions);
        List<String> warnings = assembly.warnings();
        for (String warning : warnings) text.append("Warning: ").append(warning).append('\n');
        if (!warnings.isEmpty()) text.append('\n');
        text.append(instructions);

        if (parts.size() > 1) {
            text.append("\nJOINING\n");
            for (int i = 1; i < parts.size(); i++) {
                Assembly.Joint joint = parts.get(i).seam();
                text.append("Sew the open end of part ").append(i + 1).append(" (").append(parts.get(i).place())
                        .append(") to part ").append(joint.part());
                boolean oneRow = joint.firstRow() == joint.lastRow();
                String rows = oneRow ? "row " + joint.firstRow() : "rows " + joint.firstRow() + " and " + joint.lastRow();
                if (joint.row() < joint.firstRow() || joint.row() > joint.lastRow()) {
                    text.append(", over its ").append(joint.row() < joint.firstRow() ? "start" : "gathered end")
                            .append(", with the edge ").append(oneRow ? "on " : "between ").append(rows).append(".\n");
                } else {
                    text.append(oneRow ? " on " : " between ").append(rows).append(", centered on stitch ")
                            .append(joint.stitch()).append(" of row ").append(joint.row()).append(".\n");
                }
            }
        }
        return text.toString();
    }

    /** For example "PARTS 5 and 6 (left and right, make 2)", for the parts from an index up to another one. */
    private static String heading(List<Assembly.Part> parts, int from, int to) {
        if (to - from == 1) return "PART " + (from + 1) + " (" + parts.get(from).place() + ")";
        List<String> numbers = IntStream.rangeClosed(from + 1, to).mapToObj(String::valueOf).toList();
        List<String> places = parts.subList(from, to).stream().map(Assembly.Part::place).toList();
        return "PARTS " + join(numbers) + " (" + join(places) + ", make " + (to - from) + ")";
    }

    private static String join(List<String> words) {
        int last = words.size() - 1;
        return String.join(", ", words.subList(0, last)) + " and " + words.get(last);
    }

    private static void appendLegend(StringBuilder text, String instructions) {
        text.append("US crochet terms (US single crochet = UK double crochet)\n");
        text.append("sc = single crochet\n");
        if (instructions.contains("inc")) text.append("inc = 2 sc in the same stitch\n");
        if (instructions.contains("dec")) text.append("dec = single crochet 2 stitches together\n");
        if (instructions.matches("(?s).*inc\\d.*")) text.append("incN = N sc in the same stitch\n");
        if (instructions.matches("(?s).*dec\\d.*")) text.append("decN = single crochet N stitches together\n");
        text.append("[n] = stitches in the finished row\n");
        if (instructions.contains("{")) text.append("{n} = stitches worked so far in this row\n");
        text.append("Work every row as a closed round, right-handed, with the outside facing you.\n");
        text.append("Stuff before the opening gets small.\n\n");
    }

    /**
     * Relates model units to real sizes.
     *
     * @param unit   centimeters per model unit
     * @param inches whether sizes are written in inches
     */
    record FinishedSize(Gauge gauge, double unit, boolean inches) {
        static FinishedSize of(TriangleMesh mesh, Gauge gauge, Gauge.Length height) {
            double[][] bounds = mesh.bounds();
            return new FinishedSize(gauge, height.centimeters() / (bounds[1][1] - bounds[0][1]), height.inches());
        }

        double stitchWidth() {
            return gauge.stitchWidth() / unit;
        }

        double stitchHeight() {
            return gauge.rowHeight() / unit;
        }

        private String format(double modelLength) {
            double cm = modelLength * unit;
            return String.format(Locale.ROOT, "%.1f %s", inches ? cm / CM_PER_INCH : cm, inches ? "in" : "cm");
        }
    }
}
