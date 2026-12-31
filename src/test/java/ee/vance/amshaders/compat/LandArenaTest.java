package ee.vance.amshaders.compat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LandArenaTest {
    private static final class Pages implements LandArena.Storage {
        int next = 1, limit = 99;
        final Set<Integer> live = new HashSet<>();
        public int create(int bytes) {
            if (live.size() >= limit) return 0;
            live.add(next);
            return next++;
        }
        public void destroy(int id) { assertTrue(live.remove(id), "destroyed twice"); }
    }

    @Test
    void rangesNeverOverlapAndAllComeBack() {
        Pages pages = new Pages();
        LandArena arena = new LandArena(pages, 48 * 10 + 7, 3);
        assertTrue(arena.alloc(0) == null && arena.alloc(481) == null, "bad sizes");
        LandArena.Block a = arena.alloc(1), b = arena.alloc(49), c = arena.alloc(48);
        assertTrue(a.offset == 0 && a.size == 48 && b.offset == 48 && b.size == 96 && c.offset == 144, "split");
        assertTrue(b.bytes == 49, "asked size kept");
        arena.free(b);
        arena.free(b);
        assertTrue(arena.used() == 96, "double free ignored");
        assertTrue(arena.alloc(96).offset == 48, "hole reused");
        LandArena.Block rest = arena.alloc(48 * 6);
        assertTrue(rest.offset == 192 && arena.pages() == 1, "page filled");
        LandArena.Block second = arena.alloc(48 * 10);
        assertTrue(second.page != a.page && arena.pages() == 2, "grows");
        LandArena.Block third = arena.alloc(48);
        assertTrue(arena.pages() == 3 && arena.alloc(480) == null, "page limit");
        arena.free(third);
        assertTrue(arena.pages() == 2 && pages.live.size() == 2, "empty page dropped");
        pages.limit = 2;
        assertTrue(arena.alloc(480) == null, "storage refused");
        pages.limit = 9;
        assertTrue(arena.alloc(480) == null, "not asked again until something is freed");
        arena.free(second);
        assertTrue(arena.alloc(480) != null, "asked again");
        arena.check();

        // Random use against a byte map.
        pages = new Pages();
        int unit = 512;
        arena = new LandArena(pages, 48 * unit, 6);
        Random random = new Random(41);
        List<LandArena.Block> live = new ArrayList<>();
        Map<Integer, BitSet> taken = new HashMap<>();
        int refused = 0;
        for (int i = 0; i < 200_000; i++) {
            if (live.isEmpty() || random.nextInt(100) < (i / 20_000 % 2 == 0 ? 60 : 40)) {
                LandArena.Block block = arena.alloc(1 + random.nextInt(48 * 40));
                if (block == null) { refused++; continue; }
                assertTrue(block.offset % 48 == 0 && block.offset % 16 == 0 && block.offset % 24 == 0, "alignment");
                var bits = taken.computeIfAbsent(block.page.id, k -> new BitSet());
                int from = block.offset / 48, to = from + block.size / 48;
                assertTrue(to <= unit && bits.nextSetBit(from) < 0 | bits.nextSetBit(from) >= to, "overlap");
                bits.set(from, to);
                live.add(block);
            } else {
                int at = random.nextInt(live.size());
                LandArena.Block block = live.get(at);
                live.set(at, live.get(live.size() - 1));
                live.remove(live.size() - 1);
                taken.get(block.page.id).clear(block.offset / 48, (block.offset + block.size) / 48);
                arena.free(block);
            }
            if (i % 97 == 0) arena.check();
        }
        for (LandArena.Block block : live) arena.free(block);
        arena.check();
        assertTrue(refused > 0 && arena.used() == 0 && arena.pages() == 1 && pages.live.size() == 1, "all returned");
        assertTrue(arena.alloc(48 * unit) != null, "fully coalesced");
        assertEquals(1, pages.live.size(), "a page is kept while the land is there");
        for (LandArena.Block block : live) arena.free(block);
    }

    @Test
    void theLastPageGoesWithTheLand() {
        Pages pages = new Pages();
        LandArena arena = new LandArena(pages, 480, 3);
        LandArena.Block a = arena.alloc(480), b = arena.alloc(48);
        arena.free(a);
        arena.drain();
        assertEquals(1, pages.live.size());
        assertTrue(b.live());
        arena.free(b);
        arena.drain();
        assertTrue(pages.live.isEmpty() && arena.pages() == 0);
        assertNotNull(arena.alloc(48), "and starts anew");
        arena.check();
    }
}
