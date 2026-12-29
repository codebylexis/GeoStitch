package geostitch;

import geostitch.mesh.MeshValidator;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.FabricDrift;
import geostitch.pattern.Row;
import geostitch.solver.ConjugateGradientSolver;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Draws the figures of the README. Run with {@code ./gradlew figures}. */
public final class ReadmeFigures {
    private static final String INK = "#191919";
    private static final String SECONDARY = "#666666";
    private static final String GRID = "#e4e4e4";
    private static final String BLUE = "#257de0";
    private static final String ORANGE = "#f47230";
    private static final String AQUA = "#00b894";
    private static final int[] LIGHT_BLUE = {0xcc, 0xe3, 0xfd};
    private static final int[] DARK_BLUE = {0x0e, 0x3d, 0x7e};

    private final StringBuilder svg = new StringBuilder();
    private double angle;
    private double centerX;
    private double centerY;
    private double scale;

    private ReadmeFigures() {}

    public static void main(String[] args) throws IOException {
        Path folder = Files.createDirectories(Path.of(args[0]));
        Files.writeString(folder.resolve("pipeline.svg"), new ReadmeFigures().pipeline());
        Files.writeString(folder.resolve("shaping.svg"), new ReadmeFigures().shaping());
        YarnRendering.write(folder.resolve("yarn.png"));
    }

    private static Parameterization compute(TriangleMesh mesh, double size) {
        return Parameterization.compute(MeshValidator.validate(mesh), null, size, size, new ConjugateGradientSolver());
    }

    private static TriangleMesh pear() {
        return TestMeshes.map(TestMeshes.icosphere(3), p -> {
            double width = 1 - 0.42 * p[1];
            return new double[] {width * p[0], 1.35 * p[1], width * p[2]};
        });
    }

    /** The same model after each stage of the computation. */
    private String pipeline() {
        Parameterization result = compute(pear(), 0.17);
        TriangleMesh mesh = result.cut().mesh();
        int[] seam = result.cut().startSide();
        double[] middle = mesh.position(seam[seam.length / 2]);
        angle = -Math.atan2(middle[0], middle[2]) - Math.toRadians(25);
        scale = 78;
        centerY = 188;
        open(1000, 380, "The four stages of GeoStitch on a pear-shaped model: mesh, distance from the start, "
                + "rows with the seam, and stitches");
        String[] titles = {"1. Mesh", "2. Distance f", "3. Rows and seam", "4. Stitches"};
        String[] notes = {"checked and refined", "from the start point", "one stitch height apart", "matched row to row"};
        double[] f = result.cut().f();
        double total = f[seam[seam.length - 1]];
        for (int panel = 0; panel < 4; panel++) {
            centerX = 125 + 250 * panel;
            text(centerX, 34, 17, INK, "middle", "600", titles[panel]);
            text(centerX, 55, 13, SECONDARY, "middle", "400", notes[panel]);
            for (int t = 0; t < mesh.triangleCount(); t++) {
                if (depth(mesh.normal(t)) <= 0) continue;
                int[] tri = mesh.triangle(t);
                double mean = (f[tri[0]] + f[tri[1]] + f[tri[2]]) / 3 / total;
                String fill = panel == 1 ? blend(mean) : gray(mesh.normal(t));
                polygon(fill, panel == 0 ? "#8a8a8a" : fill, mesh.position(tri[0]), mesh.position(tri[1]),
                        mesh.position(tri[2]));
            }
            if (panel == 2) drawRows(result);
            if (panel == 3) drawStitches(result);
        }
        gradientLegend(375, 340);
        lineLegend(575, 340, INK, "row");
        lineLegend(640, 340, BLUE, "seam");
        dotLegend(768, 340, SECONDARY, "plain");
        dotLegend(830, 340, ORANGE, "increase");
        dotLegend(913, 340, AQUA, "decrease");
        return close();
    }

    private void drawRows(Parameterization result) {
        for (Row row : result.rows()) {
            for (int i = 1; i < row.points().size(); i++) {
                double[] a = row.points().get(i - 1).position();
                double[] b = row.points().get(i).position();
                int t = row.points().get(i - 1).triangle();
                if (depth(result.cut().mesh().normal(t)) > 0) segment(a, b, INK, 1.3);
            }
        }
        int[] seam = result.cut().startSide();
        for (int i = 1; i < seam.length; i++) {
            TriangleMesh mesh = result.cut().mesh();
            if (depth(mesh.normal(mesh.trianglesOnEdge(seam[i - 1], seam[i])[0])) > 0) {
                segment(mesh.position(seam[i - 1]), mesh.position(seam[i]), BLUE, 3.5);
            }
        }
    }

    private void drawStitches(Parameterization result) {
        for (int r = 0; r < result.pattern().rowCount(); r++) {
            Row row = result.rows().get(r);
            int count = result.pattern().stitches(r);
            int stitch = 0;
            int[] steps = r == 0 ? new int[0] : result.pattern().steps(r);
            String[] colors = new String[count];
            Arrays.fill(colors, SECONDARY);
            for (int step : steps) {
                for (int k = 0; k < Math.max(step, 1); k++) {
                    if (step != 1) colors[stitch + k] = step > 1 ? ORANGE : AQUA;
                }
                stitch += Math.max(step, 1);
            }
            for (int i = 0; i < count; i++) {
                Row.Point p = row.at((i + 0.5) / count * row.length());
                if (depth(result.cut().mesh().normal(p.triangle())) <= 0.08) continue;
                double[] q = project(p.position());
                circle(q[0], q[1], colors[i].equals(SECONDARY) ? 2.4 : 4, colors[i]);
            }
        }
    }

    /** How far stitches end up from their place, with and without shaping that follows the surface. */
    private String shaping() {
        Parameterization result = compute(TestMeshes.blob(), 0.08);
        List<Double> even = FabricDrift.perRow(result, true);
        List<Double> used = FabricDrift.perRow(result, false);
        open(760, 360, "Line chart for an irregular shape: with evenly spread shaping, stitches drift up to "
                + String.format(Locale.ROOT, "%.1f", even.stream().max(Double::compare).orElseThrow())
                + " stitches from their place; with GeoStitch at most "
                + String.format(Locale.ROOT, "%.1f", used.stream().max(Double::compare).orElseThrow()));
        text(24, 32, 17, INK, "start", "600", "Shaping that follows the surface keeps stitches in place");
        text(24, 54, 13, SECONDARY, "start", "400",
                "Distance of stitches from their place on an irregular shape, in stitches (RMS per row)");
        double left = 50;
        double right = 610;
        double bottom = 310;
        double unit = 55;
        for (int y = 0; y <= 4; y++) {
            line(left, bottom - y * unit, right, bottom - y * unit, y == 0 ? "#b0b0b0" : GRID, 1);
            text(left - 10, bottom - y * unit + 4, 12, SECONDARY, "end", "400", String.valueOf(y));
        }
        int first = FabricDrift.FIRST_ROW + 2;
        int last = first + even.size() - 1;
        double step = (right - left) / (last - first);
        for (int row = 10; row <= last; row += 10) {
            text(left + (row - first) * step, bottom + 20, 12, SECONDARY, "middle", "400", String.valueOf(row));
        }
        text((left + right) / 2, bottom + 40, 12, SECONDARY, "middle", "400", "Row");
        curve(even, left, bottom, step, unit, ORANGE, "Evenly spread");
        curve(used, left, bottom, step, unit, BLUE, "GeoStitch");
        return close();
    }

    private void curve(List<Double> values, double left, double bottom, double step, double unit,
                       String color, String label) {
        svg.append("<polyline fill=\"none\" stroke-width=\"2\" stroke-linejoin=\"round\" stroke-linecap=\"round\" stroke=\"")
                .append(color).append("\" points=\"");
        for (int i = 0; i < values.size(); i++) {
            svg.append(number(left + i * step)).append(',').append(number(bottom - values.get(i) * unit)).append(' ');
        }
        svg.append("\"/>\n");
        double x = left + (values.size() - 1) * step;
        double y = bottom - values.get(values.size() - 1) * unit;
        circle(x, y, 4, color);
        text(x + 12, y + 4, 13, INK, "start", "600", label);
    }

    private void open(int width, int height, String description) {
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ").append(width).append(' ').append(height)
                .append("\" width=\"").append(width).append("\" height=\"").append(height)
                .append("\" role=\"img\" font-family=\"-apple-system, 'Segoe UI', Helvetica, Arial, sans-serif\">\n<title>")
                .append(description).append("</title>\n<rect width=\"100%\" height=\"100%\" rx=\"10\" fill=\"#ffffff\"/>\n");
    }

    private String close() {
        return svg.append("</svg>\n").toString();
    }

    /** Turns the model about its vertical axis and tilts it slightly towards the viewer. */
    private double[] turn(double[] p) {
        double x = Math.cos(angle) * p[0] + Math.sin(angle) * p[2];
        double z = -Math.sin(angle) * p[0] + Math.cos(angle) * p[2];
        double tilt = Math.toRadians(14);
        return new double[] {x, Math.cos(tilt) * p[1] - Math.sin(tilt) * z, Math.sin(tilt) * p[1] + Math.cos(tilt) * z};
    }

    private double depth(double[] normal) {
        return turn(normal)[2];
    }

    private double[] project(double[] p) {
        double[] q = turn(p);
        return new double[] {centerX + scale * q[0], centerY - scale * q[1]};
    }

    private String gray(double[] normal) {
        double[] n = turn(normal);
        double light = Math.max(0, Vec3.dot(n, new double[] {-0.4, 0.5, 0.77}));
        int value = (int) (205 + 42 * light);
        return String.format("#%02x%02x%02x", value, value, value);
    }

    private static String blend(double t) {
        int[] c = new int[3];
        for (int k = 0; k < 3; k++) c[k] = (int) Math.round(LIGHT_BLUE[k] + t * (DARK_BLUE[k] - LIGHT_BLUE[k]));
        return String.format("#%02x%02x%02x", c[0], c[1], c[2]);
    }

    private void gradientLegend(double x, double y) {
        for (int i = 0; i < 20; i++) {
            svg.append(String.format(Locale.ROOT, "<rect x=\"%.1f\" y=\"%.1f\" width=\"4.5\" height=\"8\" fill=\"%s\"/>\n",
                    x - 40 + 4 * i, y - 8, blend(i / 19.0)));
        }
        text(x - 48, y, 12, SECONDARY, "end", "400", "near");
        text(x + 48, y, 12, SECONDARY, "start", "400", "far");
    }

    private void lineLegend(double x, double y, String color, String label) {
        line(x, y - 4, x + 16, y - 4, color, 2.5);
        text(x + 22, y, 12, SECONDARY, "start", "400", label);
    }

    private void dotLegend(double x, double y, String color, String label) {
        circle(x, y - 4, 4, color);
        text(x + 9, y, 12, SECONDARY, "start", "400", label);
    }

    private void segment(double[] a, double[] b, String color, double width) {
        double[] p = project(a);
        double[] q = project(b);
        line(p[0], p[1], q[0], q[1], color, width);
    }

    private void line(double x1, double y1, double x2, double y2, String color, double width) {
        svg.append("<path d=\"M").append(number(x1)).append(' ').append(number(y1)).append('L').append(number(x2))
                .append(' ').append(number(y2)).append("\" stroke=\"").append(color).append("\" stroke-width=\"")
                .append(width).append("\" stroke-linecap=\"round\"/>\n");
    }

    private void circle(double x, double y, double radius, String color) {
        svg.append("<circle cx=\"").append(number(x)).append("\" cy=\"").append(number(y)).append("\" r=\"")
                .append(radius).append("\" fill=\"").append(color).append("\"/>\n");
    }

    private void polygon(String fill, String stroke, double[]... corners) {
        svg.append("<path d=\"");
        for (int i = 0; i < corners.length; i++) {
            double[] p = project(corners[i]);
            svg.append(i == 0 ? 'M' : 'L').append(number(p[0])).append(' ').append(number(p[1]));
        }
        svg.append("Z\" fill=\"").append(fill).append("\" stroke=\"").append(stroke).append("\" stroke-width=\"0.6\"/>\n");
    }

    private void text(double x, double y, int size, String color, String anchor, String weight, String content) {
        svg.append("<text x=\"").append(number(x)).append("\" y=\"").append(number(y)).append("\" font-size=\"").append(size)
                .append("\" fill=\"").append(color).append("\" text-anchor=\"").append(anchor).append("\" font-weight=\"")
                .append(weight).append("\">").append(content).append("</text>\n");
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
