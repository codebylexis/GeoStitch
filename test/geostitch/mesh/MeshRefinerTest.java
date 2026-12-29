package geostitch.mesh;

import geostitch.TestMeshes;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class MeshRefinerTest {

    private static double area(TriangleMesh mesh) {
        double area = 0;
        for (int t = 0; t < mesh.triangleCount(); t++) area += mesh.area(t);
        return area;
    }

    @Test
    void refinedMeshIsValidAndHasTheSameSurface() throws IOException {
        TriangleMesh mesh = MeshValidator.validate(
                ObjReader.read(new StringReader(TestMeshes.cylinderObj()), "cylinder"));
        TriangleMesh refined = MeshRefiner.refine(mesh, 0.3);
        MeshValidator.validate(refined);
        assertEquals(area(mesh), area(refined), 1e-9);
        for (long key : refined.edges().keySet()) {
            assertTrue(refined.edgeLength(TriangleMesh.edgeStart(key), TriangleMesh.edgeEnd(key)) <= 0.3);
        }
        for (int v = 0; v < mesh.vertexCount(); v++) assertArrayEquals(mesh.position(v), refined.position(v));
        for (int t = 0; t < refined.triangleCount(); t++) {
            // Triangles still face outward: the cylinder's axis runs from (0,0,0) to (0,3,0).
            double[] p = refined.position(refined.triangle(t)[0]);
            assertTrue(Vec3.dot(refined.normal(t), Vec3.sub(p, new double[] {0, 1.5, 0})) > 0);
        }
    }

    @Test
    void stoppingEarlyIsReported() {
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        Logger log = Logger.getLogger(MeshRefiner.class.getName());
        log.addHandler(handler);
        try {
            MeshRefiner.refine(TestMeshes.icosphere(1), 0.001);
        } finally {
            log.removeHandler(handler);
        }
        assertEquals(1, records.size());
        assertEquals(Level.WARNING, records.get(0).getLevel());
    }

    @Test
    void fineMeshIsLeftAlone() {
        TriangleMesh mesh = TestMeshes.icosphere(2);
        assertSame(mesh, MeshRefiner.refine(mesh, 1));
    }
}
