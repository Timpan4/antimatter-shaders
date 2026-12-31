package ee.vance.amshaders.compat;

import ee.vance.amshaders.Log;
import ee.vance.amshaders.glsl.Translator;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.opengl.GL44C;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/**
 * The land's corners in a few large buffers of the graphics card, and the calls that draw many pieces from them at once. Needs OpenGL 4.5. It
 * names its buffers directly, so only {@link #draw} changes what is bound. Render thread only.
 */
final class LandGpu {
    /** Off: every piece has a buffer and a draw of its own, as before. */
    private static final boolean ON = Boolean.parseBoolean(System.getProperty("antimatter_shaders.landBatch", "true"));
    private static final int PAGE_BYTES = 256 << 20;
    private static final int MAX_PAGES = Math.max(1, Integer.getInteger("antimatter_shaders.landArenaPages", 16));
    private static final int STAGING_REGION = 16 << 20;
    private static final int DRAW_REGION = 2 << 20;
    private static final int OFFSET_BYTES = 12, COMMAND_BYTES = 4 * LandDraws.COMMAND;

    static final LandArena ARENA = new LandArena(new LandArena.Storage() {
        @Override
        public int create(int bytes) {
            int id = GL45C.glCreateBuffers();
            GL45C.glNamedBufferStorage(id, bytes, GL44C.GL_DYNAMIC_STORAGE_BIT);
            if (GL45C.glGetNamedBufferParameteri(id, GL15C.GL_BUFFER_SIZE) == bytes) return id;
            Log.warn("Distant land: no memory for another " + (bytes >> 20) + " MiB, the rest gets buffers of its own");
            GL15C.glDeleteBuffers(id);
            return 0;
        }

        @Override
        public void destroy(int id) {
            GL15C.glDeleteBuffers(id);
        }
    }, PAGE_BYTES, MAX_PAGES);

    private static boolean checked, supported, failed;
    private static FencedRing staging, draws;
    /** Vertex arrays for corners of 16 and 24 bytes. */
    private static int array16, array24;

    private LandGpu() {
    }

    static boolean available() {
        if (!checked) {
            checked = true;
            supported = ON && GL.getCapabilities().OpenGL45;
            if (ON && !supported) Log.info("Distant land: drawn piece by piece, drawing it at once needs OpenGL 4.5");
        }
        return supported && !failed;
    }

    /** What lies in the arena already is drawn from there piece by piece. */
    static void fail(String where, Throwable why) {
        if (!failed) Log.error("Distant land: drawn piece by piece after a failure in " + where, why);
        failed = true;
    }

    /** Null when there is no room. Draws from a range that is used again are done first: the card keeps the order. */
    static LandArena.Block upload(ByteBuffer data) {
        int bytes = data.remaining();
        LandArena.Block b = ARENA.alloc(bytes);
        if (b == null) return null;
        try {
            if (staging == null) staging = new FencedRing(STAGING_REGION);
            int at = staging.reserve(bytes, 16, false);
            if (at >= 0) {
                MemoryUtil.memCopy(MemoryUtil.memAddress(data), staging.address + at, bytes);
                GL45C.glCopyNamedBufferSubData(staging.id, b.page.id, at, b.offset, bytes);
            } else {
                GL45C.glNamedBufferSubData(b.page.id, b.offset, data);
            }
            return b;
        } catch (Throwable t) {
            ARENA.free(b);
            throw t;
        }
    }

    /** Copies a buffer into the arena. Null when there is no room. */
    static LandArena.Block adopt(int buffer, int bytes) {
        LandArena.Block b = ARENA.alloc(bytes);
        if (b != null) GL45C.glCopyNamedBufferSubData(buffer, b.page.id, 0, b.offset, bytes);
        return b;
    }

    /** The layout of {@link ee.vance.amshaders.render.DhTerrain#vertexBuffer}, and the place of each piece. */
    private static int array(int stride) {
        boolean offset = stride >= 24;
        int a = offset ? array24 : array16;
        if (a != 0) return a;
        a = GL45C.glCreateVertexArrays();
        GL45C.glVertexArrayAttribIFormat(a, Translator.DH_POS, 4, GL11C.GL_UNSIGNED_SHORT, 0);
        GL45C.glVertexArrayAttribFormat(a, Translator.DH_COLOR, 4, GL11C.GL_UNSIGNED_BYTE, true, 8);
        GL45C.glVertexArrayAttribIFormat(a, Translator.DH_DATA, 4, GL11C.GL_UNSIGNED_BYTE, 12);
        if (offset) GL45C.glVertexArrayAttribIFormat(a, Translator.DH_OFFSET, 4, GL11C.GL_UNSIGNED_BYTE, 16);
        for (int i = Translator.DH_POS; i <= (offset ? Translator.DH_OFFSET : Translator.DH_DATA); i++) {
            GL45C.glVertexArrayAttribBinding(a, i, 0);
            GL45C.glEnableVertexArrayAttrib(a, i);
        }
        GL45C.glVertexArrayAttribFormat(a, Translator.DH_SECTION, 3, GL11C.GL_FLOAT, false, 0);
        GL45C.glVertexArrayAttribBinding(a, Translator.DH_SECTION, 1);
        GL45C.glVertexArrayBindingDivisor(a, 1, 1);
        GL45C.glEnableVertexArrayAttrib(a, Translator.DH_SECTION);
        if (offset) array24 = a;
        else array16 = a;
        return a;
    }

    /** Sends places and commands. Where they are in the ring, or -1 while the card still reads all of it. */
    static int send(LandDraws list) {
        if (draws == null) draws = new FencedRing(DRAW_REGION);
        int n = list.size, at = draws.reserve(n * (OFFSET_BYTES + COMMAND_BYTES), 16, true);
        if (at < 0) return -1;
        MemoryUtil.memFloatBuffer(draws.address + at, 3 * n).put(0, list.offsets, 0, 3 * n);
        MemoryUtil.memIntBuffer(draws.address + at + (long) OFFSET_BYTES * n, LandDraws.COMMAND * n).put(0, list.commands, 0, LandDraws.COMMAND * n);
        return at;
    }

    /** Leaves its own vertex array and command buffer bound. */
    static void draw(LandDraws list, LandDraws.Run run, int at, int indexBuffer) {
        int a = array(run.stride);
        GL45C.glVertexArrayVertexBuffer(a, 0, run.page, 0, run.stride);
        GL45C.glVertexArrayVertexBuffer(a, 1, draws.id, at, OFFSET_BYTES);
        GL45C.glVertexArrayElementBuffer(a, indexBuffer);
        GL45C.glBindVertexArray(a);
        GL15C.glBindBuffer(GL43C.GL_DRAW_INDIRECT_BUFFER, draws.id);
        GL43C.glMultiDrawElementsIndirect(GL11C.GL_TRIANGLES, GL11C.GL_UNSIGNED_INT,
                at + (long) OFFSET_BYTES * list.size + (long) COMMAND_BYTES * run.first, run.count, 0);
    }
}
