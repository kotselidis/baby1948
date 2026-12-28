package demo.baby;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;

/** What is under the hood, for the page: which GPU, how busy it is, how long each kernel takes, and what Java does. */
@Singleton
@Path("/api/tech")
public class Engine {

    /** @param load of the whole GPU, also from other programs, in percent, or -1 if nobody tells @param memory of it in use, in bytes, or -1 */
    public record Gpu(String name, String backend, int cores, int load, long memory) {
    }

    /** @param kernels ms of each @param cpu percent of all cores together, that this program uses */
    public record Tech(Gpu gpu, Map<String, Double> kernels, Map<String, String> versions, String java, double cpu, int cores, long heap) {
    }

    private static final Pattern LOAD = Pattern.compile("\"Device Utilization %\"=(\\d+)"), MEMORY = Pattern.compile("\"In use system memory\"=(\\d+)"), CORES = Pattern.compile("\"gpu-core-count\" = (\\d+)");
    private static final boolean MAC = System.getProperty("os.name").startsWith("Mac");

    @Inject
    Room room;
    private final Map<String, String> versions = versions();
    private Gpu gpu;
    private long asked;

    static Map<String, String> versions() {
        try (var in = Engine.class.getResourceAsStream("/data/versions.properties")) {
            var all = new Properties();
            all.load(in);
            var names = new TreeMap<String, String>();
            all.forEach((k, v) -> names.put((String) k, ((String) v).replace("-jdk22plus", "")));
            return names;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @GET
    @Produces("application/json")
    public Tech now() throws Exception {
        if (room.doing() != null) {
            return new Tech(null, Map.of(), versions, Runtime.version().toString(), 0, 0, 0);
        }
        var system = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        return new Tech(gpu(), room.kernels(), versions, Runtime.version().toString(), Math.max(0, system.getProcessCpuLoad()) * 100, system.getAvailableProcessors(), ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
    }

    /** The operating system knows how busy the GPU is, and TornadoVM does not. */
    private synchronized Gpu gpu() throws Exception {
        if (gpu != null && System.nanoTime() - asked < 900_000_000L) {
            return gpu;
        }
        asked = System.nanoTime();
        if (gpu == null) {
            var device = room.alone(TornadoExecutionPlan::getDefaultDevice);
            if (device == null) {
                return null; // the demo ends
            }
            gpu = new Gpu(device.getPhysicalDevice().getDeviceName().strip(), device.getTornadoVMBackend().name(), 0, -1, -1);
        }
        try {
            if (MAC) {
                String said = ask("ioreg", "-r", "-d", "1", "-c", "IOAccelerator");
                gpu = new Gpu(gpu.name, gpu.backend, (int) find(CORES, said, 0), (int) find(LOAD, said, -1), find(MEMORY, said, -1));
            } else {
                String[] said = ask("nvidia-smi", "--query-gpu=utilization.gpu,memory.used", "--format=csv,noheader,nounits").lines().findFirst().orElse("").split(",");
                gpu = new Gpu(gpu.name, gpu.backend, 0, Integer.parseInt(said[0].strip()), Long.parseLong(said[1].strip()) << 20);
            }
        } catch (IOException | RuntimeException e) {
            gpu = new Gpu(gpu.name, gpu.backend, gpu.cores, -1, -1); // this computer has no such program
        }
        return gpu;
    }

    private static long find(Pattern what, String in, long otherwise) {
        var found = what.matcher(in);
        return found.find() ? Long.parseLong(found.group(1)) : otherwise;
    }

    private static String ask(String... command) throws Exception {
        var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        var said = new String(process.getInputStream().readAllBytes());
        if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.destroy();
        }
        return said;
    }
}
