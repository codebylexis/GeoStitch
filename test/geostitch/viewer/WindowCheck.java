package geostitch.viewer;

import geostitch.Assembly;
import geostitch.TestMeshes;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.TriangleMesh;
import geostitch.solver.ConjugateGradientSolver;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Opens a real window, checks that it is still open some seconds after the pattern was
 * finished, and closes it. Run with {@code ./gradlew windowCheck}; needs a display.
 */
public final class WindowCheck {
    private static final int SECONDS_OPEN = 5;

    private WindowCheck() {}

    public static void main(String[] args) throws InterruptedException {
        TriangleMesh mesh = MeshValidator.validate(TestMeshes.horned());
        CountDownLatch delivered = new CountDownLatch(1);
        CountDownLatch returned = new CountDownLatch(1);
        Viewer viewer = new Viewer(mesh,
                () -> Assembly.compute(mesh, null, null, null, new ConjugateGradientSolver()), result -> {
                    delivered.countDown();
                    return null;
                });
        boolean[] stayedOpen = new boolean[1];
        Thread closer = new Thread(() -> {
            try {
                if (delivered.await(60, TimeUnit.SECONDS)) {
                    stayedOpen[0] = !returned.await(SECONDS_OPEN, TimeUnit.SECONDS);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            viewer.stop();
        }, "closer");
        closer.setDaemon(true);
        closer.start();

        boolean success = viewer.open();
        returned.countDown();
        closer.join();
        System.out.println("Stayed open: " + stayedOpen[0] + ", closed without errors: " + success);
        System.exit(stayedOpen[0] && success ? 0 : 1);
    }
}
