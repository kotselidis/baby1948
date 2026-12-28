package demo.baby;

import com.qxotic.jinfer.models.kokoro.Kokoro;
import io.quarkus.runtime.ShutdownEvent;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Singleton;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Response;
import java.lang.foreign.Arena;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;
import tools.jackson.databind.ObjectMapper;

/** The narrator: Kokoro, a speech network, in jinfer. It runs on the CPU, because the GPU has a million machines to run. */
@Singleton
@Path("/api/say")
public class Voice {

    private static final Logger LOG = Logger.getLogger("Voice");
    private static final String FROM = "https://huggingface.co/simonfxr/kokoro.cpp-GGUF/resolve/c64650d0950e0b718b6eeb2f18620e25daf5c90b/";
    private static final double SPEED = 0.88; // calm
    private static final double PAUSE = 0.3; // seconds between two breaths
    private static final String MODEL = "voice/kokoro-82m-f16.gguf";
    private static final int LONGEST = 800; // letters
    /** Half of a warm voice and half of one that nearly whispers. */
    private static final Map<String, String> VOICES = Map.of("af_heart", "c2f44076dfb8f9c098a85d634f6d6b46b038f80e3afdf695ff3b90f6d9ef473f", "af_nicole", "04bee67dd22b1eb687e50187c6851db96b6a1ebeee96daf5ec9448427a1bce42");

    @ConfigProperty(name = "babies.store")
    String folder;
    @ConfigProperty(name = "quarkus.http.port")
    int port;

    /** What was asked last is said first: nobody waits for the rest any more. */
    private final ExecutorService thread = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingDeque<>() {
        @Override
        public boolean offer(Runnable work) {
            return offerFirst(work);
        }
    }, Thread.ofPlatform().name("voice").daemon().factory());
    private final Map<String, Future<byte[]>> said = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Future<byte[]>> eldest) {
            return size() > 120;
        }
    };
    private final Set<String> lessons = lessons();
    private final AtomicBoolean prepares = new AtomicBoolean();
    private Kokoro speech;
    private Kokoro.State state;
    private Map<Integer, Integer> tokens;
    private Sounds sounds;

    /** Prepares the lessons while nobody waits for them, so that each sentence begins at once. The voice itself is only downloaded when somebody wants to hear it. */
    void start(@Observes StartupEvent event) {
        if (Files.exists(java.nio.file.Path.of(folder, MODEL))) {
            prepare();
        }
    }

    private void prepare() {
        if (prepares.compareAndSet(false, true)) {
            Thread.ofVirtual().start(() -> {
                try {
                    for (String sentence : lessons) {
                        thread.submit(() -> speak(sentence)).get();
                    }
                } catch (Exception e) {
                    prepares.set(false);
                    LOG.debug("Not all lessons are ready", e);
                }
            });
        }
    }

    /** Every sentence of the tutorial that is always the same. The page cuts the texts in the same way. */
    static Set<String> lessons() {
        try (var in = Voice.class.getResourceAsStream("/META-INF/resources/tutorial.json")) {
            var all = new LinkedHashSet<String>();
            for (var lesson : new ObjectMapper().readTree(in).get("lessons")) {
                for (String text : List.of(lesson.get("text").asString(), lesson.path("done").asString(""))) {
                    if (!text.isEmpty() && !text.contains("{")) {
                        all.addAll(List.of(text.split("(?<=[.!?]) +")));
                    }
                }
            }
            return all;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    void stop(@Observes ShutdownEvent event) {
        thread.shutdownNow();
    }

    /** @return a WAV file with this text. Only the demo's own page may ask. */
    @POST
    @Consumes("text/plain")
    @Produces("audio/wav")
    public Response say(@HeaderParam("Origin") String origin, String text) throws Exception {
        if (!Door.ours(origin, port)) {
            return Response.status(403).build();
        }
        if (text.isBlank() || text.length() > LONGEST) {
            return Response.status(400).build();
        }
        Future<byte[]> sound;
        synchronized (said) {
            sound = said.computeIfAbsent(text, t -> thread.submit(() -> speak(t)));
        }
        try {
            byte[] wav = sound.get();
            prepare();
            return Response.ok(wav).build();
        } catch (java.util.concurrent.ExecutionException e) {
            synchronized (said) {
                said.remove(text); // perhaps it works the next time, when the network is back
            }
            LOG.warn("The narrator cannot speak: " + e.getCause().getMessage());
            return Response.status(503).build();
        }
    }

    private byte[] speak(String text) throws Exception {
        if (!lessons.contains(text)) {
            return make(text);
        }
        var file = java.nio.file.Path.of(folder, "voice", "lessons", UUID.nameUUIDFromBytes((SPEED + " " + PAUSE + " " + text).getBytes(StandardCharsets.UTF_8)) + ".wav");
        if (Files.exists(file)) {
            return Files.readAllBytes(file);
        }
        byte[] wav = make(text);
        Files.createDirectories(file.getParent());
        var part = Files.createTempFile(file.getParent(), "voice", ".part");
        Files.write(part, wav);
        Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        return wav;
    }

    private byte[] make(String text) throws Exception {
        if (sounds == null) {
            sounds = new Sounds();
        }
        return say(sounds.breaths(text));
    }

    private byte[] say(List<String> breaths) throws Exception {
        if (speech == null) {
            var store = new Store(java.nio.file.Path.of(folder));
            if (!Files.exists(store.path(MODEL))) {
                LOG.info("Getting the narrator's voice, 164 MB, only this once");
            }
            var model = store.get(MODEL, FROM + "kokoro-82m-f16.gguf", "597926de84f5550e1526ce0abde4e496209d464afc9274d8603d14f3c04d1f67", n -> { });
            var voices = new ArrayList<byte[]>();
            for (var voice : VOICES.entrySet()) {
                String name = "kokoro-voice-" + voice.getKey() + ".gguf";
                voices.add(Files.readAllBytes(store.get("voice/" + name, FROM + "voices/" + name, voice.getValue(), n -> { })));
            }
            var soft = Files.write(store.path("voice/soft.gguf"), blend(voices.get(0), voices.get(1)));
            speech = Kokoro.load(model, soft, Arena.ofAuto());
            state = speech.newState();
            tokens = new HashMap<>();
            String[] all = speech.configuration().tokens();
            for (int i = 0; i < all.length; i++) {
                if (all[i] != null && !all[i].isEmpty()) {
                    tokens.put(all[i].codePointAt(0), i);
                }
            }
        }
        long begin = System.nanoTime();
        var parts = new ArrayList<float[]>();
        int rate = speech.configuration().sampleRate();
        for (String breath : breaths) {
            parts.add(soften(trim(speech.synthesize(state, breath.codePoints().filter(tokens::containsKey).map(tokens::get).toArray(), SPEED, 0), rate), rate));
            parts.add(new float[(int) (rate * PAUSE)]);
        }
        byte[] wav = wav(parts, rate);
        LOG.debugf("%.0f s of speech in %.1f s on the CPU", (wav.length - 44) / 2.0 / rate, (System.nanoTime() - begin) / 1e9);
        return wav;
    }

    /** A voice is a table of 510 x 256 numbers at the end of its file. The one in the middle between two voices is a voice too. */
    static byte[] blend(byte[] one, byte[] other) {
        int table = 510 * 256 * Float.BYTES, head = one.length - table;
        if (one.length != other.length || head < 0) {
            throw new IllegalArgumentException("These voices do not fit together");
        }
        var both = ByteBuffer.wrap(one.clone()).order(ByteOrder.LITTLE_ENDIAN);
        var second = ByteBuffer.wrap(other).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = head; i < one.length; i += Float.BYTES) {
            both.putFloat(i, (both.getFloat(i) + second.getFloat(i)) / 2);
        }
        return both.array();
    }

    /** Cuts off the silence at both ends, so that the voice begins together with its text. Soft sounds right at the edge stay. */
    static float[] trim(float[] sound, int rate) {
        int first = 0, last = sound.length - 1;
        while (first < last && Math.abs(sound[first]) < 0.008f) {
            first++;
        }
        while (last > first && Math.abs(sound[last]) < 0.008f) {
            last--;
        }
        return first == last ? sound : java.util.Arrays.copyOfRange(sound, Math.max(0, first - rate / 20), Math.min(sound.length, last + rate / 8));
    }

    /** Takes the edge off: everything above about 3,500 Hz, where S and T hiss, gets half as loud, and each breath begins and ends gently. */
    static float[] soften(float[] sound, int rate) {
        double follow = 1 - Math.exp(-2 * Math.PI * 3500 / rate), low = 0;
        int edge = Math.min(rate / 50, sound.length / 2);
        for (int i = 0; i < sound.length; i++) {
            low += follow * (sound[i] - low);
            double fade = Math.min(1, Math.min(i, sound.length - 1 - i) / (double) Math.max(1, edge));
            sound[i] = (float) ((low + 0.5 * (sound[i] - low)) * fade);
        }
        return sound;
    }

    private static byte[] wav(List<float[]> parts, int rate) {
        int length = parts.stream().mapToInt(p -> p.length).sum();
        var file = Sound.wav(length, 1, rate);
        for (float[] part : parts) {
            for (float value : part) {
                file.putShort((short) Math.round(Math.clamp(value, -1f, 1f) * 32767));
            }
        }
        return file.array();
    }
}
