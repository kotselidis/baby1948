package demo.baby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class SumsTest {

    @Test
    void everyWeightMultiplies() {
        var random = new Random(1948);
        long all = 0, most = 0;
        for (int weight = -127; weight <= 127; weight++) {
            for (int n = 0; n < 200; n++) {
                int number = n == 0 ? 32767 : n == 1 ? -32767 : n == 2 ? 0 : random.nextInt(-32767, 32768);
                var baby = new Baby(Sums.times(weight));
                baby.store[Sums.IN] = number;
                baby.run(100);
                assertTrue(baby.stopped);
                assertEquals(weight * number, baby.store[Sums.KEPT], weight + " x " + number);
                most = Math.max(most, baby.count);
                all += baby.count;
            }
        }
        System.out.printf("multiply: %d instructions at most, %.1f on average over all weights%n", most, all / 255.0 / 200);
    }

    @Test
    void addsUp() {
        for (int count = 1; count <= Sums.MOST; count++) {
            var baby = new Baby(Sums.add(count));
            int sum = 0;
            for (int n = 0; n < count; n++) {
                baby.store[n == 0 ? 0 : 17 + n] = 1000 * n - 777;
                sum += 1000 * n - 777;
            }
            baby.run(100);
            assertTrue(baby.stopped);
            assertEquals(-sum, baby.store[0]);
        }
    }
}
