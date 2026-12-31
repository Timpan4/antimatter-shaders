package ee.vance.amshaders.compat;

import ee.vance.amshaders.glsl.Translator;
import ee.vance.amshaders.render.DhTerrain;
import org.lwjgl.opengl.GL43C;
import org.lwjgl.system.MemoryUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** One indirect command followed by the place of its piece, read as an instanced attribute. */
final class LandDraws {
    private static final int WORDS = 8, BYTES = WORDS * 4;
    private static final int REGION_BYTES = 2 << 20;
    private static FencedRing ring;

    static final class Run {
        int buffer, count;
        int[] data = new int[WORDS * 4];
    }

    final List<Run> pool = new ArrayList<>();
    int runs;
    private int size;
    private boolean overflow;

    void clear() {
        runs = size = 0;
        overflow = false;
    }

    /** Gather solid pieces by page. Only neighbours can go together on water. */
    void add(boolean ordered, int buffer, int first, int indices, float x, float y, float z) {
        if (size == REGION_BYTES / BYTES) {
            overflow = true;
            return;
        }
        int i = ordered && runs > 0 ? runs - 1 : 0;
        while (i < runs && pool.get(i).buffer != buffer) i++;
        if (i == pool.size()) pool.add(new Run());
        Run r = pool.get(i);
        if (i == runs) {
            runs++;
            r.buffer = buffer;
            r.count = 0;
        }
        int at = WORDS * r.count;
        if (at == r.data.length) r.data = Arrays.copyOf(r.data, at * 2);
        r.data[at] = indices;
        r.data[at + 1] = 1;
        r.data[at + 2] = 0;
        r.data[at + 3] = first;
        r.data[at + 4] = r.count++;
        r.data[at + 5] = Float.floatToRawIntBits(x);
        r.data[at + 6] = Float.floatToRawIntBits(y);
        r.data[at + 7] = Float.floatToRawIntBits(z);
        size++;
    }

    boolean draw(DhTerrain dh) {
        if (overflow) return false;
        if (size == 0) return true;
        if (ring == null) ring = new FencedRing(REGION_BYTES);
        int at = ring.reserve(size * BYTES);
        if (at < 0) return false;
        int old = GL43C.glGetInteger(GL43C.GL_DRAW_INDIRECT_BUFFER_BINDING);
        int section = Translator.DH_SECTION;
        try {
            GL43C.glBindBuffer(GL43C.GL_DRAW_INDIRECT_BUFFER, ring.id);
            GL43C.glVertexAttribFormat(section, 3, GL43C.GL_FLOAT, false, 20);
            GL43C.glVertexAttribBinding(section, 1);
            GL43C.glVertexBindingDivisor(1, 1);
            GL43C.glEnableVertexAttribArray(section);
            for (int i = 0; i < runs; i++) {
                Run r = pool.get(i);
                MemoryUtil.memIntBuffer(ring.address + at, r.count * WORDS).put(r.data, 0, r.count * WORDS);
                dh.vertexBuffer(r.buffer);
                GL43C.glBindVertexBuffer(1, ring.id, at, BYTES);
                GL43C.glMultiDrawElementsIndirect(GL43C.GL_TRIANGLES, GL43C.GL_UNSIGNED_INT, (long) at, r.count, BYTES);
                at += r.count * BYTES;
            }
        } finally {
            GL43C.glDisableVertexAttribArray(section);
            GL43C.glVertexBindingDivisor(1, 0);
            GL43C.glBindVertexBuffer(1, 0, 0, BYTES);
            GL43C.glBindBuffer(GL43C.GL_DRAW_INDIRECT_BUFFER, old);
            DhTerrain.zeroSection();
        }
        return true;
    }

    static void close() {
        if (ring != null) ring.close();
        ring = null;
    }
}
