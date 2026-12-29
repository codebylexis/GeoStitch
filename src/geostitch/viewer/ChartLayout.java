package geostitch.viewer;

import geostitch.Assembly;
import geostitch.Parameterization;
import geostitch.pattern.Row;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the flat chart of each part goes. The charts are placed next to each other in lines.
 *
 * @param corners lower left corner of each part
 */
record ChartLayout(List<double[]> corners, double width, double height) {
    /** Width of the window divided by its height. */
    private static final double ASPECT = 1.5;

    /** Chooses the line length that shows everything as large as possible, next to a model of the given size. */
    static ChartLayout of(Assembly assembly, double modelSize) {
        List<double[]> sizes = new ArrayList<>();
        for (Assembly.Part part : assembly.parts()) {
            Parameterization piece = part.result();
            double longest = piece.rows().stream().mapToDouble(Row::length).max().orElseThrow();
            sizes.add(new double[] {longest, piece.rows().get(piece.pattern().rowCount() - 1).f()});
        }
        double gap = 5 * assembly.parts().get(0).result().pattern().stitchWidth();
        ChartLayout best = null;
        double bestExtent = Double.MAX_VALUE;
        double limit = -gap;
        // Every sensible line length is reached by the first lines of parts, up to all of them.
        for (double[] size : sizes) {
            limit += size[0] + gap;
            ChartLayout layout = inLines(sizes, limit, gap);
            double extent = Math.max((modelSize + layout.width) / ASPECT, layout.height);
            if (extent < bestExtent) {
                bestExtent = extent;
                best = layout;
            }
        }
        return best;
    }

    static ChartLayout inLines(List<double[]> sizes, double limit, double gap) {
        List<double[]> corners = new ArrayList<>();
        double width = 0;
        double top = 0;
        double x = 0;
        double lineHeight = 0;
        int lineStart = 0;
        for (int i = 0; i <= sizes.size(); i++) {
            if (i == sizes.size() || (x > 0 && x + sizes.get(i)[0] > limit * (1 + 1e-9))) {
                // The line is full: everything on it stands on the same base.
                top += lineHeight;
                for (int k = lineStart; k < i; k++) corners.get(k)[1] = -top;
                if (i == sizes.size()) break;
                top += gap;
                x = 0;
                lineHeight = 0;
                lineStart = i;
            }
            corners.add(new double[] {x, 0});
            width = Math.max(width, x + sizes.get(i)[0]);
            x += sizes.get(i)[0] + gap;
            lineHeight = Math.max(lineHeight, sizes.get(i)[1]);
        }
        for (double[] corner : corners) corner[1] += top;
        return new ChartLayout(corners, width, top);
    }
}
