package demo.baby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

class HuntTest {

    /** All ways find the same program, and the exact simulator says that it is right. */
    @Test
    void allFindTheSame() {
        Main.prepareGpu();
        var ways = new TreeMap<>(Map.of("gpu", new Hunt.OnGpu(), "plain", new Hunt.Plain(), "vectors", new Hunt.Vectors()));
        for (int wanted : new int[] {0, 1, -2, 5, 7, 16403}) {
            int first = ways.get("plain").find(3, wanted);
            assertTrue(first >= 0, "nothing gives " + wanted);
            ways.forEach((name, way) -> assertEquals(first, way.find(3, wanted), name + " for " + wanted));
            var baby = new Baby(Hunt.program(3, first)).run(Hunt.STEPS);
            assertTrue(baby.stopped);
            assertEquals(wanted, baby.accumulator);
        }
    }

    /** How fast they are, when nothing can be found, and how long it takes for some numbers. */
    @Test
    @EnabledIfSystemProperty(named = "measure", matches = "true")
    void speed() {
        Main.prepareGpu();
        var ways = new TreeMap<>(Map.of("gpu", new Hunt.OnGpu(), "plain", new Hunt.Plain(), "vectors", new Hunt.Vectors()));
        ways.forEach((name, way) -> {
            for (long warm = System.nanoTime(); System.nanoTime() - warm < 4e9;) { // until Java has compiled it well
                way.find(0, 123456789);
            }
            long begin = System.nanoTime(), all = 0;
            for (int round = 0; System.nanoTime() - begin < 2e9; round++) {
                way.find(round, 123456789);
                all += way.batch();
            }
            System.out.printf("%s: %.0f million programs a second%n", name, all * 1e3 / (System.nanoTime() - begin));
        });
        for (int wanted : new int[] {8, 10, 13, 16, 21, 32, 42, 64, 100, 128, 1000, 1024, 1948, 2026}) {
            int round = 0, hit = -1;
            long begin = System.nanoTime();
            for (; round < 1600 && hit < 0; round++) {
                hit = ways.get("gpu").find(round, wanted);
            }
            System.out.printf("%d: %s after %.1f million programs, %.0f ms%n", wanted, hit >= 0, ((round - 1.0) * Hunt.BATCH + hit) / 1e6, (System.nanoTime() - begin) / 1e6);
        }
    }
}
