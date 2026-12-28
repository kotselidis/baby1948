package demo.baby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BabyTest {

    /**
     * The numbers that were tried in 1948, with the answers and the count of instructions that Geoff Tootill published: for the program as it is here, and
     * with a jump back to line 1 instead of 2. His article prints 2097147 for the largest number, but his second count only fits 2097157.
     */
    @ParameterizedTest
    @CsvSource({"262144, 131072, 2097157, 2228228", "4537, 349, 84146, 88333", "3141, 1047, 35081, 37174", "31, 1, 728, 757", "19, 1, 413, 430"})
    void firstProgram(int number, int factor, long instructions, long longer) {
        var other = Programs.first(number);
        other[16] = Baby.code(Baby.JMP, 18);
        assertEquals(longer, new Baby(other).run(5_000_000).count);
        var baby = new Baby(Programs.first(number)).run(5_000_000);
        assertTrue(baby.stopped);
        assertEquals(factor, baby.store[20] + 1);
        assertEquals(0, baby.store[24]);
        assertEquals(instructions, baby.count);
    }

    @Test
    void bothVersionsAgree() {
        for (int a = 2; a < 1500; a++) {
            int right = a - 1;
            while (a % right != 0) {
                right--;
            }
            assertEquals(right, new Baby(Programs.first(a)).run(1_000_000).store[20] + 1);
            assertEquals(right, new Baby(Programs.amended(a, a - 1)).run(1_000_000).store[27]);
        }
    }

    /** The first lines of the notebook page, with the lowest bit on the left. */
    @Test
    void bitsAreAsInTheNotebook() {
        var s = Programs.amended(262144, 262143);
        String[] page = {"00011 010", "01011 110", "01011 010", "11011 110", "11101 010", "11011 001", null, "00101 100", "01011 001", "10011 110", "10011 010", null, null, "01011 010", "10101 001", "11011 110", "11011 010", "01011 110", "01101 000"};
        for (int i = 0; i < page.length; i++) {
            if (page[i] != null) {
                String bits = new StringBuilder("%32s".formatted(Integer.toBinaryString(s[i + 1])).replace(' ', '0')).reverse().toString();
                assertEquals(page[i], bits.substring(0, 5) + " " + bits.substring(13, 16), "line " + (i + 1));
            }
        }
    }

    @Test
    void oddCases() {
        var s = new int[32];
        s[1] = Baby.code(Baby.LDN, 30);
        s[2] = Baby.code(5, 31); // the spare code subtracts as well
        s[3] = Baby.code(Baby.JMP, 29);
        s[31] = 7; // as an instruction: jump to what line 7 says
        s[30] = Baby.code(Baby.CMP, 0);
        s[29] = 29;
        var baby = new Baby(s).run(3);
        assertEquals(-s[30] - 7, baby.accumulator);
        assertEquals(29, baby.control);
        baby.step(); // the test in line 30 skips 31 and goes on at the top
        baby.step(); // line 0: jump to what line 0 says
        assertEquals(0, baby.control);
    }
}
