package ee.vance.amshaders.compat;

import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL44C;
import org.lwjgl.opengl.GL45C;

/** Persistently mapped buffer split in three regions. A region is written again
 * only after the GPU has passed the fence placed when it was left. Commands
 * using a reservation must be issued before the next one is made. */
final class FencedRing {
    private static final int REGIONS = 3;
    private static final int MAP = GL45C.GL_MAP_WRITE_BIT | GL44C.GL_MAP_PERSISTENT_BIT | GL44C.GL_MAP_COHERENT_BIT;
    final int id;
    final long address;
    private final int regionBytes;
    private final long[] fences = new long[REGIONS];
    private int region, position;
    private boolean sealed;

    FencedRing(int regionBytes) {
        this.regionBytes = regionBytes;
        long total = (long) regionBytes * REGIONS;
        id = GL45C.glCreateBuffers();
        GL45C.glNamedBufferStorage(id, total, MAP);
        address = GL45C.nglMapNamedBufferRange(id, 0, total, MAP);
        if (address == 0) {
            GL45C.glDeleteBuffers(id);
            throw new IllegalStateException("persistent mapping failed");
        }
    }

    /** Byte offset in the buffer, or -1 when nothing is free. A wait is bounded. */
    int reserve(int bytes, int align, boolean wait) {
        if (bytes > regionBytes) return -1;
        int at = (position + align - 1) / align * align;
        if (sealed || at + (long) bytes > regionBytes) {
            if (!sealed) {
                fences[region] = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                // Later writes here would not be covered by this fence.
                sealed = true;
            }
            int next = (region + 1) % REGIONS;
            long fence = fences[next];
            if (fence != 0) {
                int state = GL32C.glClientWaitSync(fence, GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, wait ? 1_000_000_000L : 0L);
                if (state != GL32C.GL_ALREADY_SIGNALED && state != GL32C.GL_CONDITION_SATISFIED) return -1;
                GL32C.glDeleteSync(fence);
                fences[next] = 0;
            }
            region = next;
            sealed = false;
            at = 0;
        }
        position = at + bytes;
        return region * regionBytes + at;
    }
}
