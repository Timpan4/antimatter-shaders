package ee.vance.amshaders.compat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LandDrawsTest {
    /** Page, vertex size, first corner, indices and place of every draw, in the order they would be drawn. */
    private static List<List<Object>> read(LandDraws d) {
        List<List<Object>> all = new ArrayList<>();
        int next = 0;
        for (int i = 0; i < d.runs; i++) {
            LandDraws.Run r = d.run(i);
            assertEquals(next, r.first, "calls follow each other");
            for (int k = r.first; k < r.first + r.count; k++) {
                int c = LandDraws.COMMAND * k;
                assertEquals(k, d.commands[c + 4], "each reads its own place");
                assertEquals(1, d.commands[c + 1]);
                all.add(List.of(r.page, r.stride, d.commands[c + 3], d.commands[c], d.offsets[3 * k], d.offsets[3 * k + 1], d.offsets[3 * k + 2]));
            }
            next += r.count;
        }
        assertEquals(d.size, next);
        return all;
    }

    @Test
    void oneCallForEachPageAndTheOrderWithinIt() {
        Random random = new Random(5);
        LandDraws d = new LandDraws();
        for (int round = 0; round < 200; round++) {
            d.clear();
            List<List<Object>> asked = new ArrayList<>();
            int n = round == 0 ? 5000 : random.nextInt(60), pages = 1 + random.nextInt(4);
            for (int i = 0; i < n; i++) {
                int page = 1 + random.nextInt(pages), stride = random.nextInt(4) == 0 ? 24 : 16, first = random.nextInt(1000) * 48 / stride;
                d.add(page, first * stride, stride, 6 * i, i, -i, 0.5f * i);
                asked.add(List.of(page, stride, first, 6 * i, (float) i, (float) -i, 0.5f * i));
            }
            assertEquals(asked, read(d), "water: as asked");
            d.group();
            List<List<Object>> want = new ArrayList<>();
            List<List<Object>> kinds = asked.stream().map(a -> a.subList(0, 2)).distinct().toList();
            for (List<Object> kind : kinds) for (List<Object> a : asked) if (a.subList(0, 2).equals(kind)) want.add(a);
            assertEquals(want, read(d));
            assertEquals(kinds.size(), d.runs);
        }
    }
}
