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

    FencedRing(int regionBytes) {
        this.regionBytes = regionBytes;
        long total = (long) regionBytes * REGIONS;
        int buffer = GL45C.glCreateBuffers();
        GL45C.glNamedBufferStorage(buffer, total, MAP);
        address = GL45C.nglMapNamedBufferRange(buffer, 0, total, MAP);
        if (address == 0) GL45C.glDeleteBuffers(buffer);
        id = address == 0 ? 0 : buffer;
    }

    /** Byte offset in the buffer, or -1 when nothing is free. */
    int reserve(int bytes) {
        if (address == 0 || bytes <= 0 || bytes > regionBytes) return -1;
        int at = position;
        if (at + bytes > regionBytes) {
            if (fences[region] == 0) {
                fences[region] = GL32C.glFenceSync(GL32C.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                if (fences[region] == 0) return -1;
                position = regionBytes; // no more writes behind this fence
            }
            int next = (region + 1) % REGIONS;
            long fence = fences[next];
            if (fence != 0) {
                int state = GL32C.glClientWaitSync(fence, GL32C.GL_SYNC_FLUSH_COMMANDS_BIT, 0L);
                if (state != GL32C.GL_ALREADY_SIGNALED && state != GL32C.GL_CONDITION_SATISFIED) return -1;
                GL32C.glDeleteSync(fence);
                fences[next] = 0;
            }
            region = next;
            at = 0;
        }
        position = at + bytes;
        return region * regionBytes + at;
    }

    void close() {
        for (long fence : fences) if (fence != 0) GL32C.glDeleteSync(fence);
        GL45C.glDeleteBuffers(id);
    }
}
