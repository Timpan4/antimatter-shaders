package ee.vance.amshaders.compat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LandDrawsTest {
    @Test void onlySolidsCanChangeOrder() {
        LandDraws d = new LandDraws();
        for (boolean water : new boolean[]{true, false}) {
            d.clear();
            d.add(water, 7, 0, 6, 0, 0, 0);
            d.add(water, 9, 4, 6, 0, 0, 0);
            d.add(water, 7, 8, 12, 3, 0, 0);
            assertEquals(water ? 3 : 2, d.runs);
            assertEquals(9, d.pool.get(1).buffer);
            var run = d.pool.get(water ? 2 : 0);
            assertEquals(7, run.buffer);
            int at = water ? 0 : 8;
            assertEquals(12, run.data[at]);
            assertEquals(8, run.data[at + 3]);
            assertEquals(water ? 0 : 1, run.data[at + 4]);
            assertEquals(3f, Float.intBitsToFloat(run.data[at + 5]));
        }
    }
}
