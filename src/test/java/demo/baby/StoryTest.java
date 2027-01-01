package demo.baby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** -Dstory=folder with stories260K.bin and tok512.bin */
@EnabledIfSystemProperty(named = "story", matches = ".+")
class StoryTest {

    private static final int MANY = Integer.getInteger("pieces", 200);

    @BeforeAll
    static void gpu() {
        Main.prepareGpu();
    }

    @Test
    void theBabiesTellAStory() throws Exception {
        var folder = Path.of(System.getProperty("story"));
        String floats = new Teller(folder, Teller.Way.FLOATS).tell(MANY), whole = new Teller(folder, Teller.Way.WHOLE).tell(MANY);
        System.out.println("FLOATS: " + floats + "\nWHOLE:  " + whole);
        var teller = new Teller(folder, Teller.Way.BABIES);
        var crowd = teller.crowd();
        System.out.println(crowd.machines() + " machines");
        teller.next(1, 0); // compiles the kernels
        teller.sums = teller.wrong = teller.products = teller.others = teller.chain = crowd.nanos = 0;
        long before = total(crowd), begin = System.nanoTime();
        String told = teller.tell(MANY);
        double seconds = (System.nanoTime() - begin) / 1e9;
        long did = total(crowd) - before;
        System.out.println("BABIES: " + told);
        System.out.printf("%d sums, %d wrong; %.1f pieces/s, GPU calls %.1f of %.1f s; %,d instructions, %,d for a piece; products %,d, other multiplications %,d; one after the other %d instructions for a piece = %.2f s in 1948%n",
                teller.sums, teller.wrong, MANY / seconds, crowd.nanos / 1e9, seconds, did, did / MANY, teller.products, teller.others, teller.chain / MANY, teller.chain / MANY * Baby.SECONDS);
        assertEquals(0, teller.wrong);
        assertEquals(whole, told);

        // the same machines in the simulator
        var stores = crowd.all()[0];
        int compared = 0;
        for (int id = 0; id < crowd.machines(); id++) {
            var store = new int[Baby.LINES];
            for (int n = 0; n < store.length; n++) {
                store[n] = stores.get(id * Baby.LINES + n);
            }
            var again = new Baby(store).run(100);
            if (store[30] != 0 && (store[1] & 0xffff) == Baby.code(Baby.LDN, 0) && store[2] == Baby.code(Baby.STO, 31)) { // one that multiplies starts again from its number
                assertTrue(again.stopped);
                assertTrue(Arrays.equals(store, again.store), "machine " + id);
                compared++;
            }
        }
        System.out.println(compared + " machines are the same in the simulator");
        assertTrue(compared > 200_000);
    }

    private static long total(Crowd crowd) {
        var did = crowd.all()[1];
        long all = 0;
        for (int n = 0; n < did.getSize(); n++) {
            all += did.get(n);
        }
        return all;
    }
}
