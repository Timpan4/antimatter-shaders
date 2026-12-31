package ee.vance.amshaders.compat;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import ee.vance.amshaders.Log;
import ee.vance.amshaders.Shaders;
import ee.vance.amshaders.render.DhTerrain;
import ee.vance.amshaders.render.Pipeline;
import ee.vance.amshaders.uniform.FrameState;
import ee.vance.antimatter.api.LandBridge;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL14C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;

/**
 * Antimatter's own distant land through shader packs. To a pack it looks as if Distant Horizons were there: the same programs
 * (dh_terrain, dh_water), the same values and textures, drawn before everything near. A pack without those programs gets
 * the land as a finished picture that is put behind its own. Render thread only.
 */
public final class OwnLand implements DistantHorizons.Link, LandBridge.Painter {
    /**
     * Where the depth of the far land begins for packs, in blocks. Most packs take dhNearPlane or dhProjectionInverse and are right with any number. Some read
     * the depth as if it were the game's (0.05) and call the result 1/256 of the distance (Sildur's), which is right for 0.05 * 256: with 1 all land seemed
     * thirteen times as far away as it is and lay in full fog.
     */
    private static final float NEAR = 12.8f;
    /** Land that a pack draws with its programs for near land may move `far` out as far as this. */
    private static final int JOINED = 4096;
    /** Corners of the largest piece. */
    private static final int MOST = 1 << 17;
    private int depth, depthWidth, depthHeight, corners;
    private long frames;

    static final class Mesh implements LandBridge.Mesh {
        private LandArena page;
        private int buffer, count;
        int first;

        @Override
        public void upload(ByteBuffer data, int count) {
            learn(data, count);
            close();
            this.count = count;
            page = LandArena.upload(this, data, count);
            if (page != null) {
                buffer = page.buffer;
                return;
            }
            buffer = GL15C.glGenBuffers();
            int old = GL11C.glGetInteger(GL15C.GL_ARRAY_BUFFER_BINDING);
            try {
                GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, buffer);
                GL15C.glBufferData(GL15C.GL_ARRAY_BUFFER, data, GL15C.GL_STATIC_DRAW);
            } finally {
                GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, old);
            }
        }

        @Override
        public void close() {
            if (page != null) page.free(first, count);
            else if (buffer != 0) GL15C.glDeleteBuffers(buffer);
            page = null;
            buffer = first = 0;
        }
    }

    @Override
    public void init() {
        LandBridge.painter(this);
    }

    // ---- what the land asks

    @Override
    public boolean meshes() {
        Pipeline p = Shaders.pipeline();
        return p != null && p.dh != null;
    }

    @Override
    public boolean joined() {
        Pipeline p = Shaders.pipeline();
        return p != null && p.dh != null && p.dh.joined;
    }

    /**
     * How far the view reaches when the land lies in the same depth as everything else: four times what a pack is told as {@code far}, as in the
     * game. Packs follow a mirrored ray a good part past {@code far}; with the sky's depth right there it would find the empty sky and turn black.
     */
    public static float farPlane(float game) {
        Pipeline p = Shaders.pipeline();
        return p != null && p.dh != null && p.dh.joined && LandBridge.here() && Shaders.enabled() ? Math.max(game, 4 * Math.min(4096, LandBridge.range())) : game;
    }

    /** The game's block for everything land is made of, learned from the first corners made of it. 0: not seen yet. */
    private static final int[] STATES = new int[16];
    private static final float[] BLOCKS = new float[16];
    private static ee.vance.amshaders.render.Ids blocksOf;

    private static void learn(ByteBuffer data, int count) {
        for (int at = data.position(), end = at + count / 4 * 64; at < end; at += 64) {
            int kind = data.get(at + 12) & 15;
            if (STATES[kind] == 0) {
                STATES[kind] = data.getShort(at + 14) & 0xFFFF;
                blocksOf = null;
            }
        }
    }

    /** The pack's numbers for them, by kind. */
    public static float[] blocks(ee.vance.amshaders.render.Ids ids) {
        if (blocksOf != ids) {
            blocksOf = ids;
            for (int i = 0; i < 16; i++) BLOCKS[i] = STATES[i] == 0 || ids == null ? -1 : ids.block(net.minecraft.world.level.block.Block.stateById(STATES[i]));
        }
        return BLOCKS;
    }

    @Override
    public boolean skyLow() {
        return false;
    }

    @Override
    public Mesh mesh() {
        return new Mesh();
    }

    // ---- what the add-on asks

    @Override
    public boolean active() {
        return LandBridge.here() || DistantHorizons.rehearsal && wished();
    }

    private static boolean wished() {
        try {
            return LandBridge.wished();
        } catch (LinkageError olderCore) {
            return false;
        }
    }

    @Override
    public void packFrame() {
    }

    @Override
    public boolean connectPrograms() {
        return true;
    }

    @Override
    public void frame(FrameState s, float partialTick, boolean packDraws) {
        if (joined()) {
            s.far = Math.max(s.far, Math.min(JOINED, LandBridge.range()));
            s.dhProjection.set(s.projection);
            s.dhNear = s.near;
            s.dhFar = s.far;
            s.dhRenderDistance = (int) s.far;
            s.dhFogLinked = false;
            return;
        }
        float near = packDraws ? NEAR : LandBridge.NEAR, far = LandBridge.far();
        s.dhRenderDistance = LandBridge.range();
        s.dhFogLinked = true; // the picture comes without fog
        s.dhNear = near;
        s.dhFar = far;
        s.dhProjection.set(s.projection);
        s.dhProjection.m22((far + near) / (near - far));
        s.dhProjection.m32(2f * far * near / (near - far));
    }

    @Override
    public void restore() {
    }

    /** As large as the pack's own pictures, with room for numbers a pack expects: 0 close by, 1 far away. */
    @Override
    public int depthTexture() {
        Pipeline p = Shaders.pipeline();
        if (p == null || p.dh == null) return 0;
        if (p.dh.joined) return p.worldDepth();
        int w = p.worldWidth(), h = p.worldHeight();
        if (depth != 0 && w == depthWidth && h == depthHeight) return depth;
        if (depth != 0) GlStateManager._deleteTexture(depth);
        depth = GlStateManager._genTexture();
        int before = GL11C.glGetInteger(GL11C.GL_TEXTURE_BINDING_2D);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, depth);
        GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL30C.GL_DEPTH_COMPONENT32F, w, h, 0, GL11C.GL_DEPTH_COMPONENT, GL11C.GL_FLOAT, (ByteBuffer) null);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_NEAREST);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL14C.GL_CLAMP_TO_EDGE);
        GL11C.glTexParameteri(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL14C.GL_CLAMP_TO_EDGE);
        GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, before);
        depthWidth = w;
        depthHeight = h;
        return depth;
    }

    @Override
    public void packSettings(boolean cloudsOff) {
    }

    @Override
    public String describe() {
        return "Antimatter's distant land" + (active() ? ", " + LandBridge.range() + " blocks" : ", off") + ", frames through the pack " + frames;
    }

    // ---- drawing, called by the pipeline

    /** Before the first near block. */
    @Override
    public void solid(Pipeline p) {
        if (p.dh == null) {
            int[] picture = active() ? LandBridge.picture() : null;
            if (picture != null && p.acceptDistantTerrain(picture[0], picture[1])) frames++;
            return;
        }
        if (p.dh.replayLand(depthTexture())) return;
        draw(p, false);
        frames++;
    }

    /** After the deferred passes, before near water. */
    @Override
    public void water(Pipeline p) {
        if (p.dh != null) draw(p, true);
    }

    private void draw(Pipeline p, boolean water) {
        DhTerrain dh = p.dh;
        FrameState s = p.state;
        int stage = s.renderStage;
        dh.format(LandArena.STRIDE);
        dh.bind(water, depthTexture(), s);
        GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, corners());
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        try {
            if (LandArena.active() && dh.sections()) {
                draws.clear();
                pieces(dh, s, water, true);
                dh.modelOffset(s, 0, 0, 0);
                if (draws.draw(dh)) return;
            }
            pieces(dh, s, water, false);
        } finally {
            dh.unbind();
            s.renderStage = stage;
            GlStateManager._disableBlend();
            GL15C.glBindBuffer(GL15C.GL_ARRAY_BUFFER, 0);
        }
    }

    private final LandDraws draws = new LandDraws();

    private void pieces(DhTerrain dh, FrameState s, boolean water, boolean batch) {
        LandBridge.draw(water, (mesh, x, y, z, first, count) -> {
            Mesh m = (Mesh) mesh;
            float dx = (float) (x - s.camX), dy = (float) (y - s.camY), dz = (float) (z - s.camZ);
            if (!batch) {
                dh.modelOffset(s, dx, dy, dz);
                dh.vertexBuffer(m.buffer);
            }
            for (int from = m.first + first, left = count; left > 0; from += MOST, left -= MOST) {
                int indices = Math.min(left, MOST) / 4 * 6;
                if (batch) draws.add(water || m.page == null, m.buffer, from, indices, dx, dy, dz);
                else GL32C.glDrawElementsBaseVertex(GL11C.GL_TRIANGLES, indices, GL11C.GL_UNSIGNED_INT, 0L, from);
            }
        });
    }

    /** Two triangles for every four corners. */
    private int corners() {
        if (corners != 0) return corners;
        int quads = MOST / 4;
        IntBuffer b = MemoryUtil.memAllocInt(quads * 6);
        try {
            for (int q = 0; q < quads; q++) {
                int c = q * 4;
                b.put(c).put(c + 1).put(c + 2).put(c + 2).put(c + 3).put(c);
            }
            corners = GL15C.glGenBuffers();
            GL15C.glBindBuffer(GL15C.GL_ELEMENT_ARRAY_BUFFER, corners);
            GL15C.glBufferData(GL15C.GL_ELEMENT_ARRAY_BUFFER, b.flip(), GL15C.GL_STATIC_DRAW);
        } finally {
            MemoryUtil.memFree(b);
        }
        Log.info("Distant land: the pack draws it with its own programs");
        return corners;
    }
}
