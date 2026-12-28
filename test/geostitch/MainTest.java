package geostitch;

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
}
