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
import com.jme3.scene.Geometry;
import com.jme3.scene.Mesh;
import com.jme3.scene.Node;
import com.jme3.scene.VertexBuffer;
import com.jme3.system.AppSettings;
import com.jme3.util.BufferUtils;
import geostitch.Parameterization;
import geostitch.mesh.MeshException;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import geostitch.pattern.PatternException;
import geostitch.pattern.Row;

import java.util.List;
import java.util.concurrent.Callable;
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
    private static final float[] SEAM_COLOR = {0.2f, 0.45f, 1f};
    private static final float[] ARROW_COLOR = {1f, 0.15f, 0.1f};

    private final TriangleMesh mesh;
    private final Callable<Parameterization> computation;
    private final Function<Parameterization, String> delivery;
    private final double[] center;
    private final double radius;

    /** Holds the mesh and everything drawn on it, so that they always move together. */
    private final Node surface = new Node("surface");
    private BitmapText status;
    private volatile boolean failed;

    /**
     * @param mesh        a mesh whose triangles face outward
     * @param computation runs in the background while the window is open
     * @param delivery    receives the result; returns null, or a message to show if it could not be saved
     */
    public Viewer(TriangleMesh mesh, Callable<Parameterization> computation,
                  Function<Parameterization, String> delivery) {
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
        // Gamma correction causes a black screen on some macOS/Metal drivers.
        appSettings.setGammaCorrection(false);
        setSettings(appSettings);
        setShowSettings(false);
        setDisplayStatView(false);
        setDisplayFps(false);
    }

    /** Opens the window and waits until it is closed. Returns false if anything failed. */
    public boolean open() {
        start(true);
        return !failed;
    }

    /** Called by jMonkeyEngine for errors in the window itself, such as missing OpenGL support. */
    @Override
    public void handleError(String message, Throwable error) {
        failed = true;
        super.handleError(message, error);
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
            Parameterization result = computation.call();
            Mesh overlay = overlay(result);
            Mesh chart = chart(result);
            String problem = delivery.apply(result);
            if (problem != null) failed = true;
            enqueue(() -> show(result, overlay, chart, problem));
        } catch (Throwable e) {
            // Nothing else reports errors on this thread, so catch every kind.
            failed = true;
            // A stack trace only helps with errors that are not about the model.
            if (e instanceof PatternException || e instanceof MeshException) {
                LOG.severe(e.getMessage());
            } else {
                LOG.log(Level.SEVERE, "Computation failed", e);
            }
            String reason = e.getMessage() == null ? e.toString() : e.getMessage();
            enqueue(() -> showStatus("Failed: " + reason, ColorRGBA.Orange));
        }
    }

    private void show(Parameterization result, Mesh overlay, Mesh chartMesh, String problem) {
        addToSurface(markerGeometry("overlay", overlay));
        Geometry chart = markerGeometry("chart", chartMesh);
        rootNode.attachChild(chart);

        // Surface on the left, chart on the right, the pair centered on the origin.
        double chartWidth = longestRow(result);
        double gap = 0.5 * radius;
        double width = 2 * radius + gap + chartWidth;
        surface.setLocalTranslation((float) (radius - width / 2), 0, 0);
        surface.setLocalRotation(new Quaternion().fromAngleAxis(seamAngle(result), Vector3f.UNIT_Y));
        double top = lastRow(result).f();
        chart.setLocalTranslation((float) (width / 2 - chartWidth), (float) (-top / 2), 0);
        frame(width, Math.max(2 * radius, top));
        StringBuilder text = new StringBuilder("Done: " + result.pattern().rowCount() + " rows, "
                + result.pattern().totalStitches() + " stitches");
        if (problem != null) text.append("\n").append(problem);
        for (String warning : result.pattern().warnings()) text.append("\nWarning: ").append(warning);
        boolean clean = problem == null && result.pattern().warnings().isEmpty();
        showStatus(text.toString(), clean ? ColorRGBA.Green : ColorRGBA.Yellow);
    }

    /** Rotation about the vertical axis that brings the seam to the front, slightly left of the middle. */
    private float seamAngle(Parameterization result) {
        int[] seam = result.cut().startSide();
        double[] middle = Vec3.sub(result.cut().mesh().position(seam[seam.length / 2]), center);
        return (float) (-Math.atan2(middle[0], middle[2]) - Math.toRadians(25));
    }

    /** Stitches in every row, arrows on the middle row, and the seam. */
    private Mesh overlay(Parameterization result) {
        MarkerMesh markers = new MarkerMesh();
        double size = markerSize(result);
        eachStitch(result, (row, point, color) -> markers.addDot(point.position(), 0.22 * size, color));

        // Drawing arrows on one row only keeps the surface visible.
        int middle = result.pattern().rowCount() / 2;
        Row row = result.rows().get(middle);
        TriangleMesh cutMesh = result.cut().mesh();
        int stitches = result.pattern().stitches(middle);
        for (int i = 0; i < stitches; i++) {
            Row.Point point = row.at((i + 0.5) / stitches * row.length());
            double[] gradient = cutMesh.gradient(point.triangle(), result.solution().g());
            markers.addArrow(point.position(), Vec3.scale(gradient, 0.9 * size), 0.12 * size, ARROW_COLOR);
        }

        int[] seam = result.cut().startSide();
        for (int i = 0; i + 1 < seam.length; i++) {
            double[] from = cutMesh.position(seam[i]);
            double[] to = cutMesh.position(seam[i + 1]);
            int dots = (int) Math.min(100, Math.ceil(Vec3.distance(from, to) / (0.2 * size)));
            for (int k = 0; k < dots; k++) {
                markers.addDot(Vec3.lerp(from, to, (double) k / dots), 0.15 * size, SEAM_COLOR);
            }
        }
        return markers.build();
    }

    /** The same stitches laid out flat, with g to the right and f upwards. */
    private Mesh chart(Parameterization result) {
        MarkerMesh markers = new MarkerMesh();
        double size = markerSize(result);
        eachStitch(result, (row, point, color) ->
                markers.addDot(new double[] {point.g(), row.f(), 0}, 0.2 * size, color));
        return markers.build();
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
    private static double markerSize(Parameterization result) {
        Row first = result.rows().get(0);
        return Math.min(first.f(), first.length() / result.pattern().stitches(0));
    }

    private static Row lastRow(Parameterization result) {
        return result.rows().get(result.pattern().rowCount() - 1);
    }

    private static double longestRow(Parameterization result) {
        List<Row> rows = result.rows();
        return rows.stream().mapToDouble(Row::length).max().orElseThrow();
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
