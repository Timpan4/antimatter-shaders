package ee.vance.amshaders.compat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The draws of one pass over the land in the order they were asked for. Those of one page and vertex size that follow each other become one call. */
final class LandDraws {
    /** One call. */
    static final class Run {
        int page, stride, first, count;
    }

    /** Numbers of a command of glMultiDrawElementsIndirect. */
    static final int COMMAND = 5;

    int size, runs;
    float[] offsets = new float[3 * 1024];
    int[] commands = new int[COMMAND * 1024];
    private float[] otherOffsets = new float[3 * 1024];
    private int[] otherCommands = new int[COMMAND * 1024];
    private final List<Run> pool = new ArrayList<>();

    void clear() {
        size = runs = 0;
    }

    Run run(int i) {
        return pool.get(i);
    }

    private Run open(int page, int stride, int first) {
        if (runs == pool.size()) pool.add(new Run());
        Run r = pool.get(runs++);
        r.page = page;
        r.stride = stride;
        r.first = first;
        r.count = 0;
        return r;
    }

    /** {@code offset}: of the first corner in the page, in bytes. The place is from the camera. */
    void add(int page, int offset, int stride, int indices, float x, float y, float z) {
        Run r = runs == 0 ? null : pool.get(runs - 1);
        if (r == null || r.page != page || r.stride != stride) r = open(page, stride, size);
        r.count++;
        if (offsets.length < 3 * (size + 1)) {
            offsets = Arrays.copyOf(offsets, offsets.length * 2);
            commands = Arrays.copyOf(commands, commands.length * 2);
        }
        int o = 3 * size, c = COMMAND * size;
        offsets[o] = x;
        offsets[o + 1] = y;
        offsets[o + 2] = z;
        commands[c] = indices;
        commands[c + 1] = 1;
        commands[c + 2] = 0;
        commands[c + 3] = offset / stride;
        commands[c + 4] = size; // which offset it reads
        size++;
    }

    /** One call for each page and vertex size, near to far within each. Not for water: what one sees through needs its order. */
    void group() {
        if (runs <= 1) return;
        if (otherOffsets.length < offsets.length) {
            otherOffsets = new float[offsets.length];
            otherCommands = new int[commands.length];
        }
        int to = 0, groups = 0;
        for (int i = 0; i < runs; i++) {
            Run lead = pool.get(i);
            if (lead.count == 0) continue; // already with an earlier one
            int page = lead.page, stride = lead.stride, first = to;
            for (int k = i; k < runs; k++) {
                Run r = pool.get(k);
                if (r.count == 0 || r.page != page || r.stride != stride) continue;
                System.arraycopy(offsets, 3 * r.first, otherOffsets, 3 * to, 3 * r.count);
                System.arraycopy(commands, COMMAND * r.first, otherCommands, COMMAND * to, COMMAND * r.count);
                for (int n = 0; n < r.count; n++, to++) otherCommands[COMMAND * to + 4] = to;
                r.count = 0;
            }
            Run g = pool.get(groups++); // at i or before it, all of them taken in by now
            g.page = page;
            g.stride = stride;
            g.first = first;
            g.count = to - first;
        }
        runs = groups;
        float[] o = offsets;
        offsets = otherOffsets;
        otherOffsets = o;
        int[] c = commands;
        commands = otherCommands;
        otherCommands = c;
    }
}
