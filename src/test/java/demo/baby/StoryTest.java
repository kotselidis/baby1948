package demo.baby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

class StoryTest {

    private static final int MANY = Integer.getInteger("pieces", 120);

    @BeforeAll
    static void gpu() {
        Main.prepareGpu();
    }

    private static String told(Teller teller, int many) {
        var all = new StringBuilder();
        teller.tell("", null, many, (piece, guesses) -> all.append(piece));
        return all.toString();
    }

    /** With exact weights it is the story that the author of the model shows. */
    @Test
    void theModelIsRight() {
        String story = told(new Teller(Teller.Way.FLOATS, false), 120);
        assertTrue(story.startsWith("Once upon a time, there was a little girl named Lily. She loved to play outside in the park. One day, she saw a big, red ball. She wanted to play with it, but it was too high.\nLily's mom said, \"Lily, let's go to the park.\" Lily was sad"), story);
    }

    /** The page shows what the model thinks: the best three, and the one that came is always among them. */
    @Test
    void showsItsGuesses() {
        for (var luck : new java.util.Random[] {null, new java.util.Random(1)}) {
            new Teller(Teller.Way.FLOATS, false).tell("Once", luck, 60, (piece, guesses) -> {
                if (!guesses.isEmpty()) {
                    assertEquals(Teller.GUESSES, guesses.size());
                    assertEquals(1, guesses.stream().filter(Teller.Guess::taken).count());
                    assertTrue(guesses.stream().mapToDouble(Teller.Guess::chance).sum() <= 100.01);
                    assertTrue(luck != null || guesses.getFirst().taken());
                    assertTrue(guesses.get(0).chance() >= guesses.get(1).chance() && guesses.get(1).chance() >= guesses.get(2).chance());
                }
            });
        }
    }

    /** The names on the wall follow each other without a gap. */
    @Test
    void theWallHasNames() {
        var crowd = new Teller(Teller.Way.BABIES, false).crowd();
        var parts = crowd.parts();
        assertEquals(11, parts.size());
        int at = 0;
        for (var part : parts) {
            assertEquals(at, part.from());
            at = part.to();
        }
        assertEquals(crowd.machines(), at);
    }

    @Test
    void cutsIntoPieces() {
        var teller = new Teller(Teller.Way.FLOATS, false);
        for (String begin : new String[] {"Once upon a time, there was a robot", "Zoë had 3 cats"}) {
            var all = new StringBuilder();
            teller.tell(begin, null, teller.cut(begin).size(), (piece, guesses) -> all.append(piece));
            assertEquals(begin, all.toString());
        }
    }

    /** Every sum of the Babies is the same as in Java, and so is the story. Afterwards they all go back to their own work. */
    @Test
    void theBabiesTellAStory() throws Exception {
        String java = told(new Teller(Teller.Way.WHOLE, false), MANY);
        var teller = new Teller(Teller.Way.BABIES, true);
        var crowd = teller.crowd();
        var machines = new Machines(false, id -> Programs.first(Wall.next(id, 0)));
        machines.run(100);
        machines.learn(crowd);
        machines.dress(true);
        var told = new StringBuilder();
        for (int round = 0; round < 2; round++) { // the first one also compiles
            told.setLength(0);
            var thread = Thread.ofPlatform().start(() -> teller.tell("", null, MANY, (piece, guesses) -> told.append(piece)));
            long begin = System.nanoTime();
            while (thread.isAlive()) {
                var job = crowd.next(5);
                if (job != null) {
                    machines.calculate(job, false);
                }
            }
            System.out.printf("%.1f pieces/s%n", MANY / ((System.nanoTime() - begin) / 1e9));
        }
        assertEquals(java, told.toString());
        assertEquals(0, teller.wrong);
        assertTrue(teller.sums > 500_000);

        machines.orders.set(Wall.PAUSE, Integer.MAX_VALUE);
        machines.run(0);
        assertTrue(machines.instructions > 1_000_000, "instructions: " + machines.instructions);
        var stores = machines.all()[0];
        int same = 0;
        for (int id = 0; id < crowd.machines(); id++) {
            int[] store = store(stores, id);
            if (store[30] != 0 && store[1] == Baby.code(Baby.LDN, 0) && store[2] == Baby.code(Baby.STO, 31)) { // one that multiplies can begin again from its number
                assertTrue(Arrays.equals(store, new Baby(store).run(100).store), "machine " + id);
                same++;
            }
        }
        assertTrue(same > 200_000);

        machines.dress(false);
        machines.run(500);
        stores = machines.all()[0];
        for (int id = 0; id < Wall.MANY; id += 997) {
            assertTrue(Arrays.equals(new Baby(Programs.first(Wall.next(id, 0))).run(500).store, store(stores, id)), "machine " + id);
        }
    }

    private static int[] store(IntArray stores, int id) {
        var store = new int[Baby.LINES];
        for (int n = 0; n < store.length; n++) {
            store[n] = stores.get(id * Baby.LINES + n);
        }
        return store;
    }
}
