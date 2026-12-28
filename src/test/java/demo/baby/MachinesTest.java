package demo.baby;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

class MachinesTest {

    @BeforeAll
    static void gpu() {
        Main.prepareGpu();
    }

    /** A third of the Babies run the first program, the others anything: random instructions that jump around and overwrite themselves. */
    @Test
    void sameAsInJava() {
        var random = new Random(1948);
        var programs = new int[Wall.MANY][];
        for (int id = 0; id < Wall.MANY; id++) {
            programs[id] = id % 3 == 0 ? Programs.first(2 + id % 5000) : random.ints(Baby.LINES).toArray();
            for (int n = 0; id % 3 == 1 && n < Baby.LINES; n++) {
                programs[id][n] &= 0xe01f; // only the bits that count
            }
        }
        var machines = new Machines(false, id -> programs[id]);
        machines.orders.set(Wall.PAUSE, Integer.MAX_VALUE);
        long counted = 0;
        for (int steps : new int[] {1, 13, 500, 1486}) {
            machines.run(steps);
            counted += machines.instructions;
        }
        var all = machines.all();
        long instructions = 0;
        int stopped = 0;
        var store = new int[Baby.LINES];
        for (int id = 0; id < Wall.MANY; id++) {
            var baby = new Baby(programs[id]).run(2000);
            for (int n = 0; n < Baby.LINES; n++) {
                store[n] = all[0].get(id * Wall.LINES + n);
            }
            assertArrayEquals(baby.store, store, "store of " + id);
            assertEquals(baby.accumulator, all[1].get(id * Wall.EACH + Wall.ACCUMULATOR), "accumulator of " + id);
            assertEquals(baby.control, all[1].get(id * Wall.EACH + Wall.CONTROL), "control of " + id);
            assertEquals(baby.stopped, all[1].get(id * Wall.EACH + Wall.REST) > 0, "stop of " + id);
            instructions += baby.count;
            stopped += baby.stopped ? 1 : 0;
        }
        assertEquals(instructions, counted);
        assertTrue(stopped > 100_000 && stopped < Wall.MANY - 100_000, "stopped: " + stopped);
    }

    /** The picture is in bits that the program does not use, so the answers stay right. */
    @Test
    void pictureDoesNoHarm() {
        var machines = new Machines(false, id -> Programs.first(2 + id % 300));
        machines.orders.set(Wall.PAUSE, Integer.MAX_VALUE);
        machines.orders.set(Wall.SHOWS, Wall.ITSELF);
        for (int n = 0; n < 40; n++) {
            machines.run(500);
        }
        var stores = machines.all()[0];
        long ones = 0;
        for (int id = 0; id < Wall.MANY; id++) {
            int a = 2 + id % 300, right = a - 1;
            while (a % right != 0) {
                right--;
            }
            assertEquals(right, stores.get(id * Wall.LINES + 20) + 1, "highest factor of " + a);
            ones += Integer.bitCount(stores.get(id * Wall.LINES + 28));
        }
        assertTrue(ones > Wall.MANY, "no picture");
        assertEquals(0, stores.get(Machines.HERO * Wall.LINES + 28)); // the one in the middle stays clean
    }

    /** A picture from outside: the brighter it is, the more free bits are on, and the answers stay right here too. */
    @Test
    void showsAPicture() {
        var machines = new Machines(false, id -> Programs.first(2 + id % 300));
        machines.orders.set(Wall.PAUSE, Integer.MAX_VALUE);
        machines.orders.set(Wall.SHOWS, Wall.PICTURE);
        var picture = new byte[Wall.MANY];
        for (int n = 0; n < 40; n++) {
            for (int id = 0; n % 10 == 0 && id < Wall.MANY; id++) { // from dark on the left to bright on the right, and turned around in between
                picture[id] = (byte) (n % 20 == 0 ? 255 - id % Wall.SIDE / 4 : id % Wall.SIDE / 4);
            }
            machines.show(picture);
            machines.run(500);
        }
        var stores = machines.all()[0];
        int[] may = Machines.free();
        var ones = new long[8];
        for (int id = 0; id < Wall.MANY; id++) {
            int a = 2 + id % 300, right = a - 1;
            while (a % right != 0) {
                right--;
            }
            assertEquals(right, stores.get(id * Wall.LINES + 20) + 1, "highest factor of " + a);
            for (int n = 0; n < Wall.LINES; n++) {
                ones[id % Wall.SIDE / 128] += Integer.bitCount(stores.get(id * Wall.LINES + n) & may[n]);
            }
        }
        for (int n = 0; n < 8; n++) {
            double share = ones[n] / (632.0 * Wall.MANY / 8), wanted = (n * 32 + 15.5) / 255;
            assertEquals(wanted, share, 0.02, "part " + n);
        }
    }

    /** Looks at the wall from near and from far. -Dpictures=folder keeps the pictures. */
    @Test
    void draw() throws Exception {
        var machines = new Machines();
        int wide = 1920, high = 1200;
        machines.orders.set(Wall.SHOWS, Wall.ITSELF);
        machines.orders.set(Wall.PAUSE, 30);
        for (int n = 0; n < 60; n++) {
            machines.run(1000);
        }
        for (float scale : new float[] {0.036f, 0.15f, 0.6f, 2f, 8f, 34f}) {
            machines.look(511, 512, 18, 18, scale, wide, high, 0, 1);
            machines.run(14);
            long begin = System.nanoTime();
            for (int n = 0; n < 40; n++) {
                machines.run(14);
            }
            double ms = (System.nanoTime() - begin) / 40e6;
            var p = new byte[wide * high];
            machines.pixels(p, 0, p.length);
            var image = new BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB);
            long sum = 0;
            for (int i = 0; i < wide * high; i++) {
                int v = p[i] & 255;
                sum += v;
                image.setRGB(i % wide, i / wide, v << 8 | v * v / 400 << 16 | v * v / 330);
            }
            System.out.printf("%.3f dots a pixel: %.2f ms, mean %d%n", scale, ms, sum / wide / high);
            assertTrue(sum > wide * high, "It is dark");
            String folder = System.getProperty("pictures", "");
            if (!folder.isEmpty()) {
                ImageIO.write(image, "png", new File(folder, "wall-%06.3f.png".formatted(scale)));
            }
        }
    }

    @Test
    @EnabledIfSystemProperty(named = "measure", matches = "true")
    void speed() {
        var machines = new Machines(false, id -> Programs.first(Wall.next(id, 0)));
        machines.run(1);
        for (int steps : new int[] {14, 100, 1000, 5000}) {
            machines.run(steps);
            long begin = System.nanoTime(), all = 0;
            int rounds = 0;
            for (; System.nanoTime() - begin < 2e9; rounds++) {
                machines.run(steps);
                all += machines.instructions;
            }
            double seconds = (System.nanoTime() - begin) / 1e9;
            System.out.printf("%d steps: %.2f ms, %.2f billion instructions a second, %d done, %d stand%n", steps, seconds / rounds * 1e3, all / seconds / 1e9, machines.done, machines.standing);
        }
    }
}
