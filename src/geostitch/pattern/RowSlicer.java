package geostitch.pattern;

import geostitch.geodesic.CutMesh;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Slices the surface into rows at multiples of the stitch height. */
public final class RowSlicer {
    private static final int MAX_ROWS = 10_000;

    /**
     * A flat end can split into two tips just before the surface closes. The opening is
     * closed there if at most this many stitches are left per remaining row.
     */
    private static final int CLOSING_STITCHES = 24;

    /** Bumps up to this many rows high and this fraction of a row around are not worked separately. */
    private static final double BUMP_ROWS = 1.5;
    private static final double BUMP_LENGTH = 0.25;

    private final CutMesh cut;
    private final TriangleMesh mesh;
    private final double[] f;
    private final double[] g;

    private RowSlicer(CutMesh cut, double[] g) {
        this.cut = cut;
        this.mesh = cut.mesh();
        this.f = cut.f();
        this.g = g;
    }

    /**
     * Returns the rows from the seed outwards.
     *
     * @param end         rows farther from the seed than this are left out
     * @param stitchWidth separate loops shorter than this are ignored as surface noise;
     *                    longer ones mean that the shape branches, which is an error
     */
    public static List<Row> slice(CutMesh cut, double[] g, double stitchHeight, double stitchWidth,
                                  double end) {
        int[] seam = cut.startSide();
        double total = cut.f()[seam[seam.length - 1]];
        double count = end < total ? Math.floor(end / stitchHeight + 1e-6) : Math.ceil(total / stitchHeight - 1e-9) - 1;
        if (count < 1) {
            throw new PatternException(String.format(Locale.ROOT,
                    "The stitch height %.4g is too large: the surface is only %.4g from start to end.",
                    stitchHeight, Math.min(total, end)));
        }
        if (count > MAX_ROWS) {
            throw new PatternException("The stitch height is too small: it would give more than " + MAX_ROWS + " rows.");
        }
        RowSlicer slicer = new RowSlicer(cut, g);
        List<Row> rows = new ArrayList<>();
        for (int k = 1; k <= count; k++) {
            double level = k * stitchHeight;
            Set<Integer> visited = new HashSet<>();
            Row row = slicer.mainLoop(level, visited);
            if (slicer.hasOtherLoop(level, stitchHeight,
                    Math.max(stitchWidth, BUMP_LENGTH * row.measuredLength()), stitchWidth, visited)) {
                // One remaining row allows 24 stitches, two allow 12; more is not closed over.
                double rowsLeft = Math.max(1, (total - level) / stitchHeight);
                boolean closing = k > 1 && rowsLeft <= 2
                        && rows.get(k - 2).measuredLength() * rowsLeft <= CLOSING_STITCHES * stitchWidth;
                if (closing) break;
                throw new UnsuitableStartException("Row " + k + " splits into separate loops, "
                        + "so from this starting point the shape branches (for example into arms or ears).");
            }
            rows.add(row);
        }
        return rows;
    }

    private Row mainLoop(double level, Set<Integer> visited) {
        int[] seam = cut.startSide();
        int i = 0;
        while (f[seam[i + 1]] < level) i++;
        int first = mesh.trianglesOnEdge(seam[i], seam[i + 1])[0];
        return follow(level, seam[i], seam[i + 1], first, visited);
    }

    /**
     * Whether the slice has a loop that needs stitches of its own. Loops shorter than a
     * stitch and low bumps do not count; the fabric simply stretches over them.
     */
    private boolean hasOtherLoop(double level, double stitchHeight, double bumpLength, double stitchWidth,
                                 Set<Integer> visited) {
        for (int t = 0; t < mesh.triangleCount(); t++) {
            if (visited.contains(t)) continue;
            int[] tri = mesh.triangle(t);
            for (int k = 0; k < 3; k++) {
                int a = tri[k];
                int b = tri[(k + 1) % 3];
                if (above(a, level) == above(b, level)) continue;
                double length = follow(level, a, b, t, visited).measuredLength();
                boolean bump = length <= bumpLength
                        && peakAbove(above(a, level) ? a : b, level) - level <= BUMP_ROWS * stitchHeight;
                if (length >= stitchWidth && !bump) return true;
                break;
            }
        }
        return false;
    }

    /** Largest f in the region above the level that contains the given vertex. */
    private double peakAbove(int start, double level) {
        Set<Integer> seen = new HashSet<>(Set.of(start));
        Deque<Integer> pending = new ArrayDeque<>(seen);
        double peak = level;
        while (!pending.isEmpty()) {
            int v = pending.remove();
            peak = Math.max(peak, f[v]);
            for (int t : mesh.trianglesAt(v)) {
                for (int w : mesh.triangle(t)) if (above(w, level) && seen.add(w)) pending.add(w);
            }
        }
        return peak;
    }

    private boolean above(int vertex, double level) {
        return f[vertex] >= level;
    }

    /** Follows the level curve from edge ab through triangle t until it leaves the mesh or closes. */
    private Row follow(double level, int a, int b, int t, Set<Integer> visited) {
        List<Row.Point> points = new ArrayList<>();
        points.add(crossing(level, a, b, t));
        while (visited.add(t)) {
            int c = mesh.oppositeCorner(t, a, b);
            // The curve leaves through the edge from c to whichever corner is on the other side.
            if (above(a, level) != above(c, level)) {
                b = c;
            } else {
                a = c;
            }
            int[] sharing = mesh.trianglesOnEdge(a, b);
            int next = sharing.length < 2 ? t : sharing[0] == t ? sharing[1] : sharing[0];
            points.add(crossing(level, a, b, next));
            t = next;
        }
        return new Row(level, points);
    }

    private Row.Point crossing(double level, int a, int b, int t) {
        double s = (level - f[a]) / (f[b] - f[a]);
        return new Row.Point(Vec3.lerp(mesh.position(a), mesh.position(b), s), g[a] + s * (g[b] - g[a]), t);
    }
}
