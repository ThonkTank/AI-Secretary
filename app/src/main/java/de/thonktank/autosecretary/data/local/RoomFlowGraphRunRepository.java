package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository;
import de.thonktank.autosecretary.domain.repository.FlowRunReader;
import java.util.*;
import java.util.function.*;

/** Admission, state changes, offers and payment share the caller's Room transaction. */
public final class RoomFlowGraphRunRepository implements FlowGraphRunRepository, FlowRunReader {
    private final AppDatabase database;
    private final RoomIdQueries ids;

    public RoomFlowGraphRunRepository(AppDatabase database) {
        this.database = database;
        ids = new RoomIdQueries(database);
    }

    private FlowRunDao dao() {
        if (!database.inTransaction()) throw new IllegalStateException("Flow execution requires a consistent Room transaction");
        return database.flowRuns();
    }

    @Override public FlowGraphRunRecord find(String runId) { return snapshot(dao().run(runId)); }
    @Override public FlowGraphRunRecord findBySourceKey(String key) { return snapshot(dao().bySource(key)); }
    @Override public FlowGraphRunRecord findByStepId(String id) { return snapshot(dao().byStep(id)); }
    @Override public List<FlowGraphRunRecord> active() { return snapshots(dao().active()); }

    @Override public List<FlowGraphRunRecord> active(TaskId taskId) {
        return snapshots(dao().active(taskId.value));
    }

    @Override public List<FlowRunSummary> visibleRuns() {
        var dao = dao();
        return assemble(dao.visibleRuns(), row -> row.id, FlowRunMapper.Display::new, (keys, byRun) -> {
            for (var step : dao.stepStatuses(keys)) byRun.get(step.runId).add(step);
            for (var claim : dao.resourceStatuses(keys)) byRun.get(claim.runId).add(claim);
        }, FlowRunMapper.Display::assemble);
    }

    @Override public List<FlowGraphRunRecord> activationCandidates(long now) {
        requireTime(now);
        return snapshots(dao().activationCandidates(now));
    }

    private FlowGraphRunRecord snapshot(GraphRunEntity row) {
        return row == null ? null : snapshots(Collections.singletonList(row)).get(0);
    }

    private List<FlowGraphRunRecord> snapshots(List<GraphRunEntity> headers) {
        var dao = dao();
        return assemble(headers, row -> row.id, FlowRunMapper.Snapshot::new, (keys, byRun) -> {
            for (var step : dao.steps(keys)) byRun.get(step.runId).add(step);
            for (var edge : dao.edges(keys)) byRun.get(edge.runId).add(edge);
            for (var claim : dao.claims(keys)) byRun.get(claim.runId).add(claim);
        }, FlowRunMapper.Snapshot::assemble);
    }

    /** Header order is authoritative. Hold child rows for at most one SQLite batch at a time. */
    private static <H, B, R> List<R> assemble(List<H> headers, Function<H, String> id, Supplier<B> builder,
                                              BiConsumer<List<String>, Map<String, B>> load,
                                              BiFunction<B, H, R> finish) {
        List<R> result = new ArrayList<>(headers.size());
        for (int i = 0; i < headers.size(); i += RoomIdQueries.LIMIT) {
            var batch = headers.subList(i, Math.min(i + RoomIdQueries.LIMIT, headers.size()));
            Map<String, B> byRun = new HashMap<>();
            for (var row : batch) byRun.put(id.apply(row), builder.get());
            load.accept(new ArrayList<>(byRun.keySet()), byRun);
            for (var row : batch) result.add(finish.apply(byRun.get(id.apply(row)), row));
        }
        return Collections.unmodifiableList(result);
    }

    @Override public Long nextReadyAtEpochMillis() { return dao().nextReadyAtEpochMillis(); }

    @Override public Map<String, Long> consumingUnitsFor(Set<String> resources) {
        return units(resources, dao()::consumingUnits);
    }

    @Override public Map<String, Long> activeUnitsFor(Set<String> resources) {
        return units(resources, dao()::activeUnits);
    }

    private Map<String, Long> units(Set<String> resources, Function<List<String>, List<FlowRunDao.Usage>> query) {
        Map<String, Long> result = new HashMap<>();
        for (var row : ids.byId(new ArrayList<>(resources), query)) result.put(row.resourceId, row.units);
        return Collections.unmodifiableMap(result);
    }

    @Override public FlowGraphRunRecord insert(FlowCandidate candidate, FlowGraphRun run, long now) {
        var dao = dao();
        requireTime(now);
        if (!candidate.taskId.equals(run.taskId)
                || !candidate.seedStepId.equals(run.steps.get(run.startStepId).source.id))
            throw new IllegalArgumentException("Candidate and run disagree");
        var record = new FlowGraphRunRecord(run, candidate.sourceKey, candidate.scheduledOn,
                candidate.slot, candidate.queueOrder, 0, now, now);
        dao.insertRun(FlowRunMapper.header(record));
        dao.insertSteps(FlowRunMapper.steps(run));
        if (!run.graph.links.isEmpty()) dao.insertEdges(FlowRunMapper.edges(run));
        for (var lease : run.leases) {
            boolean reserved = lease.state != FlowResourceState.PLANNED;
            boolean released = lease.state == FlowResourceState.RELEASED;
            boolean activated = lease.state == FlowResourceState.ACTIVE || released;
            if (dao.insertClaim(lease.id, run.id, lease.sourceLeaseId, lease.resourceId, lease.units,
                    lease.acquireStepId, lease.releaseStepId, lease.releaseAfterWait, lease.state.name(),
                    reserved ? now : null, activated ? now : null, released ? now : null) == -1L)
                throw new IllegalStateException("Capacity disappeared during admission");
        }
        return record;
    }

    @Override public void update(FlowRunTransition transition, long now) {
        var dao = dao();
        requireTime(now);
        var run = transition.after;
        for (var change : transition.steps) {
            var old = change.before;
            var next = change.after;
            if (dao.transitionStep(run.id, old.id, old.state.name(), old.chosenDelayMillis, old.readyAtEpochMillis,
                    old.actionAtEpochMillis, old.earnedTau, next.state.name(), next.chosenDelayMillis,
                    next.readyAtEpochMillis, next.actionAtEpochMillis, next.earnedTau) != 1)
                throw new IllegalStateException("Execution step disappeared or changed");
        }
        for (var change : transition.leases) {
            if (dao.transitionClaim(run.id, change.before.id, change.before.state.name(),
                    change.after.state.name(), now) != 1)
                throw new IllegalStateException("Execution capacity disappeared or changed");
        }
        if (dao.transitionRun(run.id, run.taskId.value, run.startStepId, run.cancelled,
                transition.before.alreadyPaidTau, transition.before.collected, run.alreadyPaidTau, run.collected, now) != 1)
            throw new IllegalStateException("Execution disappeared or changed");
    }

    @Override public boolean reorder(String runId, long queueOrder, long now) {
        requireIdentity(runId);
        requireTime(now);
        if (queueOrder < 0L) throw new IllegalArgumentException("Queue order must not be negative");
        return dao().reorder(runId, queueOrder, now) == 1;
    }

    @Override public Map<String, Allocation> allocateExecutions(Map<String, Demand> byRun) {
        for (String id : byRun.keySet()) requireIdentity(id);
        return new FlowExecutionAllocator(dao(), ids).reserve(byRun);
    }

    private static void requireIdentity(String value) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Run identity is missing");
    }

    private static void requireTime(long now) {
        if (now < 0L) throw new IllegalArgumentException("Timestamp must not be negative");
    }
}
