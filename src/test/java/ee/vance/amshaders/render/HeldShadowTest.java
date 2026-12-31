package ee.vance.amshaders.render;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HeldShadowTest {
    private static final long MS = 1_000_000;
    private static final Matrix4f P = new Matrix4f().perspective(1.2f, 1.7f, 0.05f, 512);
    private final HeldShadow held = new HeldShadow();

    private boolean covers(long ms, int limit, double x, double yaw) {
        return held.covers(ms * MS, limit, x, 64, 100, P, view(yaw));
    }

    private static Matrix4f view(double yaw) {
        return new Matrix4f().rotateY((float) Math.toRadians(yaw));
    }

    @Test
    void forAWhileNearByAndInView() {
        assertFalse(covers(0, 50, 100, 0), "nothing drawn yet");
        held.remember(1000 * MS, 100, 64, 100, P, view(0));
        assertTrue(covers(1049, 50, 100, 0));
        assertTrue(covers(1049, 50, 100, 6), "turned a little");
        assertFalse(covers(1049, 50, 100, 40), "turned away");
        assertFalse(covers(1050, 50, 100, 0), "too old");
        assertTrue(covers(1050, 100, 100, 0), "longer in a frame with a tick");
        assertFalse(covers(1000, 0, 100, 0), "switched off");
        assertFalse(covers(999, 50, 100, 0));
        assertTrue(covers(1010, 50, 100.9, 0));
        assertFalse(covers(1010, 50, 101, 0), "a block away");
        assertFalse(covers(1010, 50, Double.NaN, 0));
        held.forget();
        assertFalse(covers(1010, 50, 100, 0));
    }
}
