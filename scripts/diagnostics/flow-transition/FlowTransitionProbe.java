import com.sun.management.ThreadMXBean;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.usecase.FlowGraphExecution;
import de.thonktank.autosecretary.domain.usecase.FlowGraphExecution.Capacity;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** Synthetic allocation experiment and deterministic behavioral comparison, not a device benchmark. */
public final class FlowTransitionProbe {
    private static volatile Object sink;
    private static final Capacity FREE = new Capacity(Map.of("r", 1000), Map.of());

    public static void main(String[] args) {
        for (int seed = 0; seed < 100; seed++) journey(seed);
        for (int size : new int[]{8, 256}) allocations(size);
    }

    private static FlowGraphExecution engine() {
        var ids = new AtomicInteger();
        return new FlowGraphExecution(() -> "id-" + ids.incrementAndGet());
    }

    private static FlowGraphDefinition definition(int size, boolean chain, Random random) {
        var ids = new ArrayList<String>();
        var links = new ArrayList<FlowTileGraph.Link>();
        var nodes = new ArrayList<FlowGraphDefinition.Node>();
        var leases = new ArrayList<FlowGraphDefinition.Lease>();
        for (int i = 0; i < size; i++) {
            String id = "s" + i;
            ids.add(id);
            if (i > 0) {
                int parent = chain ? i - 1 : random.nextInt(i);
                links.add(new FlowTileGraph.Link("s" + parent, id));
                if (!chain && i > 1 && random.nextBoolean()) {
                    int second = random.nextInt(i);
                    if (second != parent) links.add(new FlowTileGraph.Link("s" + second, id));
                }
            }
            var delay = chain ? FlowDelayPolicy.fixed(0) : (i % 3 == 0
                    ? FlowDelayPolicy.rememberLast(5) : FlowDelayPolicy.fixed(random.nextInt(8)));
            nodes.add(new FlowGraphDefinition.Node(id, id, StepPrescription.forAmount(StepAmount.none()), "", delay));
            if (chain || i % 2 == 0) leases.add(new FlowGraphDefinition.Lease("l" + i, "r", id,
                    chain ? "s" + (size - 1) : id, 1, i % 2 == 0));
        }
        return new FlowGraphDefinition(TaskId.of("task"), new FlowTileGraph(ids, links), nodes, leases);
    }

    private static void journey(int seed) {
        var random = new Random(seed);
        var engine = engine();
        var definition = definition(2 + seed % 29, false, random);
        var run = engine.snapshot(definition, "s0");
        long now = 0;
        for (int turn = 0; turn < 160; turn++) {
            var capacity = new Capacity(Map.of("r", 1 + seed % 5), Map.of("r", turn % 7 == 0 ? 1L : 0L));
            var original = run;
            String before = state(run);
            String result;
            try {
                if (turn % 7 == 0) {
                    run = engine.settle(run, now, capacity);
                    result = "settle:" + (run == original);
                } else if (turn % 7 == 1) {
                    var change = engine.collect(run);
                    run = change.run;
                    result = change(change, original);
                } else if (turn % 7 == 2 && !run.availableSteps().isEmpty()) {
                    var step = run.availableSteps().get(0);
                    var change = engine.complete(run, step.id, null, 3, now, capacity);
                    run = change.run;
                    result = change(change, original);
                } else if (turn % 7 == 3) {
                    var adjustable = run.steps.values().stream().filter(s -> runCanAdjust(original, s)).findFirst();
                    var change = engine.adjustWait(run, adjustable.map(FlowGraphRun.Step::waitId).orElse("foreign"),
                            now + (turn % 2 == 0 ? 7 : 0), now, capacity);
                    run = change.run;
                    result = change(change, original);
                } else {
                    var choices = new ArrayList<>(run.steps.values());
                    var step = !run.availableSteps().isEmpty() && turn % 7 != 6
                            ? run.availableSteps().get(random.nextInt(run.availableSteps().size()))
                            : choices.get(random.nextInt(choices.size()));
                    var change = engine.complete(run, step.id, (long) random.nextInt(9), random.nextInt(100), now, capacity);
                    run = change.run;
                    result = change(change, original);
                }
            } catch (IllegalArgumentException | ArithmeticException error) {
                result = error.getClass().getName() + ":" + error.getMessage();
            }
            if (!before.equals(state(original))) throw new AssertionError("Input was mutated");
            System.out.println(seed + ":" + turn + ":" + result + ":" + state(run));
            now += random.nextInt(5);
        }
    }

    private static boolean runCanAdjust(FlowGraphRun run, FlowGraphRun.Step step) { return run.canAdjustWait(step.id); }

    private static String change(FlowGraphExecution.Change change, FlowGraphRun before) {
        return change.changed + ":" + change.durationRequired + ":" + change.paymentTau + ":"
                + change.paymentKey + ":" + (change.run == before);
    }

    private static String state(FlowGraphRun run) {
        var result = new StringBuilder(run.id).append(':').append(run.taskId).append(':').append(run.startStepId)
                .append(':').append(run.alreadyPaidTau).append(':').append(run.collected).append(':').append(run.cancelled)
                .append(':').append(run.earnedTau()).append(':').append(run.uncollectedTau()).append(':').append(run.nextReadyAt());
        for (var step : run.steps.values()) result.append('|').append(step.id).append(':').append(step.source.id)
                .append(':').append(step.state).append(':').append(step.chosenDelayMillis).append(':').append(step.readyAtEpochMillis)
                .append(':').append(step.actionAtEpochMillis).append(':').append(step.earnedTau);
        for (var lease : run.leases) result.append('|').append(lease.id).append(':').append(lease.sourceLeaseId)
                .append(':').append(lease.resourceId).append(':').append(lease.acquireStepId).append(':').append(lease.releaseStepId)
                .append(':').append(lease.units).append(':').append(lease.releaseAfterWait).append(':').append(lease.state);
        return result.toString();
    }

    private static void allocations(int size) {
        var engine = engine();
        var run = engine.settle(engine.snapshot(definition(size, true, new Random(0)), "s0"), 0, FREE);
        var first = run;
        measure("complete-next/" + size, () -> engine.complete(first, first.startStepId, null, 1, 0, FREE));
        measure("settle-noop/" + size, () -> engine.settle(first, 0, FREE));
        for (int i = 0; i < size - 1; i++)
            run = engine.complete(run, run.availableSteps().get(0).id, null, 1, 0, FREE).run;
        var last = run;
        String lastId = run.availableSteps().get(0).id;
        measure("complete-last/" + size, () -> engine.complete(last, lastId, null, 1, 0, FREE));

        // Same frozen topology, with a trailing wait. Include paths that already built only one run.
        var steps = new ArrayList<>(last.steps.values());
        var step = last.steps.get(lastId);
        var source = new FlowGraphDefinition.Node(step.source.id, step.source.title, step.source.prescription,
                step.source.note, FlowDelayPolicy.fixed(10));
        steps.set(steps.size() - 1, new FlowGraphRun.Step(step.id, source, step.state, null, null, null, 0));
        var withWait = new FlowGraphRun(last.id, last.taskId, last.startStepId, last.graph,
                steps, last.leases, last.alreadyPaidTau, false);
        var waiting = engine.complete(withWait, lastId, null, 1, 0, FREE).run;
        var done = engine.settle(waiting, 10, FREE);
        measure("adjust-future/" + size, () -> engine.adjustWait(waiting, waiting.steps.get(lastId).waitId(), 20, 1, FREE));
        measure("adjust-elapsed/" + size, () -> engine.adjustWait(waiting, waiting.steps.get(lastId).waitId(), 1, 1, FREE));
        measure("settle-elapsed/" + size, () -> engine.settle(waiting, 10, FREE));
        measure("collect/" + size, () -> engine.collect(done));
        measure("stale-action/" + size, () -> engine.complete(waiting, lastId, null, 1, 100, FREE));
    }

    private static void measure(String name, Supplier<Object> operation) {
        var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long thread = Thread.currentThread().getId();
        for (int i = 0; i < 250; i++) sink = operation.get();
        var allocations = new long[5];
        var times = new long[5];
        for (int sample = 0; sample < 5; sample++) {
            long bytes = bean.getThreadAllocatedBytes(thread), start = System.nanoTime();
            for (int i = 0; i < 100; i++) sink = operation.get();
            times[sample] = (System.nanoTime() - start) / 100;
            allocations[sample] = (bean.getThreadAllocatedBytes(thread) - bytes) / 100;
        }
        Arrays.sort(allocations);
        Arrays.sort(times);
        System.err.println(name + " bytes/op=" + allocations[2] + " ns/op=" + times[2]);
    }
}
