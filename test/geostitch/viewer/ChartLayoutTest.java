package geostitch.viewer;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChartLayoutTest {

    @Test
    void chartsFillLinesFromTheTop() {
        List<double[]> sizes = List.of(new double[] {10, 4}, new double[] {3, 2}, new double[] {5, 3});
        ChartLayout layout = ChartLayout.inLines(sizes, 10, 1);
        assertEquals(10, layout.width());
        assertEquals(8, layout.height());
        assertArrayEquals(new double[] {0, 4}, layout.corners().get(0));
        assertArrayEquals(new double[] {0, 0}, layout.corners().get(1));
        assertArrayEquals(new double[] {4, 0}, layout.corners().get(2));
    }

    @Test
    void aSingleChartSitsAtTheOrigin() {
        ChartLayout layout = ChartLayout.inLines(List.of(new double[] {7, 3}), 7, 1);
        assertArrayEquals(new double[] {0, 0}, layout.corners().get(0), 0);
        assertEquals(3, layout.height());
    }
}
