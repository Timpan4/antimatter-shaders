package ee.vance.amshaders.render;

import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LightCoverTest {
    private static final AABB BOX = new AABB(-19, 71, 35, -18, 72, 36);
    private final LightCover cover = new LightCover();

    private boolean once(LightCover.Cells cells, Matrix4f light) {
        cover.begin(light, 0, 72, 0);
        return cover.blocked(cells, BOX, 1234, 0.25);
    }

    /** The search looks at one layer in a frame. */
    private boolean found(LightCover.Cells cells, Matrix4f light) {
        for (int i = 0; i < 70; i++) if (once(cells, light)) return true;
        return false;
    }

    @Test void outOfRangeBoxesSkipTheBlockScan() {
        cover.begin(new Matrix4f().rotateX((float) -Math.PI / 2), 0, 72, 0);
        AABB box = BOX.move(0, 0, Integer.MAX_VALUE);
        assertFalse(cover.blocked((x, y, z) -> fail("wrapped block coordinate"), box, 0, 0.25));
    }

    @Test
    void aRoofCoversUntilItHasAHole() {
        Matrix4f noon = new Matrix4f().rotateX((float) -Math.PI / 2);
        assertFalse(found((x, y, z) -> false, noon), "open sky, or nothing loaded");
        LightCover.Cells roof = (x, y, z) -> y == 80;
        assertTrue(found(roof, noon));
        assertTrue(once(roof, noon), "found again at once");
        assertFalse(found((x, y, z) -> y == 80 && x != -19, noon), "a hole counts at once");
    }

    @Test
    void wallsInLowLight() {
        for (int side : new int[]{-1, 1}) {
            Matrix4f low = new Matrix4f().rotateY(side * (float) Math.PI / 2).rotateX(-0.2f);
            assertTrue(found((x, y, z) -> x == -19 + side * 6, low));
            assertFalse(found((x, y, z) -> x == -19 + side * 6 && z != 35, low));
        }
    }

    @Test
    void nearLargeAndKeptMapsAreNotTested() {
        LightCover.Cells rock = (x, y, z) -> true;
        Matrix4f noon = new Matrix4f().rotateX((float) -Math.PI / 2);
        assertTrue(found(rock, noon));
        cover.begin(noon, -18, 72, 36);
        assertFalse(cover.blocked(rock, BOX, 1234, 0.25), "near the eye");
        cover.begin(noon, 0, 72, 0);
        assertFalse(cover.blocked(rock, BOX.inflate(3), 1234, 0.25), "large");
        cover.reset();
        assertFalse(cover.blocked(rock, BOX, 1234, 0.25), "a map that is kept");
    }
}
