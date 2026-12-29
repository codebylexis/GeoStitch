package geostitch.pattern;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GaugeTest {

    @Test
    void commonWaysToWriteAGaugeAreUnderstood() {
        for (String text : new String[] {"20 sc x 22 rows = 10cm", "20 sts × 22 rows = 100 mm", "20x22=10cm",
            "20 SC, 22 Rows = 10 CM"}) {
            Gauge gauge = Gauge.parse(text);
            assertEquals(0.5, gauge.stitchWidth(), 1e-12, text);
            assertEquals(10 / 22.0, gauge.rowHeight(), 1e-12, text);
        }
        assertEquals(10.16 / 16, Gauge.parse("16 sc x 18 rows = 4in").stitchWidth(), 1e-12);
    }

    @Test
    void lengthsNeedAUnit() {
        assertEquals(15, Gauge.parseLength("15cm").centimeters(), 1e-12);
        assertEquals(15.24, Gauge.parseLength("6 inches").centimeters(), 1e-12);
        assertTrue(Gauge.parseLength("6\"").inches());
        for (String text : new String[] {"15", "0cm", "-3cm", "cm", "15 apples"}) {
            assertThrows(IllegalArgumentException.class, () -> Gauge.parseLength(text), text);
        }
        for (String text : new String[] {"", "20 sc", "20 sc x 22 rows", "0 sc x 22 rows = 10cm", "20 sc x 22 rows = 10"}) {
            assertThrows(IllegalArgumentException.class, () -> Gauge.parse(text), text);
        }
    }
}
