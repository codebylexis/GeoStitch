package geostitch.mesh;

import geostitch.TestMeshes;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.*;

class MeshSimplifierTest {

    private static double area(TriangleMesh mesh) {
        double area = 0;
        for (int t = 0; t < mesh.triangleCount(); t++) area += mesh.area(t);
        return area;
    }

    @Test
    void simplifiedSphereIsValidAndStaysRound() {
        TriangleMesh mesh = MeshValidator.validate(TestMeshes.icosphere(5));
        MeshSimplifier.Result result = MeshSimplifier.simplify(mesh, 0.1, 77);
        MeshValidator.validate(result.mesh());
        assertTrue(result.mesh().vertexCount() < mesh.vertexCount() / 4);
        assertArrayEquals(mesh.position(77), result.mesh().position(result.kept()));
        assertEquals(area(mesh), area(result.mesh()), 0.01 * area(mesh));
        for (int t = 0; t < result.mesh().triangleCount(); t++) {
            int[] tri = result.mesh().triangle(t);
            assertTrue(Vec3.dot(result.mesh().normal(t), result.mesh().position(tri[0])) > 0);
        }
    }

    @Test
    void creasesAreKept() throws IOException {
        TriangleMesh cube = MeshValidator.validate(ObjReader.read(new StringReader(TestMeshes.cubeObj(false)), "cube"));
        TriangleMesh dense = MeshRefiner.refine(cube, 0.03);
        TriangleMesh simple = MeshSimplifier.simplify(dense, 0.15, 0).mesh();
        MeshValidator.validate(simple);
        assertTrue(simple.vertexCount() < dense.vertexCount() / 4);
        assertEquals(6, area(simple), 1e-6);
    }
}
