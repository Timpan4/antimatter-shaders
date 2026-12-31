package ee.vance.amshaders.compat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Free list allocator over large GPU pages. Contains no GL calls so it can be
 * tested alone. Render thread only. Offsets and sizes are multiples of 48,
 * which makes every offset a whole vertex index at both 16 and 24 byte strides. */
public final class LandArena {
    public static final int ALIGN = 48;

    /** Creates and deletes the storage behind a page. create returns 0 on failure. */
    public interface Storage {
        int create(int bytes);
        void destroy(int id);
    }

    public static final class Page {
        public final int id;
        final TreeMap<Integer, Integer> free = new TreeMap<>();
        int used;
        /** Upper bound on the largest free range, tightened after a failed scan. */
        int largest;

        Page(int id, int bytes) {
            this.id = id;
            largest = bytes;
            free.put(0, bytes);
        }
    }

    public static final class Block {
        public final Page page;
        public final int offset;
        /** Reserved bytes, rounded up to the alignment. */
        public final int size;
        /** Bytes the caller asked for. */
        public final int bytes;
        boolean live = true;

        Block(Page page, int offset, int size, int bytes) {
            this.page = page;
            this.offset = offset;
            this.size = size;
            this.bytes = bytes;
        }

        public boolean live() { return live; }
    }

    private final Storage storage;
    private final int pageBytes;
    private final int maxPages;
    private final List<Page> pages = new ArrayList<>();
    /** Set when storage could not be created. Cleared once anything is freed. */
    private boolean exhausted;

    public LandArena(Storage storage, int pageBytes, int maxPages) {
        this.storage = storage;
        this.pageBytes = pageBytes - pageBytes % ALIGN;
        this.maxPages = maxPages;
        if (this.pageBytes <= 0) throw new IllegalArgumentException("page too small");
    }

    public static int round(int bytes) {
        return Math.toIntExact((bytes + (long) (ALIGN - 1)) / ALIGN * ALIGN);
    }

    /** Lowest fitting range in the oldest page, so pieces gather in few pages. */
    public Block alloc(int bytes) {
        if (bytes <= 0 || bytes > pageBytes) return null;
        int size = round(bytes);
        for (Page page : pages) {
            Block block = take(page, size, bytes);
            if (block != null) return block;
        }
        if (exhausted || pages.size() >= maxPages) return null;
        int id = storage.create(pageBytes);
        if (id == 0) {
            exhausted = true;
            return null;
        }
        Page page = new Page(id, pageBytes);
        pages.add(page);
        return take(page, size, bytes);
    }

    private static Block take(Page page, int size, int bytes) {
        if (size > page.largest) return null;
        int seen = 0;
        for (Map.Entry<Integer, Integer> range : page.free.entrySet()) {
            int length = range.getValue();
            if (length >= size) {
                int offset = range.getKey();
                page.free.remove(offset);
                if (length > size) page.free.put(offset + size, length - size);
                page.used += size;
                return new Block(page, offset, size, bytes);
            }
            seen = Math.max(seen, length);
        }
        page.largest = seen;
        return null;
    }

    /** Safe to call twice for the same block. */
    public void free(Block block) {
        if (block == null || !block.live) return;
        block.live = false;
        Page page = block.page;
        int start = block.offset, length = block.size;
        Map.Entry<Integer, Integer> before = page.free.lowerEntry(start);
        if (before != null && before.getKey() + before.getValue() == start) {
            page.free.remove(before.getKey());
            start = before.getKey();
            length += before.getValue();
        }
        Integer after = page.free.remove(block.offset + block.size);
        if (after != null) length += after;
        page.free.put(start, length);
        page.largest = Math.max(page.largest, length);
        page.used -= block.size;
        exhausted = false;
        if (page.used == 0 && pages.size() > 1) {
            pages.remove(page);
            storage.destroy(page.id);
        }
    }

    /** Gives back every page nothing lies in, the last one too: the land is gone. */
    public void drain() {
        for (int i = pages.size() - 1; i >= 0; i--) {
            Page page = pages.get(i);
            if (page.used != 0) continue;
            pages.remove(i);
            storage.destroy(page.id);
        }
    }

    public int pages() { return pages.size(); }

    public long used() {
        long sum = 0;
        for (Page page : pages) sum += page.used;
        return sum;
    }

    /** Throws when the free lists are out of order, touching or miscounted. */
    void check() {
        for (Page page : pages) {
            int end = -1, sum = 0;
            for (Map.Entry<Integer, Integer> range : page.free.entrySet()) {
                int at = range.getKey(), length = range.getValue();
                if (at <= end || length <= 0 || at % ALIGN != 0 || length % ALIGN != 0 || length > page.largest)
                    throw new IllegalStateException("bad range " + at + "+" + length);
                end = at + length;
                sum += length;
            }
            if (end > pageBytes || sum + page.used != pageBytes) throw new IllegalStateException("bytes lost");
        }
    }
}
