package geostitch.mesh;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ObjReaderTest {
    private static final String CUBE_VERTICES = """
            v 0 0 0
            v 1 0 0
            v 1 1 0
            v 0 1 0
            v 0 0 1
            v 1 0 1
            v 1 1 1
            v 0 1 1
            """;

    private static TriangleMesh read(String text) throws IOException {
        return ObjReader.read(new StringReader(text), "test.obj");
    }

    @Test
    void bundledSphereIsValid() {
        TriangleMesh mesh = MeshValidator.validate(ObjReader.readResource("sphere.obj"));
        assertEquals(482, mesh.vertexCount());
        assertEquals(960, mesh.triangleCount());
    }

    @Test
    void groupsAndMaterialsAreMergedIntoOneClosedMesh() throws IOException {
        TriangleMesh mesh = read(CUBE_VERTICES + """
                g first
                usemtl red
                f 1 4 3 2
                f 5/1 6/2 7/3 8/4
                usemtl blue
                f 1//1 2//1 6//1 5//1
                o second
                f -7 -6 -2 -3
                f 3/1/1 4/2/1 8/3/1 7/4/1
                f 4 1 5 8
                """);
        assertEquals(12, MeshValidator.validate(mesh).triangleCount());
    }

    @Test
    void verticesAtTheSamePositionAreWelded() throws IOException {
        TriangleMesh mesh = read("""
                v 0 0 0
                v 1 0 0
                v 0 1 0
                v -0.0 0 -0.0
                v 1.00000000001 0 0
                v 0 0 1
                f 1 2 3
                f 4 6 5
                """);
        assertEquals(4, mesh.vertexCount());
        assertEquals(2, mesh.trianglesOnEdge(mesh.triangle(0)[0], mesh.triangle(0)[1]).length);
    }

    @Test
    void largeConcavePolygonKeepsItsArea() throws IOException {
        // An L shape with six corners: fan triangulation from most corners would overlap.
        TriangleMesh mesh = read("""
                v 2 1 0
                v 1 1 0
                v 1 2 0
                v 0 2 0
                v 0 0 0
                v 2 0 0
                f 1 2 3 4 5 6
                """);
        assertEquals(4, mesh.triangleCount());
        double area = 0;
        for (int t = 0; t < 4; t++) {
            area += mesh.area(t);
            assertEquals(1, mesh.normal(t)[2], 1e-12);
        }
        assertEquals(3, area, 1e-12);
    }

    @Test
    void errorsNameTheProblemAndTheLine() {
        assertMessage("line 2: not a valid number", "v 0 0 0\nv 1 x 0\n");
        assertMessage("line 2: face refers to vertex 9", "v 0 0 0\nf 1 1 9\n");
        assertMessage("no faces", "hello\n");
        assertTrue(assertThrows(MeshException.class, () -> ObjReader.read(Path.of("missing.obj")))
                .getMessage().contains("not found: missing.obj"));
    }

    private static void assertMessage(String expected, String text) {
        String message = assertThrows(MeshException.class, () -> read(text)).getMessage();
        assertTrue(message.contains(expected), message);
    }
}
