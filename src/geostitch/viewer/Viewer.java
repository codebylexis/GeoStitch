package geostitch.viewer;

import com.jme3.app.SimpleApplication;
import com.jme3.font.BitmapText;
import com.jme3.font.Rectangle;
import com.jme3.light.AmbientLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.Material;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Quaternion;
import com.jme3.math.Vector3f;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.AppSettings;
import com.jme3.system.JmeContext;
import com.jme3.util.BufferUtils;
import geostitch.Assembly;
import geostitch.Parameterization;
import geostitch.mesh.ModelException;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.CrochetPattern;
import geostitch.pattern.Row;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Shows the surface with its stitches on the left and the flat (g, f) chart of
 * the same stitches on the right.
 */
public final class Viewer extends SimpleApplication {
    private static final Logger LOG = Logger.getLogger(Viewer.class.getName());
    private static final float FIELD_OF_VIEW = 45;
    private static final int MAX_SHOWN_WARNINGS = 4;
    private static final float[] SEAM_COLOR = {0.2f, 0.45f, 1f};
    private static final float[] ARROW_COLOR = {1f, 0.15f, 0.1f};

    private final TriangleMesh mesh;
    private final Callable<Assembly> computation;
    private final Function<Assembly, String> delivery;
    private final double[] center;
    private final double radius;

    /** Holds the mesh and everything drawn on it, so that they always move together. */
    private final Node surface = new Node("surface");
    private BitmapText status;
    private volatile boolean failed;
    private volatile boolean delivered;
    private final CountDownLatch closed = new CountDownLatch(1);

    /**
     * @param mesh        a mesh whose triangles face outward
     * @param computation runs in the background while the window is open
     * @param delivery    receives the result; returns null, or a message to show if it could not be saved
     */
    public Viewer(TriangleMesh mesh, Callable<Assembly> computation,
                  Function<Assembly, String> delivery) {
        this.mesh = mesh;
        this.computation = computation;
        this.delivery = delivery;
        double[][] bounds = mesh.bounds();
        center = Vec3.lerp(bounds[0], bounds[1], 0.5);
        radius = Vec3.distance(bounds[0], bounds[1]) / 2;

        AppSettings appSettings = new AppSettings(true);
        appSettings.setTitle("GeoStitch");
        appSettings.setResolution(1080, 720);
        appSettings.setVSync(true);
        appSettings.setAudioRenderer(null);
        // Gamma correction causes a black screen on some macOS/Metal drivers.
        appSettings.setGammaCorrection(false);
        setSettings(appSettings);
        setShowSettings(false);
        setDisplayStatView(false);
        setDisplayFps(false);
    }

    /**
     * Opens the window and waits until it is closed. Returns true if the pattern was
     * delivered and nothing failed.
     */
    public boolean open() {
        return open(JmeContext.Type.Display);
    }

    boolean open(JmeContext.Type type) {
        // On macOS this runs the window and returns when it is closed. On other systems it
        // returns at once, and the window runs on a thread of its own.
        start(type);
        try {
            closed.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        return delivered && !failed;
    }

    /** Whether the window was closed while the computation was still running. */
    public boolean closedEarly() {
        return !delivered && !failed;
    }

    @Override
    public void destroy() {
        try {
            super.destroy();
        } finally {
            closed.countDown();
        }
    }

    /** Called by jMonkeyEngine for errors in the window itself, such as missing OpenGL support. */
    @Override
    public void handleError(String message, Throwable error) {
        failed = true;
        try {
            super.handleError(message, error);
        } finally {
            // Without a window, destroy() may never be called.
            closed.countDown();
        }
    }

    @Override
    public void simpleInitApp() {
        viewPort.setBackgroundColor(new ColorRGBA(0.1f, 0.1f, 0.1f, 1f));
        rootNode.attachChild(surface);
        addToSurface(surfaceGeometry());
        addLights();

        status = new BitmapText(guiFont);
        guiNode.attachChild(status);
        showStatus("Computing...", ColorRGBA.Yellow);

        flyCam.setDragToRotate(true);
        inputManager.setCursorVisible(true);
        frame(2 * radius, 2 * radius);

        // A daemon thread, so closing the window during the computation still ends the program.
        Thread worker = new Thread(this::compute, "geostitch-compute");
        worker.setDaemon(true);
        worker.start();
    }

    private void compute() {
        try {
            Assembly result = computation.call();
            Mesh overlay = overlay(result);
            ChartLayout layout = ChartLayout.of(result, 2 * radius);
            Mesh chart = chart(result, layout);
            String problem = delivery.apply(result);
            delivered = true;
            if (problem != null) failed = true;
            enqueue(() -> show(result, overlay, chart, layout, problem));
        } catch (Throwable e) {
            // Nothing else reports errors on this thread, so catch every kind.
            failed = true;
            // A stack trace only helps with errors that are not about the model.
            if (e instanceof ModelException) {
                LOG.severe(e.getMessage());
            } else {
                LOG.log(Level.SEVERE, "Computation failed", e);
            }
            String reason = e.getMessage() == null ? e.toString() : e.getMessage();
            enqueue(() -> showStatus("Failed: " + reason, ColorRGBA.Orange));
        }
    }

    private void show(Assembly result, Mesh overlay, Mesh chartMesh, ChartLayout layout, String problem) {
        addToSurface(markerGeometry("overlay", overlay));
        Node chart = new Node("chart");
        chart.attachChild(markerGeometry("stitches", chartMesh));
        rootNode.attachChild(chart);
        if (result.parts().size() > 1) addPartNumbers(result, layout, chart);

        // Surface on the left, chart on the right, the pair centered on the origin.
        double width = 2 * radius + 0.5 * radius + layout.width();
        surface.setLocalTranslation((float) (radius - width / 2), 0, 0);
        surface.setLocalRotation(new Quaternion().fromAngleAxis(seamAngle(result), Vector3f.UNIT_Y));
        chart.setLocalTranslation((float) (width / 2 - layout.width()), (float) (-layout.height() / 2), 0);
        frame(width, Math.max(2 * radius, layout.height()));

        StringBuilder text = new StringBuilder("Done: ");
        if (result.parts().size() > 1) text.append(result.parts().size()).append(" parts, ");
        text.append(result.totalRows()).append(" rows, ").append(result.totalStitches()).append(" stitches");
        if (problem != null) text.append("\n").append(problem);
        List<String> warnings = result.warnings();
        for (int i = 0; i < Math.min(warnings.size(), MAX_SHOWN_WARNINGS); i++) {
            text.append("\nWarning: ").append(warnings.get(i));
        }
        if (warnings.size() > MAX_SHOWN_WARNINGS) {
            text.append("\n").append(warnings.size() - MAX_SHOWN_WARNINGS).append(" more warnings in the pattern");
        }
        showStatus(text.toString(), problem == null && warnings.isEmpty() ? ColorRGBA.Green : ColorRGBA.Yellow);
    }

    /**
     * Rotation about the vertical axis that brings the seam of a single piece to the front,
     * slightly left of the middle. Models with several parts are shown as they are.
     */
    private float seamAngle(Assembly result) {
        if (result.parts().size() > 1) return 0;
        Parameterization piece = result.parts().get(0).result();
        int[] seam = piece.cut().startSide();
        double[] middle = Vec3.sub(piece.cut().mesh().position(seam[seam.length / 2]), center);
        return (float) (-Math.atan2(middle[0], middle[2]) - Math.toRadians(25));
    }

    /** Stitches in every row, arrows on the middle row, and the seam of every part. */
    private static Mesh overlay(Assembly result) {
        MarkerMesh markers = new MarkerMesh();
        double size = markerSize(result);
        for (Assembly.Part part : result.parts()) {
            Parameterization piece = part.result();
            eachStitch(piece, (row, point, color) -> markers.addDot(point.position(), 0.22 * size, color));

            // Drawing arrows on one row only keeps the surface visible.
            int middle = piece.pattern().rowCount() / 2;
            Row row = piece.rows().get(middle);
            TriangleMesh cutMesh = piece.cut().mesh();
            int stitches = piece.pattern().stitches(middle);
            for (int i = 0; i < stitches; i++) {
                Row.Point point = row.at((i + 0.5) / stitches * row.length());
                double[] gradient = cutMesh.gradient(point.triangle(), piece.solution().g());
                markers.addArrow(point.position(), Vec3.scale(gradient, 0.9 * size), 0.12 * size, ARROW_COLOR);
            }

            int[] seam = piece.cut().startSide();
            for (int i = 0; i + 1 < seam.length; i++) {
                // The cap of an open piece lies inside the model and has no stitches.
                if (part.open() && piece.cut().f()[seam[i + 1]] > lastRow(piece).f()) break;
                double[] from = cutMesh.position(seam[i]);
                double[] to = cutMesh.position(seam[i + 1]);
                int dots = (int) Math.min(100, Math.ceil(Vec3.distance(from, to) / (0.2 * size)));
                for (int k = 0; k < dots; k++) {
                    markers.addDot(Vec3.lerp(from, to, (double) k / dots), 0.15 * size, SEAM_COLOR);
                }
            }
        }
        return markers.build();
    }

    /** The same stitches laid out flat, part by part, with g to the right and f upwards. */
    private static Mesh chart(Assembly result, ChartLayout layout) {
        MarkerMesh markers = new MarkerMesh();
        double size = markerSize(result);
        for (int i = 0; i < result.parts().size(); i++) {
            double[] corner = layout.corners().get(i);
            eachStitch(result.parts().get(i).result(), (row, point, color) -> markers.addDot(
                    new double[] {corner[0] + point.g(), corner[1] + row.f(), 0}, 0.2 * size, color));
        }
        return markers.build();
    }

    /** Numbers the parts as in the pattern, on the chart and next to the start of each limb. */
    private void addPartNumbers(Assembly result, ChartLayout layout, Node chart) {
        double size = 2.5 * markerSize(result);
        for (int i = 0; i < result.parts().size(); i++) {
            double[] corner = layout.corners().get(i);
            BitmapText onChart = partNumber(i, size);
            onChart.setLocalTranslation((float) (corner[0] - 0.8 * size), (float) (corner[1] + 1.5 * size), 0);
            chart.attachChild(onChart);
            if (i == 0) continue;
            double[] start = result.parts().get(i).result().start();
            double[] outward = Vec3.sub(start, center);
            double[] place = Vec3.addScaled(Vec3.sub(start, center), outward, 1.2 * size / Vec3.norm(outward));
            BitmapText onModel = partNumber(i, size);
            onModel.setLocalTranslation((float) (place[0] - onModel.getLineWidth() / 2),
                    (float) (place[1] + onModel.getLineHeight() / 2), (float) place[2]);
            surface.attachChild(onModel);
        }
    }

    private BitmapText partNumber(int index, double size) {
        BitmapText text = new BitmapText(guiFont);
        text.setSize((float) size);
        text.setText(String.valueOf(index + 1));
        text.setQueueBucket(RenderQueue.Bucket.Transparent);
        return text;
    }

    private interface StitchConsumer {
        void accept(Row row, Row.Point point, float[] color);
    }

    private static void eachStitch(Parameterization result, StitchConsumer consumer) {
        double last = lastRow(result).f();
        for (int r = 0; r < result.pattern().rowCount(); r++) {
            Row row = result.rows().get(r);
            int stitches = result.pattern().stitches(r);
            for (int i = 0; i < stitches; i++) {
                double along = (i + 0.5) / stitches;
                consumer.accept(row, row.at(along * row.length()), Colors.forStitch(along, row.f() / last));
            }
        }
    }

    /** Markers are scaled to the shorter side of a stitch, so that they do not overlap. */
    private static double markerSize(Assembly result) {
        CrochetPattern pattern = result.parts().get(0).result().pattern();
        return Math.min(pattern.stitchWidth(), pattern.stitchHeight());
    }

    private static Row lastRow(Parameterization result) {
        return result.rows().get(result.pattern().rowCount() - 1);
    }

    private void addToSurface(Geometry geometry) {
        // Mesh coordinates are kept, and shifted here so that the surface sits at the node's origin.
        geometry.setLocalTranslation((float) -center[0], (float) -center[1], (float) -center[2]);
        surface.attachChild(geometry);
    }

    private Geometry surfaceGeometry() {
        float[] position = new float[mesh.triangleCount() * 9];
        float[] normal = new float[position.length];
        int i = 0;
        for (int t = 0; t < mesh.triangleCount(); t++) {
            for (int v : mesh.triangle(t)) {
                for (int k = 0; k < 3; k++, i++) {
                    position[i] = (float) mesh.position(v)[k];
                    normal[i] = (float) mesh.normal(t)[k];
                }
            }
        }
        Mesh flat = new Mesh();
        flat.setBuffer(VertexBuffer.Type.Position, 3, BufferUtils.createFloatBuffer(position));
        flat.setBuffer(VertexBuffer.Type.Normal, 3, BufferUtils.createFloatBuffer(normal));
        flat.updateBound();

        Material material = new Material(assetManager, "Common/MatDefs/Light/Lighting.j3md");
        material.setBoolean("UseMaterialColors", true);
        material.setColor("Diffuse", ColorRGBA.Gray);
        material.setColor("Ambient", ColorRGBA.White.mult(0.1f));
        Geometry geometry = new Geometry("mesh", flat);
        geometry.setMaterial(material);
        return geometry;
    }

    private Geometry markerGeometry(String name, Mesh markers) {
        Material material = new Material(assetManager, "Common/MatDefs/Misc/Unshaded.j3md");
        material.setBoolean("VertexColor", true);
        Geometry geometry = new Geometry(name, markers);
        geometry.setMaterial(material);
        return geometry;
    }

    private void addLights() {
        AmbientLight ambient = new AmbientLight();
        ambient.setColor(ColorRGBA.White);
        rootNode.addLight(ambient);
        for (int sign = -1; sign <= 1; sign += 2) {
            DirectionalLight light = new DirectionalLight();
            light.setDirection(new Vector3f(sign, sign, sign).normalizeLocal());
            light.setColor(ColorRGBA.White);
            rootNode.addLight(light);
        }
    }

    /** Places the camera so that a region of this size around the origin fits the window. */
    private void frame(double width, double height) {
        float aspect = (float) cam.getWidth() / cam.getHeight();
        double halfHeight = 1.15 * Math.max(height, width / aspect) / 2;
        float distance = (float) (halfHeight / Math.tan(FIELD_OF_VIEW / 2 * FastMath.DEG_TO_RAD) + 0.3 * radius);
        cam.setFrustumPerspective(FIELD_OF_VIEW, aspect, distance / 1000, distance * 20);
        cam.setLocation(new Vector3f(0, 0, distance));
        cam.lookAt(Vector3f.ZERO, Vector3f.UNIT_Y);
        flyCam.setMoveSpeed(distance / 2);
        flyCam.setZoomSpeed(10f);
    }

    private void showStatus(String text, ColorRGBA color) {
        status.setText(text);
        status.setColor(color);
        status.setBox(new Rectangle(0, 0, cam.getWidth() - 20, cam.getHeight()));
        status.setLocalTranslation(10, cam.getHeight() - 10, 0);
    }
}
