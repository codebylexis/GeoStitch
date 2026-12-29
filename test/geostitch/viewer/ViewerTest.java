package geostitch.viewer;

import com.jme3.system.JmeContext;
import geostitch.Assembly;
import geostitch.TestMeshes;
import geostitch.mesh.MeshException;
import geostitch.mesh.MeshValidator;
import geostitch.mesh.TriangleMesh;
import geostitch.solver.ConjugateGradientSolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the viewer without a window. Like the window on Windows and Linux, it then has a
 * thread of its own, so these tests notice if open() does not wait for it.
 */
@Timeout(60)
class ViewerTest {
    private final TriangleMesh mesh = MeshValidator.validate(TestMeshes.icosphere(2));

    private Assembly compute() {
        return Assembly.compute(mesh, null, null, null, new ConjugateGradientSolver());
    }

    private static CompletableFuture<Boolean> open(Viewer viewer) {
        return CompletableFuture.supplyAsync(() -> viewer.open(JmeContext.Type.Headless));
    }

    private boolean openAndClose(Callable<Assembly> computation, Function<Assembly, String> delivery) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        Viewer viewer = new Viewer(mesh, () -> {
            try {
                return computation.call();
            } catch (Exception e) {
                done.countDown();
                throw e;
            }
        }, result -> {
            String problem = delivery.apply(result);
            done.countDown();
            return problem;
        });
        CompletableFuture<Boolean> result = open(viewer);
        done.await();
        assertThrows(TimeoutException.class, () -> result.get(500, TimeUnit.MILLISECONDS), "closed by itself");
        viewer.stop();
        return result.get();
    }

    @Test
    void windowStaysOpenUntilItIsClosed() throws Exception {
        assertTrue(openAndClose(this::compute, result -> null));
    }

    @Test
    void failuresAreReported() throws Exception {
        assertFalse(openAndClose(this::compute, result -> "disk full"));
        assertFalse(openAndClose(() -> {
            throw new MeshException("expected by the test");
        }, result -> null));
    }

    @Test
    void closingBeforeThePatternIsReadyIsAFailure() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        Viewer viewer = new Viewer(mesh, () -> {
            started.countDown();
            Thread.sleep(Long.MAX_VALUE);
            return null;
        }, result -> null);
        CompletableFuture<Boolean> result = open(viewer);
        started.await();
        viewer.stop();
        assertFalse(result.get());
        assertTrue(viewer.closedEarly());
    }
}
