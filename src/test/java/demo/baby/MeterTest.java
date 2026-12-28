package demo.baby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class MeterTest {

    @BeforeAll
    static void gpu() {
        Main.prepareGpu();
    }

    /** TornadoVM's profiler knows every kernel, also when it is asked again. */
    @Test
    void everyKernelIsMeasured() {
        var machines = new Machines();
        machines.look(511, 512, 18, 18, 0.1, 640, 400, 0, 1);
        for (int n = 0; n < 2; n++) {
            machines.run(10);
            var times = Meter.read(machines.measured(10));
            assertEquals(Set.of("before", "live", "count", "after", "draw", "shrink", "across", "down", "develop"), times.keySet());
            assertTrue(times.get("live") > 0);
        }
    }
}
