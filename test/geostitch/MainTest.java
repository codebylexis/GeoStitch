package geostitch;

import geostitch.mesh.TriangleMesh;
import geostitch.mesh.Vec3;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class MainTest {

    @Test
    void exportsAPatternWithoutOpeningAWindow(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("pattern.txt");
        assertEquals(0, Main.run("--no-view", "--export", file.toString()));
        assertTrue(Files.readString(file).contains("Row 3: (sc, inc) × 6 [18]"));
    }

    @Test
    void exitStatusReportsFailures(@TempDir Path folder) {
        assertEquals(2, Main.run("--stitch-width", "wide"));
        assertEquals(2, Main.run("--unknown"));
        assertEquals(1, Main.run(folder.resolve("missing.obj").toString(), "--no-view"));
        assertEquals(1, Main.run("--no-view", "--stitch-height", "100"));
        assertEquals(1, Main.run("--no-view", "--export", folder.resolve("no/such/folder.txt").toString()));
    }

    @Test
    void optionsAreParsed() {
        Options options = Options.parse("a.obj", "--stitch-width", "0.5", "--seed", "1,-2,3e1", "--no-view");
        assertEquals(Path.of("a.obj"), options.mesh());
        assertEquals(0.5, options.stitchWidth());
        assertNull(options.stitchHeight());
        assertArrayEquals(new double[] {1, -2, 30}, options.seed());
        assertFalse(options.view());
        assertThrows(IllegalArgumentException.class, () -> Options.parse("--stitch-width", "-1"));
        assertThrows(IllegalArgumentException.class, () -> Options.parse("--seed", "1,2"));
        assertThrows(IllegalArgumentException.class, () -> Options.parse("--solver"));
    }

    @Test
    void exportNeverReplacesTheMesh(@TempDir Path folder) throws IOException {
        Path mesh = Files.writeString(folder.resolve("m.obj"), TestMeshes.cubeObj(false));
        String detour = folder.resolve("x").resolve("..").resolve("m.obj").toString();
        assertEquals(2, Main.run(mesh.toString(), "--no-view", "--export", mesh.toString()));
        assertEquals(2, Main.run(mesh.toString(), "--no-view", "--force", "--export", mesh.toString()));
        assertThrows(IllegalArgumentException.class,
                () -> Options.parse(mesh.toString(), "--force", "--export", detour));
        assertEquals(TestMeshes.cubeObj(false), Files.readString(mesh));
    }

    @Test
    void existingFilesAreOnlyReplacedWithForce(@TempDir Path folder) throws IOException {
        Path file = Files.writeString(folder.resolve("notes.txt"), "keep me");
        assertEquals(2, Main.run("--no-view", "--export", file.toString()));
        assertEquals("keep me", Files.readString(file));
        assertEquals(0, Main.run("--no-view", "--export", file.toString(), "--force"));
        assertTrue(Files.readString(file).startsWith("Crochet pattern"));
    }

    @Test
    void anOptionIsNotTakenAsAValue() {
        for (String option : new String[] {"--export", "--seed", "--solver", "--stitch-width", "--stitch-height"}) {
            String message = assertThrows(IllegalArgumentException.class,
                    () -> Options.parse(option, "--no-view")).getMessage();
            assertEquals(option + " needs a value", message);
            assertThrows(IllegalArgumentException.class, () -> Options.parse(option));
        }
        assertArrayEquals(new double[] {-1, 0, 0}, Options.parse("--seed", "-1,0,0").seed());
    }

    @Test
    void gaugeAndHeightGiveRealSizes(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("pattern.txt");
        assertEquals(0, Main.run("--no-view", "--gauge", "20 sc x 22 rows = 10cm", "--height", "15cm",
                "--export", file.toString()));
        String text = Files.readString(file);
        assertTrue(text.contains("Gauge: 20 sc x 22 rows = 10cm\nFinished size: about 15.0 cm high, 15.0 cm wide"), text);
        // Half the circumference of the sphere is 23.6 cm, or 51.8 rows; the last one or two are gathered.
        assertTrue(text.contains("Total: 50 rows"), text);
        // 707 square centimeters at 4.4 stitches each, 3.75 cm of yarn per stitch.
        assertTrue(text.contains("Yarn: roughly 11"), text);
        assertEquals(2, Main.run("--gauge", "20 sc x 22 rows = 10cm"));
        assertEquals(2, Main.run("--height", "15cm"));
        assertEquals(2, Main.run("--gauge", "20x22=10cm", "--height", "15cm", "--stitch-width", "1"));
    }

    @Test
    void insideOutMeshReachesTheViewerFacingOutward(@TempDir Path folder) throws IOException {
        Path file = Files.writeString(folder.resolve("m.obj"), TestMeshes.cubeObj(true));
        TriangleMesh mesh = Main.load(Options.parse(file.toString()));
        for (int t = 0; t < mesh.triangleCount(); t++) {
            double[] fromCenter = Vec3.sub(mesh.position(mesh.triangle(t)[0]), new double[] {0.5, 0.5, 0.5});
            assertTrue(Vec3.dot(mesh.normal(t), fromCenter) > 0);
        }
    }
}
