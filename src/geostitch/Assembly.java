package geostitch;

import geostitch.geodesic.GeodesicDistance;
import geostitch.geodesic.LimbFinder;
import geostitch.geodesic.Seam;
import geostitch.geodesic.SeedSelector;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.CrochetPattern;
import geostitch.pattern.PatternException;
import geostitch.pattern.Row;
import geostitch.pattern.UnsuitableStartException;
import geostitch.solver.Solver;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The complete result for a model: one piece, or a body and limbs that are sewn together.
 * The body comes first.
 */
public record Assembly(List<Part> parts) {
    private static final Logger LOG = Logger.getLogger(Assembly.class.getName());
    private static final int MAX_LIMBS = 16;
    private static final String CHECK = " Check the numbered parts in the viewer before you start.";
    /** Limbs with fewer stitches than this fraction of the body usually come in pairs. */
    private static final double HEAD_FRACTION = 0.3;
    /** Distance from the middle at which a limb counts as left or right, as a fraction of half the width. */
    private static final double SIDE = 0.2;
    /** The same for upper, lower, front and back. */
    private static final double MIDDLE = 0.4;
    /** Rows of the whole model when no stitch height is given and it has several parts. */
    private static final int DEFAULT_ROWS = 30;

    /**
     * How to look for joints: how clearly they have to stand out, and the size of the steps relative
     * to the usual one. If a split does not work, the next way is tried.
     */
    private record Search(double growth, double step) {}

    private static final List<Search> SEARCHES =
            List.of(new Search(1.1, 1), new Search(1.2, 1),
            new Search(1.3, 1), new Search(1.1, 1.4), new Search(1.1, 0.7));

    /**
     * @param result the piece, in the coordinates of the model
     * @param seam   where the piece is sewn on; null for the body
     * @param place  where it is on the model, such as "lower left", as seen in the viewer
     * @param first  number of the first part with the same instructions, which can be this one
     */
    public record Part(Parameterization result, Joint seam, String place, int first) {
        public boolean open() {
            return seam != null;
        }
    }

    /**
     * Where a limb is sewn on. All numbers start at 1.
     *
     * @param part     the part it is sewn to
     * @param firstRow lowest row of that part under the edge of the limb
     * @param lastRow  highest row under the edge
     * @param row      row under the middle of the opening; outside of firstRow to lastRow if the limb
     *                 covers the start or the gathered end of the other part
     * @param stitch   stitch of that row under the middle of the opening
     */
    public record Joint(int part, int firstRow, int lastRow, int row, int stitch) {}

    /** Parameters as in {@link Parameterization#compute}. Shapes that branch are split into parts. */
    public static Assembly compute(TriangleMesh mesh, double[] seedPoint,
                                   Double stitchWidth, Double stitchHeight, Solver solver) {
        try {
            return new Assembly(List.of(new Part(
                    Parameterization.compute(mesh, seedPoint, stitchWidth, stitchHeight, solver),
                    null, "body", 1)));
        } catch (UnsuitableStartException e) {
            return split(mesh, seedPoint != null, stitchWidth, stitchHeight, solver, e);
        }
    }

    private static Assembly split(TriangleMesh mesh, boolean seedGiven, Double stitchWidth, Double stitchHeight,
                                  Solver solver, UnsuitableStartException reason) {
        double height = stitchHeight != null ? stitchHeight : defaultHeight(mesh);
        double width = stitchWidth != null ? stitchWidth : height;
        PatternException problem = reason;
        for (Search search : SEARCHES) {
            try {
                Assembly result = split(mesh, width, height, search, solver);
                if (result == null) continue;
                if (seedGiven) LOG.warning("--seed was ignored, because the model was split into parts.");
                LOG.info("The shape branches and was split into " + result.parts.size() + " parts.");
                return result;
            } catch (PatternException e) {
                problem = e;
            }
        }
        throw new PatternException(problem.getMessage() + " The model could not be split into parts automatically. "
                + "Split it in a 3D editor and make one pattern for each part.");
    }

    /** Returns null if there are no limbs. */
    private static Assembly split(TriangleMesh mesh, double width, double height, Search search, Solver solver) {
        // Cut off every limb, even if the body would work sooner: then arms and ears come in equal pairs.
        LimbCutter cutter = new LimbCutter(mesh, height, search.step * Math.max(height, defaultHeight(mesh)));
        cutter.cutAll(search.growth, false);
        if (cutter.limbs.isEmpty()) return null;
        Parameterization main;
        try {
            main = computeBody(cutter.body, width, height, solver);
        } catch (UnsuitableStartException e) {
            // What is left at the joints can be in the way.
            cutter.cutAll(search.growth, true);
            main = computeBody(cutter.body, width, height, solver);
        }
        List<LimbFinder.Limb> limbs = cutter.limbs;
        // Largest first, which also puts the two of a pair next to each other.
        limbs.sort(Comparator.comparingDouble(LimbFinder.Limb::area).reversed());

        List<Parameterization> pieces = new ArrayList<>();
        for (LimbFinder.Limb limb : limbs) {
            pieces.add(Parameterization.computeOpen(limb.mesh(), limb.tip(), limb.length(), width, height, solver));
        }

        List<Parameterization> results = new ArrayList<>(List.of(main));
        List<LimbFinder.Limb> ordered = new ArrayList<>();
        List<Integer> firsts = new ArrayList<>();
        for (List<Integer> group : alike(pieces)) {
            // All of them use the instructions with the least shaping.
            CrochetPattern pattern = group.stream().map(i -> pieces.get(i).pattern())
                    .min(Comparator.comparingInt(CrochetPattern::shaping)).orElseThrow();
            int first = results.size() + 1;
            group.sort(Comparator.comparingDouble(i -> limbs.get(i).tip()[0]));
            for (int i : group) {
                results.add(pieces.get(i).withPattern(pattern));
                ordered.add(limbs.get(i));
                firsts.add(first);
            }
        }
        List<Part> parts = new ArrayList<>(List.of(new Part(main, null, "body", 1)));
        for (int i = 0; i < ordered.size(); i++) {
            parts.add(new Part(results.get(i + 1), joint(results, i + 1, ordered.get(i)),
                    place(mesh, ordered.get(i).tip()), firsts.get(i)));
        }
        return new Assembly(List.copyOf(parts));
    }

    /** Indices of the pieces, with similar ones such as two arms in the same group. */
    private static List<List<Integer>> alike(List<Parameterization> pieces) {
        List<List<Integer>> groups = new ArrayList<>();
        for (int i = 0; i < pieces.size(); i++) {
            CrochetPattern pattern = pieces.get(i).pattern();
            List<Integer> group = groups.stream()
                    .filter(g -> g.stream().anyMatch(k -> pieces.get(k).pattern().isLike(pattern)))
                    .findFirst().orElse(null);
            if (group == null) {
                group = new ArrayList<>();
                groups.add(group);
            }
            group.add(i);
        }
        return groups;
    }

    /** Describes where a point is on the model, as seen in the viewer: x to the right, y up, z to the front. */
    static String place(TriangleMesh mesh, double[] point) {
        double[][] bounds = mesh.bounds();
        String[][] names = {{"left", "right"}, {"lower", "upper"}, {"back", "front"}};
        String[] found = new String[3];
        for (int k = 0; k < 3; k++) {
            double position = 2 * (point[k] - bounds[0][k]) / (bounds[1][k] - bounds[0][k]) - 1;
            found[k] = Math.abs(position) < (k == 0 ? SIDE : MIDDLE) ? null : names[k][position < 0 ? 0 : 1];
        }
        if (found[0] == null && found[2] == null && found[1] != null) return found[1].equals("upper") ? "top" : "bottom";
        String text = Stream.of(found[1], found[2], found[0]).filter(Objects::nonNull).collect(Collectors.joining(" "));
        return text.isEmpty() ? "middle" : text;
    }

    /**
     * Cuts the limbs off a model. They are searched for in steps that do not depend on the stitches,
     * so that the model is split in the same way at every size. The same cuts are then made after
     * whole rows, so that nothing is lost at the joints.
     */
    private static final class LimbCutter {
        private final double rowHeight;
        private final double detail;
        private final List<LimbFinder.Limb> found = new ArrayList<>();
        private TriangleMesh searched;
        private final List<LimbFinder.Limb> limbs = new ArrayList<>();
        private TriangleMesh body;

        LimbCutter(TriangleMesh mesh, double rowHeight, double detail) {
            this.rowHeight = rowHeight;
            this.detail = detail;
            searched = mesh;
            body = mesh;
        }

        void cutAll(double growth, boolean stubs) {
            while (found.size() < MAX_LIMBS) {
                LimbFinder.Limb next = LimbFinder.find(searched, detail, found, growth, stubs);
                if (next == null) return;
                found.add(next);
                searched = next.body();
                LimbFinder.Limb limb = LimbFinder.cut(body, next.tip(), Math.rint(next.length() / rowHeight) * rowHeight);
                if (limb == null) throw new PatternException("A limb could not be cut off after a whole row.");
                limbs.add(limb);
                body = limb.body();
            }
        }
    }

    /** Starts below the middle if possible, because the lowest point can be the edge of a leg's joint. */
    private static Parameterization computeBody(TriangleMesh body, double width, double height, Solver solver) {
        double[] center = new double[3];
        double area = 0;
        for (int t = 0; t < body.triangleCount(); t++) {
            for (int v : body.triangle(t)) center = Vec3.addScaled(center, body.position(v), body.area(t) / 3);
            area += body.area(t);
        }
        center = Vec3.scale(center, 1 / area);
        double[] start = null;
        double lowest = Double.MAX_VALUE;
        for (int v = 0; v < body.vertexCount(); v++) {
            double[] p = body.position(v);
            // Being in the middle matters more than being low.
            double score = p[1] + 3 * Math.hypot(p[0] - center[0], p[2] - center[2]);
            if (score < lowest) {
                lowest = score;
                start = p;
            }
        }
        try {
            return Parameterization.compute(body, start, width, height, solver);
        } catch (PatternException e) {
            return Parameterization.compute(body, null, width, height, solver);
        }
    }

    private static double defaultHeight(TriangleMesh mesh) {
        double[] f = GeodesicDistance.compute(mesh, SeedSelector.lowest(mesh));
        return f[Seam.farthestVertex(mesh, f)] / (DEFAULT_ROWS + 0.5);
    }

    private record Place(double distance, int row, int stitch) {}

    /** Finds the part that lies under the opening of a limb, and the stitches there. */
    private static Joint joint(List<Parameterization> parts, int limbIndex, LimbFinder.Limb limb) {
        double[] middle = limb.jointCenter();
        Joint best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < parts.size(); i++) {
            if (i == limbIndex) continue;
            TreeSet<Integer> rows = new TreeSet<>();
            double distance = 0;
            for (double[] p : limb.joint()) {
                Place place = closest(parts.get(i), p);
                rows.add(place.row);
                distance += place.distance;
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                Place center = closest(parts.get(i), middle);
                best = new Joint(i + 1, rows.first(), rows.last(), center.row, center.stitch);
            }
        }
        return best;
    }

    private static Place closest(Parameterization part, double[] point) {
        Place best = null;
        for (int r = 0; r < part.pattern().rowCount(); r++) {
            Row row = part.rows().get(r);
            double g = row.closest(point);
            double distance = Vec3.distance(row.at(g).position(), point);
            if (best == null || distance < best.distance) {
                int count = part.pattern().stitches(r);
                int stitch = (int) Math.min(count - 1, Math.floor(g / row.length() * count));
                best = new Place(distance, r + 1, Math.max(0, stitch) + 1);
            }
        }
        return best;
    }

    public int totalRows() {
        return parts.stream().mapToInt(p -> p.result.pattern().rowCount()).sum();
    }

    public int totalStitches() {
        return parts.stream().mapToInt(p -> p.result.pattern().totalStitches()).sum();
    }

    /** Remarks about instructions that are hard to crochet. */
    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            String prefix = parts.size() == 1 ? "" : "Part " + (i + 1) + ": ";
            for (String warning : parts.get(i).result.pattern().warnings()) warnings.add(prefix + warning);
        }
        if (parts.size() == 1) return warnings;
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            int row = part.result.pattern().narrowRow();
            if (row > 0) {
                warnings.add("Part " + (i + 1) + " gets narrow at row " + row + " and then wide again, so it may "
                        + "contain two parts, such as a body and a head." + CHECK);
            }
            // A head can be on one side of a tilted model, but it is much larger than an arm.
            boolean sideways = part.place.endsWith("left") || part.place.endsWith("right");
            boolean small = part.result.pattern().totalStitches()
                    < HEAD_FRACTION * parts.get(0).result.pattern().totalStitches();
            if (sideways && small && parts.stream().filter(p -> p.first == part.first).count() == 1) {
                warnings.add("Part " + (i + 1) + " (" + part.place + ") has no equal on the other side, "
                        + "so one may have been missed." + CHECK);
            }
        }
        return warnings;
    }
}
