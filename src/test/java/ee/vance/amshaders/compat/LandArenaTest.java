package ee.vance.amshaders.compat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LandArenaTest {
    @Test void piecesFitExactlyAndHolesJoinOnBothSides() {
        LandArena page = new LandArena(1);
        assertEquals(0, page.take(4));
        assertEquals(4, page.take(8));
        assertEquals(12, page.take(4));
        assertEquals(16, page.take(LandArena.SIZE - 16));
        assertEquals(-1, page.take(4));
        assertFalse(page.release(0, 4));
        assertFalse(page.release(12, 4));
        assertEquals(-1, page.take(8));
        assertFalse(page.release(4, 8));
        assertEquals(0, page.take(16));
        assertFalse(page.release(16, LandArena.SIZE - 16));
        assertTrue(page.release(0, 16));
        assertEquals(0, page.take(LandArena.SIZE));
    }
}
