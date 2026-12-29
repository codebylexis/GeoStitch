package geostitch;

import geostitch.mesh.MeshValidator;
import geostitch.mesh.ObjReader;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.Row;
import geostitch.solver.ConjugateGradientSolver;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;

/**
 * Draws the example teddy with a V of yarn at the place of every stitch of its pattern.
 * This shows where the stitches go; it is not a simulation of how yarn behaves.
 */
final class YarnRendering {
    private static final int WIDTH = 900;
    private static final int HEIGHT = 860;
    /** The picture is computed this many times larger and then averaged. */
    private static final int SAMPLES = 3;
    private static final double STITCH = 0.1;
    private static final double[] BACKGROUND = {0.965, 0.95, 0.925};
    private static final double[] BROWN = {0.72, 0.47, 0.29};
    private static final double[] CREAM = {0.93, 0.80, 0.62};
    private static final double[] LIGHT = Vec3.scale(new double[] {-0.45, 0.6, 0.75}, 1 / Math.sqrt(1.125));

    private final int width = WIDTH * SAMPLES;
    private final int height = HEIGHT * SAMPLES;
    private final double[] depth = new double[width * height];
    private final float[][] color = new float[width * height][];
    private final double scale = 0.84 * height / 4.8;

    private YarnRendering() {
        Arrays.fill(depth, Double.NEGATIVE_INFINITY);
    }

    static void write(Path file) throws IOException {
        TriangleMesh mesh = MeshValidator.validate(ObjReader.read(Path.of("examples", "teddy.obj")));
        Assembly teddy = Assembly.compute(mesh, null, STITCH, STITCH, new ConjugateGradientSolver());
        YarnRendering rendering = new YarnRendering();
        for (int i = 0; i < teddy.parts().size(); i++) {
            // Body and head in brown, the pairs of limbs in turn.
            rendering.draw(teddy.parts().get(i).result(), i < 2 || i == 4 || i == 5 ? BROWN : CREAM);
        }
        ImageIO.write(rendering.image(), "png", file.toFile());
    }

    private void draw(Parameterization part, double[] yarn) {
        TriangleMesh mesh = part.cut().mesh();
        double last = part.rows().get(part.pattern().rowCount() - 1).f();
        for (int t = 0; t < mesh.triangleCount(); t++) {
            double[] f = part.cut().f();
            int[] tri = mesh.triangle(t);
            if (Math.max(f[tri[0]], Math.max(f[tri[1]], f[tri[2]])) <= last) backing(mesh, t, yarn);
        }
        for (int r = 0; r < part.pattern().rowCount(); r++) {
            Row row = part.rows().get(r);
            int count = part.pattern().stitches(r);
            double half = 0.46 * row.measuredLength() / count;
            for (int i = 0; i < count; i++) {
                Row.Point point = row.at((i + 0.5) / count * row.length());
                double[] normal = mesh.normal(point.triangle());
                double[] up = mesh.gradient(point.triangle(), part.cut().f());
                up = Vec3.scale(up, 1 / Vec3.norm(up));
                double[] side = Vec3.cross(normal, up);
                double[] bottom = Vec3.addScaled(point.position(), up, -0.95 * STITCH);
                double[] top = Vec3.addScaled(point.position(), up, 0.1 * STITCH);
                strand(bottom, Vec3.addScaled(top, side, -half), normal, 1, yarn);
                strand(bottom, Vec3.addScaled(top, side, half), normal, -1, yarn);
            }
        }
    }

    /** Fills a triangle slightly below the surface with dark yarn, which shows in the gaps between stitches. */
    private void backing(TriangleMesh mesh, int t, double[] yarn) {
        double[][] p = new double[3][];
        for (int k = 0; k < 3; k++) {
            p[k] = turn(Vec3.addScaled(mesh.position(mesh.triangle(t)[k]), mesh.normal(t), -0.1 * STITCH));
        }
        double longest = Math.max(Vec3.distance(p[0], p[1]), Math.max(Vec3.distance(p[1], p[2]), Vec3.distance(p[2], p[0])));
        int steps = (int) Math.ceil(2 * scale * longest);
        for (int i = 0; i <= steps; i++) {
            for (int j = 0; j <= steps - i; j++) {
                double[] q = new double[3];
                q = Vec3.addScaled(q, p[0], (double) i / steps);
                q = Vec3.addScaled(q, p[1], (double) j / steps);
                q = Vec3.addScaled(q, p[2], (double) (steps - i - j) / steps);
                int index = (int) (height / 2.0 - scale * (q[1] - 0.1)) * width + (int) (width / 2.0 + scale * q[0]);
                if (q[2] <= depth[index]) continue;
                depth[index] = q[2];
                color[index] = new float[] {(float) (0.3 * yarn[0]), (float) (0.3 * yarn[1]), (float) (0.3 * yarn[2])};
            }
        }
    }

    /** One leg of a stitch: a bent, twisted strand made of overlapping balls. */
    private void strand(double[] from, double[] to, double[] normal, int twist, double[] yarn) {
        int balls = 24;
        double[] along = turn(Vec3.scale(Vec3.sub(to, from), 1 / Vec3.distance(from, to)));
        double[] across = Vec3.cross(turn(normal), along);
        for (int i = 0; i <= balls; i++) {
            double s = (double) i / balls;
            double lift = STITCH * (0.05 + 0.2 * Math.sin(Math.PI * s));
            double[] center = turn(Vec3.addScaled(Vec3.lerp(from, to, s), normal, lift));
            ball(center, STITCH * (0.2 + 0.09 * Math.sin(Math.PI * s)), s, across, turn(normal), twist, yarn);
        }
    }

    private void ball(double[] center, double radius, double s, double[] across, double[] normal, int twist, double[] yarn) {
        double x = width / 2.0 + scale * center[0];
        double y = height / 2.0 - scale * (center[1] - 0.1);
        double r = scale * radius;
        for (int py = (int) Math.max(0, y - r); py <= Math.min(height - 1, y + r); py++) {
            for (int px = (int) Math.max(0, x - r); px <= Math.min(width - 1, x + r); px++) {
                double dx = (px - x) / r;
                double dy = (y - py) / r;
                double rest = 1 - dx * dx - dy * dy;
                if (rest < 0) continue;
                double[] n = {dx, dy, Math.sqrt(rest)};
                double z = center[2] + radius * n[2];
                int index = py * width + px;
                if (z <= depth[index]) continue;
                depth[index] = z;
                double plies = Math.cos(2 * Math.PI * (2.5 * s + twist * 0.7 * Vec3.dot(n, across)));
                double hollow = 0.55 + 0.45 * Math.max(0, Vec3.dot(n, normal));
                double diffuse = 0.5 * Math.max(0, Vec3.dot(n, LIGHT)) + 0.5 * Math.max(0, Vec3.dot(normal, LIGHT));
                double light = (0.38 + 0.78 * diffuse) * hollow * (0.93 + 0.09 * plies);
                color[index] = new float[] {(float) (yarn[0] * light), (float) (yarn[1] * light), (float) (yarn[2] * light)};
            }
        }
    }

    /** Turns the model slightly, so that it does not look flat. */
    private static double[] turn(double[] p) {
        double a = Math.toRadians(-18);
        double b = Math.toRadians(8);
        double x = Math.cos(a) * p[0] + Math.sin(a) * p[2];
        double z = -Math.sin(a) * p[0] + Math.cos(a) * p[2];
        return new double[] {x, Math.cos(b) * p[1] - Math.sin(b) * z, Math.sin(b) * p[1] + Math.cos(b) * z};
    }

    private BufferedImage image() {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int rgb = 0;
                for (int k = 0; k < 3; k++) {
                    double sum = 0;
                    for (int i = 0; i < SAMPLES * SAMPLES; i++) {
                        float[] c = color[(y * SAMPLES + i / SAMPLES) * width + x * SAMPLES + i % SAMPLES];
                        sum += c == null ? BACKGROUND[k] : Math.min(1, c[k]);
                    }
                    rgb = rgb << 8 | (int) Math.round(255 * sum / (SAMPLES * SAMPLES));
                }
                image.setRGB(x, y, rgb);
            }
        }
        return image;
    }
}
