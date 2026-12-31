package ee.vance.amshaders.compat;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** One page of distant land. All ranges count corners, including the free ones. */
final class LandArena {
    static final int STRIDE = 16;
    static final int SIZE = (256 << 20) / STRIDE;
    private static final List<LandArena> pages = new ArrayList<>();
    private static FencedRing staging;
    private static boolean full;

    final int buffer;
    private final TreeMap<Integer, Integer> free = new TreeMap<>();
    private int largest = SIZE;

    LandArena(int buffer) {
        this.buffer = buffer;
        free.put(0, SIZE);
    }

    int take(int count) {
        if (count > largest) return -1;
        int seen = 0;
        for (var range : free.entrySet()) {
            int length = range.getValue();
            if (length >= count) {
                int first = range.getKey();
                free.remove(first);
                if (length > count) free.put(first + count, length - count);
                return first;
            }
            seen = Math.max(seen, length);
        }
        largest = seen;
        return -1;
    }

    boolean release(int first, int count) {
        Integer after = free.remove(first + count);
        if (after != null) count += after;
        var before = free.lowerEntry(first);
        if (before != null && before.getKey() + before.getValue() == first) {
            first = before.getKey();
            count += free.remove(first);
        }
        free.put(first, count);
        largest = Math.max(largest, count);
        return count == SIZE;
    }

    static boolean active() {
        return !pages.isEmpty();
    }

    static LandArena upload(OwnLand.Mesh mesh, ByteBuffer data, int count) {
        if (count <= 0 || count > SIZE || data.remaining() != count * STRIDE || !GL.getCapabilities().OpenGL45) return null;
        for (LandArena page : pages) {
            mesh.first = page.take(count);
            if (mesh.first >= 0) return page.copy(data, mesh.first);
        }
        mesh.first = 0;
        if (full || pages.size() == 16) return null;
        int id = GL45C.glCreateBuffers();
        GL45C.glNamedBufferStorage(id, SIZE * STRIDE, GL45C.GL_DYNAMIC_STORAGE_BIT);
        if (GL45C.glGetNamedBufferParameteri(id, GL15C.GL_BUFFER_SIZE) != SIZE * STRIDE) {
            GL15C.glDeleteBuffers(id);
            full = true;
            return null;
        }
        LandArena page = new LandArena(id);
        pages.add(page);
        page.take(count);
        return page.copy(data, 0);
    }

    private LandArena copy(ByteBuffer data, int first) {
        if (staging == null) staging = new FencedRing(16 << 20);
        int bytes = data.remaining(), at = staging.reserve(bytes);
        if (at < 0) GL45C.glNamedBufferSubData(buffer, first * STRIDE, data);
        else {
            MemoryUtil.memCopy(MemoryUtil.memAddress(data), staging.address + at, bytes);
            GL45C.glCopyNamedBufferSubData(staging.id, buffer, at, first * STRIDE, bytes);
        }
        return this;
    }

    void free(int first, int count) {
        full = false;
        if (!release(first, count)) return;
        pages.remove(this);
        GL15C.glDeleteBuffers(buffer);
        if (pages.isEmpty()) {
            staging.close();
            staging = null;
            LandDraws.close();
        }
    }
}
