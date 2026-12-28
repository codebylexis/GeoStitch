package geostitch.viewer;

import com.jme3.scene.Mesh;
import com.jme3.scene.VertexBuffer;
import com.jme3.util.BufferUtils;
import geostitch.mesh.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Collects many small colored markers in a single mesh, so that thousands of them
 * cost one draw call and one material.
 */
final class MarkerMesh {
    private final List<double[]> corners = new ArrayList<>();
    private final List<float[]> colors = new ArrayList<>();

    /** Adds an octahedron, which looks like a dot at marker size. */
    void addDot(double[] center, double radius, float[] color) {
        for (int x = -1; x <= 1; x += 2) {
            for (int y = -1; y <= 1; y += 2) {
                for (int z = -1; z <= 1; z += 2) {
                    double[] a = {center[0] + x * radius, center[1], center[2]};
                    double[] b = {center[0], center[1] + y * radius, center[2]};
                    double[] c = {center[0], center[1], center[2] + z * radius};
                    boolean outward = x * y * z > 0;
                    addTriangle(a, outward ? b : c, outward ? c : b, color);
                }
            }
        }
    }

    /** Adds a thin pyramid that points along the given vector and is as long as it. */
    void addArrow(double[] base, double[] vector, double radius, float[] color) {
        double length = Vec3.norm(vector);
        if (!(length > 0)) return;
        double[] direction = Vec3.scale(vector, 1 / length);
        double[] helper = Math.abs(direction[0]) < 0.9 ? new double[] {1, 0, 0} : new double[] {0, 1, 0};
        double[] u = Vec3.cross(direction, helper);
        u = Vec3.scale(u, radius / Vec3.norm(u));
        double[] v = Vec3.cross(direction, u);
        double[] tip = Vec3.addScaled(base, vector, 1);
        double[][] ring = {Vec3.addScaled(base, u, 1), Vec3.addScaled(base, v, 1),
            Vec3.addScaled(base, u, -1), Vec3.addScaled(base, v, -1)};
        for (int k = 0; k < 4; k++) addTriangle(ring[k], ring[(k + 1) % 4], tip, color);
        addTriangle(ring[0], ring[2], ring[1], color);
        addTriangle(ring[0], ring[3], ring[2], color);
    }

    private void addTriangle(double[] a, double[] b, double[] c, float[] color) {
        corners.add(a);
        corners.add(b);
        corners.add(c);
        colors.add(color);
    }

    Mesh build() {
        float[] position = new float[corners.size() * 3];
        float[] color = new float[corners.size() * 4];
        for (int i = 0; i < corners.size(); i++) {
            for (int k = 0; k < 3; k++) {
                position[3 * i + k] = (float) corners.get(i)[k];
                color[4 * i + k] = colors.get(i / 3)[k];
            }
            color[4 * i + 3] = 1;
        }
        Mesh mesh = new Mesh();
        mesh.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(position));
        mesh.setBuffer(VertexBuffer.Type.Color, 4, BufferUtils.createFloatBuffer(color));
        mesh.updateBound();
        return mesh;
    }
}
