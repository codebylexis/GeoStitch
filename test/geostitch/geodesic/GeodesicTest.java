package geostitch.geodesic;

import geostitch.TestMeshes;
import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class GeodesicTest {

    @Test
    void octahedronDistancesMatchHandCalculation() {
        double[] f = GeodesicDistance.compute(TestMeshes.octahedron(), 0);
        // To the top, the shortest path crosses two faces along their heights: 2 * sqrt(3/2).
        // Along edges it would be 2 * sqrt(2).
        double side = Math.sqrt(2);
        assertArrayEquals(new double[] {0, side, side, side, side, Math.sqrt(6)}, f, 1e-12);
    }

    @Test
    void obtuseTrianglesOnAFlatPatchAreExact() {
        // A sheared grid: all triangles are strongly obtuse, but the patch is flat.
        int n = 9;
        double[][] positions = new double[n * n][];
        int[][] triangles = new int[2 * (n - 1) * (n - 1)][];
        int count = 0;
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                positions[i * n + j] = new double[] {j + 1.5 * i, i, 0};
                if (i + 1 < n && j + 1 < n) {
                    int v = i * n + j;
                    triangles[count++] = new int[] {v, v + 1, v + n + 1};
                    triangles[count++] = new int[] {v, v + n + 1, v + n};
                }
            }
        }
        TriangleMesh mesh = new TriangleMesh(positions, triangles);
        int center = 4 * n + 4;
        double[] f = GeodesicDistance.compute(mesh, center);
        for (int v = 0; v < f.length; v++) {
            double exact = Vec3.distance(positions[v], positions[center]);
            assertEquals(exact, f[v], 0.03 * exact + 1e-12);
        }
    }

    @Test
    void sphereDistancesAreWithinTwoPercent() {
        TriangleMesh mesh = TestMeshes.icosphere(3);
        int seed = SeedSelector.lowest(mesh);
        double[] f = GeodesicDistance.compute(mesh, seed);
        for (int v = 0; v < f.length; v++) {
            if (v == seed) continue;
            double exact = Math.acos(Math.max(-1, Math.min(1, Vec3.dot(mesh.position(v), mesh.position(seed)))));
            assertEquals(exact, f[v], 0.02 * exact);
        }
    }

    @Test
    void seamOnOctahedronRunsOverOneEquatorVertex() {
        TriangleMesh mesh = TestMeshes.octahedron();
        int[] path = Seam.trace(mesh, GeodesicDistance.compute(mesh, 0));
        assertEquals(3, path.length);
        assertEquals(0, path[0]);
        assertTrue(path[1] >= 1 && path[1] <= 4);
        assertEquals(5, path[2]);
    }

    @Test
    void cutSeparatesTheTwoSidesOfTheSeam() {
        TriangleMesh mesh = TestMeshes.octahedron();
        double[] f = GeodesicDistance.compute(mesh, 0);
        CutMesh cut = CutMesh.cut(mesh, new int[] {0, 1, 5}, f);

        assertArrayEquals(new int[] {0, 1, 5}, cut.startSide());
        assertArrayEquals(new int[] {0, 6, 5}, cut.endSide());
        assertArrayEquals(mesh.position(1), cut.mesh().position(6));
        assertEquals(f[1], cut.f()[6]);
        // Seen from outside with the seed at the bottom, vertex 4 is right of vertex 1.
        assertTrue(cut.mesh().adjacent(6, 4));
        assertFalse(cut.mesh().adjacent(6, 2));
        assertTrue(cut.mesh().adjacent(1, 2));
        assertFalse(cut.mesh().adjacent(1, 4));
        long boundaryEdges = cut.mesh().edges().values().stream().filter(t -> t.length == 1).count();
        assertEquals(4, boundaryEdges);
    }

    @Test
    void distanceStrictlyIncreasesAlongTheSeam() {
        TriangleMesh mesh = TestMeshes.blob();
        double[] f = GeodesicDistance.compute(mesh, SeedSelector.lowest(mesh));
        double[] along = Arrays.stream(Seam.trace(mesh, f)).mapToDouble(v -> f[v]).toArray();
        assertEquals(0, along[0]);
        for (int i = 1; i < along.length; i++) assertTrue(along[i] > along[i - 1]);
    }

    @Test
    void seedIsTheMiddleOfAFlatBase() {
        double[][] positions = {{5, 3, 5}, {4, 1, 4}, {6, 1, 4}, {5, 1, 7}, {5, 1, 5}};
        int[][] triangles = {{1, 2, 4}, {2, 3, 4}, {3, 1, 4}, {0, 2, 1}, {0, 3, 2}, {0, 1, 3}};
        assertEquals(4, SeedSelector.lowest(new TriangleMesh(positions, triangles)));
    }

    @Test
    void onlyTheSeedIsALocalMinimumOnAStretchedSphere() {
        TriangleMesh mesh = TestMeshes.ellipsoid(4, 1, 1);
        int seed = SeedSelector.lowest(mesh);
        double[] f = GeodesicDistance.compute(mesh, seed);
        for (int v = 0; v < f.length; v++) {
            double lowest = Double.MAX_VALUE;
            for (int t : mesh.trianglesAt(v)) for (int w : mesh.triangle(t)) if (w != v) lowest = Math.min(lowest, f[w]);
            assertEquals(v != seed, lowest < f[v], "vertex " + v);
        }
        assertEquals(0, Seam.trace(mesh, f)[0] - seed);
    }

    @Test
    void candidatesIncludeBothEndsOfALongShape() {
        TriangleMesh mesh = TestMeshes.ellipsoid(1, 1, 4);
        double[] ends = SeedSelector.candidates(mesh).stream().skip(1)
                .mapToDouble(v -> mesh.position(v)[2]).sorted().toArray();
        assertArrayEquals(new double[] {-4, 4}, ends, 0.1);
    }
}
