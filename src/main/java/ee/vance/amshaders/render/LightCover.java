package ee.vance.amshaders.render;

import ee.vance.amshaders.uniform.FrameState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * Whether a whole layer of solid blocks stands between a caster and the light: it lies in their shadow then and throws none of its own. Only where
 * to look is kept from frame to frame. Every hit looks at all blocks in the caster's way again, so a hole or a turned light counts at once. The
 * search takes many frames; whatever is not found yet is drawn. Render thread.
 */
final class LightCover {
    /** The blocks around. */
    interface Cells {
        /** A full block no light goes through. False where nothing is loaded. */
        boolean opaque(int x, int y, int z);
    }

    private final Cells cells = this::opaque;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private ClientLevel level;
    private LevelChunk chunk;
    private int chunkX, chunkZ;

    private boolean opaque(int x, int y, int z) {
        if (level == null) return false;
        int cx = x >> 4, cz = z >> 4;
        if (chunk == null || chunkX != cx || chunkZ != cz) {
            chunk = level.getChunkSource().getChunk(cx, cz, false);
            if (chunk == null) return false;
            chunkX = cx;
            chunkZ = cz;
        }
        pos.set(x, y, z);
        BlockState s = chunk.getBlockState(pos);
        return s.canOcclude() && s.isSolidRender(level, pos) && s.getLightBlock(level, pos) >= 15
                && !s.hasBlockEntity() && s.isCollisionShapeFullBlock(level, pos);
    }

    /** Layers looked at along an axis, and how far the light's way to one may be. */
    private static final int LAYERS = 32, FAR = 48;
    /** Larger casters are not tested, nor those as near as this: their shadow is looked at closely. */
    private static final int LARGE = 6, NEAR = 10;

    private final Vector3f light = new Vector3f();
    private final byte[] hints = new byte[16384];
    private int frame, axis;
    private double eyeX, eyeY, eyeZ;
    private boolean active;

    void reset() {
        level = null;
        chunk = null;
        active = false;
    }

    void begin(ClientLevel level, FrameState s) {
        this.level = level;
        begin(s.shadowModelViewInv, s.camX, s.camY, s.camZ);
    }

    boolean blocked(AABB box, int key, double pad) {
        return blocked(cells, box, key, pad);
    }

    /** {@code fromLight}: from the light's space to the space around the camera, the light looks along -z. */
    void begin(Matrix4fc fromLight, double x, double y, double z) {
        frame++;
        fromLight.transformDirection(light.set(0, 0, 1)).normalize();
        axis = light.maxComponent();
        eyeX = x;
        eyeY = y;
        eyeZ = z;
        active = light.isFinite() && light.y > 0.02;
    }

    /** {@code key}: the same for the same caster in every frame. {@code pad}: how far it may stand out of its box. */
    boolean blocked(Cells cells, AABB b, int key, double pad) {
        if (!active || b.hasNaN() || b.getXsize() > LARGE || b.getYsize() > LARGE || b.getZsize() > LARGE) return false;
        if (b.minX < eyeX + NEAR && b.maxX > eyeX - NEAR && b.minY < eyeY + NEAR && b.maxY > eyeY - NEAR
                && b.minZ < eyeZ + NEAR && b.maxZ > eyeZ - NEAR) return false;
        int at = (key * 0x9e3779b9) >>> 18;
        int layer = hints[at] != 0 ? hints[at] : ((frame + at) & (2 * LAYERS - 1)) + 1;
        // the first half along the light's main axis, the second straight up
        boolean up = layer > LAYERS;
        if (up && (axis == 1 || light.y < 0.24)) {
            hints[at] = 0;
            return false;
        }
        double x0 = b.minX - pad, y0 = b.minY - pad, z0 = b.minZ - pad;
        double x1 = b.maxX + pad, y1 = b.maxY + pad, z1 = b.maxZ + pad;
        // Leave room for the projected layer and the inclusive block loops.
        int limit = Integer.MAX_VALUE - FAR;
        if (x0 <= -limit || y0 <= -limit || z0 <= -limit || x1 >= limit || y1 >= limit || z1 >= limit) return false;
        int offset = (layer - 1) & (LAYERS - 1);
        boolean hit = switch (up ? 1 : axis) {
            case 0 -> covered(cells, 0, offset, x0, x1, y0, y1, z0, z1, light.x, light.y, light.z);
            case 1 -> covered(cells, 1, offset, y0, y1, z0, z1, x0, x1, light.y, light.z, light.x);
            default -> covered(cells, 2, offset, z0, z1, x0, x1, y0, y1, light.z, light.x, light.y);
        };
        hints[at] = (byte) (hit ? layer : 0);
        return hit;
    }

    /** w is the axis the layer stands across, u and v the two after it. */
    private static boolean covered(Cells cells, int axis, int offset, double w0, double w1, double u0, double u1,
                                   double v0, double v1, double dw, double du, double dv) {
        int layer = dw > 0 ? (int) Math.ceil(w1) + offset : (int) Math.floor(w0) - 1 - offset;
        double t0 = (layer + 0.5 - w0) / dw, t1 = (layer + 0.5 - w1) / dw;
        if (Math.max(t0, t1) > FAR) return false;
        int uMin = (int) Math.floor(u0 + Math.min(t0 * du, t1 * du)), uMax = (int) Math.floor(u1 + Math.max(t0 * du, t1 * du));
        int vMin = (int) Math.floor(v0 + Math.min(t0 * dv, t1 * dv)), vMax = (int) Math.floor(v1 + Math.max(t0 * dv, t1 * dv));
        if (uMax - uMin > 8 || vMax - vMin > 8) return false;
        for (int u = uMin; u <= uMax; u++) for (int v = vMin; v <= vMax; v++) {
            boolean opaque = switch (axis) {
                case 0 -> cells.opaque(layer, u, v);
                case 1 -> cells.opaque(v, layer, u);
                default -> cells.opaque(u, v, layer);
            };
            if (!opaque) return false;
        }
        return true;
    }
}
