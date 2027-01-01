package demo.baby;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import uk.ac.manchester.tornado.api.GridScheduler;
import uk.ac.manchester.tornado.api.KernelContext;
import uk.ac.manchester.tornado.api.TaskGraph;
import uk.ac.manchester.tornado.api.TornadoExecutionPlan;
import uk.ac.manchester.tornado.api.TornadoExecutionResult;
import uk.ac.manchester.tornado.api.WorkerGrid1D;
import uk.ac.manchester.tornado.api.enums.DataTransferMode;
import uk.ac.manchester.tornado.api.types.arrays.IntArray;

/** Many Babies that calculate together: some multiply, others add up what those have found. The GPU carries the numbers from one to the next. */
final class Crowd {

    static final int LINES = 32, LEVELS = 4, INPUTS = 4096, OUTPUTS = 4096, FRESH = 128, GROUP = 64, WIDEST = 32768;
    /** Orders: for each level the first machine and how many; then the first machine whose answer goes out, and how many; then how many get a new program. */
    static final int OUT = 2 * LEVELS, OUTS = OUT + 1, LOAD = OUT + 2, ORDERS = OUT + 3;

    /** Rows of sums. @param first,count of the machines of each level @param turned if the sums have the wrong sign @param most instructions of the slowest machine of each level, one after the other */
    record Work(int[] first, int[] count, int inputs, int rows, boolean turned, int most) {
    }

    private final List<int[]> programs = new ArrayList<>();
    private final List<int[]> wires = new ArrayList<>(); // from where, and how many
    private final IntArray orders = new IntArray(ORDERS), inputs = new IntArray(INPUTS), outputs = new IntArray(OUTPUTS), fresh = new IntArray(FRESH * (LINES + 1));
    private IntArray stores, wire, results, did;
    private TornadoExecutionPlan plan;
    private TornadoExecutionResult last;
    private int loaded;
    long instructions, nanos;

    /** @param weights rows of numbers from -127 to 127, or null if they come later @param input which input each weight multiplies */
    Work plan(int rows, int across, byte[] weights, java.util.function.IntBinaryOperator input) {
        var first = new int[LEVELS];
        var count = new int[LEVELS];
        first[0] = programs.size();
        count[0] = rows * across;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < across; c++) {
                programs.add(Sums.times(weights == null ? 0 : weights[r * across + c]));
                wires.add(new int[] {-1 - input.applyAsInt(r, c), 0});
            }
        }
        int width = across, level = 0, most = 29;
        while (width > 1) {
            int next = (width + Sums.MOST - 1) / Sums.MOST;
            level++;
            first[level] = programs.size();
            count[level] = rows * next;
            for (int r = 0; r < rows; r++) {
                for (int c = 0; c < next; c++) {
                    int many = Math.min(Sums.MOST, width - c * Sums.MOST);
                    programs.add(Sums.add(many));
                    wires.add(new int[] {first[level - 1] + r * width + c * Sums.MOST, many});
                }
            }
            most += Math.min(Sums.MOST, width) + 2;
            width = next;
        }
        return new Work(first, count, 0, rows, level % 2 == 1, most);
    }

    int machines() {
        return programs.size();
    }

    void start() {
        int many = programs.size();
        stores = new IntArray(many * LINES);
        wire = new IntArray(many * 2);
        results = new IntArray(many);
        did = new IntArray(many);
        results.init(0);
        did.init(0);
        for (int id = 0; id < many; id++) {
            for (int n = 0; n < LINES; n++) {
                stores.set(id * LINES + n, programs.get(id)[n]);
            }
            wire.set(id * 2, wires.get(id)[0]);
            wire.set(id * 2 + 1, wires.get(id)[1]);
        }
        var graph = new TaskGraph("story").transferToDevice(DataTransferMode.FIRST_EXECUTION, stores, wire, results, did)
                .transferToDevice(DataTransferMode.EVERY_EXECUTION, orders, inputs, fresh)
                .task("load", Crowd::load, new KernelContext(), fresh, orders, stores);
        var grids = new GridScheduler();
        grids.addWorkerGrid("story.load", grid(FRESH));
        for (int level = 0; level < LEVELS; level++) {
            graph = graph.task("work" + level, Crowd::work, new KernelContext(), level, orders, inputs, stores, wire, results, did);
            grids.addWorkerGrid("story.work" + level, grid(level == 0 ? WIDEST : 4096));
        }
        graph = graph.task("gather", Crowd::gather, new KernelContext(), orders, results, outputs)
                .transferToHost(DataTransferMode.EVERY_EXECUTION, outputs).transferToHost(DataTransferMode.UNDER_DEMAND, stores, did);
        grids.addWorkerGrid("story.gather", grid(OUTPUTS));
        plan = new TornadoExecutionPlan(graph.snapshot()).withGridScheduler(grids);
    }

    private static WorkerGrid1D grid(int size) {
        var grid = new WorkerGrid1D(size);
        grid.setLocalWork(GROUP, 1, 1);
        return grid;
    }

    /** A machine gets a new program before the next work. */
    void program(int machine, int weight) {
        int at = loaded++ * (LINES + 1);
        fresh.set(at, machine);
        var program = Sums.times(weight);
        for (int n = 0; n < LINES; n++) {
            fresh.set(at + 1 + n, program[n]);
        }
    }

    int[] run(Work work, int[] numbers) {
        for (int n = 0; n < numbers.length; n++) {
            inputs.set(n, numbers[n]);
        }
        int top = 0;
        for (int level = 0; level < LEVELS; level++) {
            orders.set(2 * level, work.first[level]);
            orders.set(2 * level + 1, work.count[level]);
            top = work.count[level] > 0 ? level : top;
        }
        orders.set(OUT, work.first[top]);
        orders.set(OUTS, work.rows);
        orders.set(LOAD, loaded);
        long begin = System.nanoTime();
        last = plan.execute();
        nanos += System.nanoTime() - begin;
        loaded = 0;
        var sums = new int[work.rows];
        for (int n = 0; n < sums.length; n++) {
            sums[n] = work.turned ? -outputs.get(n) : outputs.get(n);
        }
        return sums;
    }

    /** Fetches every store, and what each machine has done in all its runs. */
    IntArray[] all() {
        last.transferToHost(stores, did);
        return new IntArray[] {stores, did};
    }

    int[] program(int machine) {
        return programs.get(machine);
    }

    static void load(KernelContext gpu, IntArray fresh, IntArray orders, IntArray stores) {
        int id = gpu.globalIdx;
        if (id < orders.get(LOAD)) {
            int at = id * (LINES + 1);
            int machine = fresh.get(at);
            for (int n = 0; n < LINES; n++) {
                stores.set(machine * LINES + n, fresh.get(at + 1 + n));
            }
        }
    }

    /** A Baby gets its numbers, and runs until it stops. */
    static void work(KernelContext gpu, int level, IntArray orders, IntArray inputs, IntArray stores, IntArray wire, IntArray results, IntArray did) {
        int id = gpu.globalIdx;
        if (id < orders.get(2 * level + 1)) {
            int machine = orders.get(2 * level) + id;
            int at = machine * LINES;
            int[] s = new int[LINES];
            for (int n = 0; n < LINES; n++) {
                s[n] = stores.get(at + n);
            }
            int from = wire.get(machine * 2);
            int many = wire.get(machine * 2 + 1);
            int answer = 0;
            if (many == 0) {
                s[0] = inputs.get(-1 - from);
                answer = 30;
            } else {
                s[0] = results.get(from);
                for (int n = 1; n < many; n++) {
                    s[17 + n] = results.get(from + n);
                }
            }
            int a = 0;
            int control = 0;
            int count = 0;
            int runs = 1;
            for (int n = 0; n < 32; n++) {
                if (runs == 1) {
                    control++;
                    int now = s[control & 31];
                    int line = now & 31;
                    int value = s[line];
                    int f = (now >>> 13) & 7;
                    count++;
                    if (f == 2) {
                        a = -value;
                    } else if (f == 3) {
                        s[line] = a;
                    } else if (f == 4 || f == 5) {
                        a -= value;
                    } else if (f == 0) {
                        control = value;
                    } else if (f == 1) {
                        control += value;
                    } else if (f == 6) {
                        control += a >>> 31;
                    } else {
                        runs = 0;
                    }
                }
            }
            for (int n = 0; n < LINES; n++) {
                stores.set(at + n, s[n]);
            }
            results.set(machine, s[answer]);
            did.set(machine, did.get(machine) + count);
        }
    }

    static void gather(KernelContext gpu, IntArray orders, IntArray results, IntArray outputs) {
        int id = gpu.globalIdx;
        if (id < orders.get(OUTS)) {
            outputs.set(id, results.get(orders.get(OUT) + id));
        }
    }
}
