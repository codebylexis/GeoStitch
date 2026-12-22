import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ParamsTest {

    @Test
    void update_storesEveryField() {
        Params p = new Params();
        p.update(12, 0.5, 0.25, 1e-4, 0.5);
        assertEquals(12, p.totalEpochs);
        assertEquals(0.5, p.sumOfErrors);
        assertEquals(0.25, p.meanOfErrors);
        assertEquals(1e-4, p.c);
        assertEquals(0.5, p.rho);
    }

    @Test
    void toString_reportsEpochsAndMeanError() {
        Params p = new Params();
        p.update(12, 0.5, 0.25, 1e-4, 0.5);
        String s = p.toString();
        assertTrue(s.contains("epochs: 12"));
        assertTrue(s.contains("mean error: 0.25"));
    }
}
