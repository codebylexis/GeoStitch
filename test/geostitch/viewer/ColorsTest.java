package geostitch.viewer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ColorsTest {

    @Test
    void channelsStayBetweenZeroAndOne() {
        for (float h = -7; h <= 7; h += 0.013f) {
            for (float s = 0; s <= 1; s += 0.25f) {
                for (float l = 0; l <= 1; l += 0.125f) {
                    for (float channel : Colors.hslToRgb(h, s, l)) {
                        assertTrue(channel >= 0 && channel <= 1, "h=" + h + " s=" + s + " l=" + l);
                    }
                }
            }
        }
    }

    @Test
    void knownColors() {
        assertArrayEquals(new float[] {1, 0, 0}, Colors.hslToRgb(0, 1, 0.5f), 1e-5f);
        assertArrayEquals(new float[] {0, 1, 0}, Colors.hslToRgb(1 / 3f, 1, 0.5f), 1e-5f);
        assertArrayEquals(new float[] {0, 0, 1}, Colors.hslToRgb(-1 / 3f, 1, 0.5f), 1e-5f);
    }
}
