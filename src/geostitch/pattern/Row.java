package geostitch.pattern;

import geostitch.mesh.Vec3;

import java.util.List;

/**
 * One row: the curve on the surface at a constant distance f from the seed,
 * running once around from the start side of the seam to the end side.
 */
public record Row(double f, List<Point> points) {

    /** A point of the curve, with the triangle that the curve enters there. */
    public record Point(double[] position, double g, int triangle) {}

    /** Row length according to the stitch coordinate: the jump of g across the seam. */
    public double length() {
        return points.get(points.size() - 1).g - points.get(0).g;
    }

    /** Row length measured along the curve itself. */
    public double measuredLength() {
        double sum = 0;
        for (int i = 1; i < points.size(); i++) {
            sum += Vec3.distance(points.get(i - 1).position, points.get(i).position);
        }
        return sum;
    }

    /** The first point of the row where the stitch coordinate reaches the given value. */
    public Point at(double g) {
        for (int i = 1; i < points.size(); i++) {
            Point a = points.get(i - 1);
            Point b = points.get(i);
            if (b.g >= g) {
                double t = b.g > a.g ? Math.max(0, (g - a.g) / (b.g - a.g)) : 1;
                return new Point(Vec3.lerp(a.position, b.position, t), g, a.triangle);
            }
        }
        return points.get(points.size() - 1);
    }

    /** Stitch coordinate, counted from the start of the row, of the point closest to the given position. */
    public double closest(double[] position) {
        double best = Double.MAX_VALUE;
        double g = 0;
        for (int i = 1; i < points.size(); i++) {
            double[] a = points.get(i - 1).position;
            double[] edge = Vec3.sub(points.get(i).position, a);
            double lengthSquared = Vec3.dot(edge, edge);
            double t = lengthSquared > 0 ? Vec3.dot(Vec3.sub(position, a), edge) / lengthSquared : 0;
            t = Math.max(0, Math.min(1, t));
            double distance = Vec3.distance(position, Vec3.addScaled(a, edge, t));
            if (distance < best) {
                best = distance;
                g = points.get(i - 1).g + t * (points.get(i).g - points.get(i - 1).g);
            }
        }
        return g - points.get(0).g;
    }
}
