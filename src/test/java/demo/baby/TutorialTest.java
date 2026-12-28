package demo.baby;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class TutorialTest {

    private static final List<String> NAMES = List.of("JMP", "JRP", "LDN", "STO", "SUB", "", "CMP", "STP");
    private static JsonNode all;
    private static final Map<String, JsonNode> PROGRAMS = new HashMap<>();

    @BeforeAll
    static void read() {
        all = new ObjectMapper().readTree(Path.of("src/main/resources/META-INF/resources/tutorial.json").toFile());
        all.get("programs").forEach(p -> PROGRAMS.put(p.get("id").asString(), p));
    }

    private static Baby baby(String id) {
        var store = new int[Baby.LINES];
        for (var line : PROGRAMS.get(id).get("lines").properties()) {
            String[] words = line.getValue().asString().split(" ");
            int f = NAMES.indexOf(words[0]);
            store[Integer.parseInt(line.getKey())] = f < 0 ? Integer.parseInt(words[0]) : Baby.code(f, words.length > 1 ? Integer.parseInt(words[1]) : 0);
        }
        return new Baby(store);
    }

    @Test
    void examplesGiveTheirAnswers() {
        for (var program : PROGRAMS.values()) {
            if (program.has("answer")) {
                var baby = baby(program.get("id").asString()).run(10_000);
                assertTrue(baby.stopped, program.get("title").asString());
                assertEquals(program.get("answer").asInt(), program.has("in") ? baby.store[program.get("in").asInt()] : baby.accumulator, program.get("title").asString());
            }
        }
    }

    /** What the lessons say about 5 + 3 and about the first program. */
    @Test
    void lessonsAreTrue() {
        var add = baby("add");
        int[] accumulator = {-5, -8, -8, 8};
        for (int value : accumulator) {
            add.step();
            assertEquals(value, add.accumulator);
        }
        assertEquals(-8, add.store[12]);
        org.junit.jupiter.api.Assertions.assertArrayEquals(Programs.first(12), baby("first").store);
    }

    @Test
    void lessonsFitTogether() {
        for (var lesson : all.get("lessons")) {
            assertTrue(!lesson.has("program") || PROGRAMS.containsKey(lesson.get("program").asString()));
            assertEquals(lesson.has("task"), lesson.has("done"), lesson.get("title").asString());
            assertTrue(lesson.get("text").asString().length() < 600);
        }
    }

    /** Otherwise the voice comes later than its text. */
    @Test
    void voiceBeginsAtOnce() {
        var sound = new float[24000];
        java.util.Arrays.fill(sound, 8000, 12000, 0.5f);
        var cut = Voice.trim(sound, 24000);
        assertEquals(1200 + 4000 + 3000 - 1, cut.length);
        assertEquals(0.5f, cut[1200]);
        assertEquals(24000, Voice.trim(new float[24000], 24000).length);
    }

    /** She only gets words that she knows. */
    @Test
    void narratorKnowsTheWords() {
        var sounds = new Sounds();
        var texts = new java.util.ArrayList<>(List.of(all.get("webcam")));
        all.get("lessons").forEach(texts::add);
        for (var lesson : texts) {
            for (String text : new String[] {lesson.get("text").asString(), lesson.path("done").asString("")}) {
                for (String word : Sounds.plain(text.replace("{A}", "12")).split("[^\\p{L}']+")) {
                    assertTrue(word.isEmpty() || sounds.knows(word), word);
                }
            }
        }
    }
}
