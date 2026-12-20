package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Only the start writes snapshot content. Later transitions never remap a whole entity for update. */
final class FlowRunMapper {
    static GraphRunEntity header(FlowGraphRunRecord record) {
        var run = record.run;
        var row = new GraphRunEntity();
        row.id = run.id;
        row.taskId = run.taskId.value;
        row.seedStepId = run.steps.get(run.startStepId).source.id;
        row.startStepId = run.startStepId;
        row.sourceKey = record.sourceKey;
        row.scheduledOn = record.scheduledOn.toString();
        row.slot = record.slot.storageCode;
        row.queueOrder = record.queueOrder;
        row.nextExecutionSequence = record.nextExecutionSequence;
        row.createdAtEpochMillis = record.createdAtEpochMillis;
        row.updatedAtEpochMillis = record.updatedAtEpochMillis;
        row.alreadyPaidTau = run.alreadyPaidTau;
        row.collected = run.collected;
        row.cancelled = run.cancelled;
        return row;
    }

    static List<GraphRunStepEntity> steps(FlowGraphRun run) {
        List<GraphRunStepEntity> rows = new ArrayList<>();
        for (String id : run.graph.stepIds) {
            var step = run.steps.get(id);
            var source = step.source;
            var stored = new StoredPrescription(source.prescription);
            var row = new GraphRunStepEntity();
            row.id = id;
            row.runId = run.id;
            row.position = rows.size();
            row.sourceTemplateId = source.id;
            row.text = source.title;
            row.amountKind = stored.kind;
            row.plannedSets = widen(stored.sets);
            row.plannedReps = widen(stored.repetitions);
            row.plannedDurationSeconds = widen(stored.durationSeconds);
            row.restTimerMode = stored.restMode;
            row.restTimerSeconds = widen(stored.restSeconds);
            row.note = source.note;
            row.delayMode = source.waitAfter.mode.name();
            row.defaultDelayMillis = source.waitAfter.defaultDelayMillis;
            row.lastUsedDelayMillis = source.waitAfter.lastUsedDelayMillis;
            row.state = step.state.name();
            row.chosenDelayMillis = step.chosenDelayMillis;
            row.readyAtEpochMillis = step.readyAtEpochMillis;
            row.actionAtEpochMillis = step.actionAtEpochMillis;
            row.earnedTau = step.earnedTau;
            rows.add(row);
        }
        return rows;
    }

    static List<GraphRunEdgeEntity> edges(FlowGraphRun run) {
        List<GraphRunEdgeEntity> rows = new ArrayList<>();
        for (var link : run.graph.links) {
            var row = new GraphRunEdgeEntity();
            row.runId = run.id;
            row.sourceStepId = link.source;
            row.targetStepId = link.target;
            rows.add(row);
        }
        return rows;
    }

    // SQLite INTEGER is signed 64-bit. Never truncate a stored amount into a valid smaller one.
    private static Long widen(Integer n) { return n == null ? null : n.longValue(); }
    private static Integer exact(Long n) { return n == null ? null : Math.toIntExact(n); }

    static final class Display {
        private final List<FlowRunSummary.Step> steps = new ArrayList<>();
        private final List<FlowRunSummary.Resource> resources = new ArrayList<>();

        void add(FlowRunDao.StepStatus row) {
            var delay = new FlowDelayPolicy(FlowDelayPolicy.Mode.valueOf(row.delayMode),
                    row.defaultDelayMillis, row.lastUsedDelayMillis);
            steps.add(new FlowRunSummary.Step(row.id, row.sourceTemplateId, row.text,
                    FlowGraphRun.State.valueOf(row.state), row.actionAtEpochMillis, row.readyAtEpochMillis,
                    row.earnedTau, delay, row.chosenDelayMillis, row.successorStarted));
        }

        void add(FlowRunDao.ResourceStatus row) {
            resources.add(new FlowRunSummary.Resource(row.resourceId, row.name, row.units,
                    FlowResourceState.valueOf(row.state)));
        }

        FlowRunSummary assemble(FlowRunDao.Header row) {
            return new FlowRunSummary(row.id, TaskId.of(row.taskId), TaskSlot.fromStorage(row.slot),
                    row.taskTitle, row.seedTitle, row.queueOrder, row.alreadyPaidTau, steps, resources);
        }
    }

    static final class Snapshot {
        private final List<String> ids = new ArrayList<>();
        private final List<FlowGraphRun.Step> steps = new ArrayList<>();
        private final List<FlowTileGraph.Link> edges = new ArrayList<>();
        private final List<FlowGraphRun.Lease> leases = new ArrayList<>();

        void add(GraphRunStepEntity row) {
            var prescription = StoredPrescription.read(row.amountKind, exact(row.plannedSets), exact(row.plannedReps),
                    exact(row.plannedDurationSeconds), row.restTimerMode, exact(row.restTimerSeconds));
            var delay = new FlowDelayPolicy(FlowDelayPolicy.Mode.valueOf(row.delayMode),
                    row.defaultDelayMillis, row.lastUsedDelayMillis);
            var node = new FlowGraphDefinition.Node(row.sourceTemplateId, row.text, prescription, row.note, delay);
            ids.add(row.id);
            steps.add(new FlowGraphRun.Step(row.id, node, FlowGraphRun.State.valueOf(row.state),
                    row.chosenDelayMillis, row.readyAtEpochMillis, row.actionAtEpochMillis, row.earnedTau));
        }

        void add(GraphRunEdgeEntity row) {
            edges.add(new FlowTileGraph.Link(row.sourceStepId, row.targetStepId));
        }

        void add(FlowRunDao.Claim row) {
            leases.add(new FlowGraphRun.Lease(row.id, row.sourceLeaseId, row.resourceId, row.acquireStepId,
                    row.releaseStepId, row.units, row.releaseAfterWait, FlowResourceState.valueOf(row.state)));
        }

        FlowGraphRunRecord assemble(GraphRunEntity row) {
            var run = new FlowGraphRun(row.id, TaskId.of(row.taskId), row.startStepId, new FlowTileGraph(ids, edges),
                    steps, leases, row.alreadyPaidTau, row.collected, row.cancelled);
            return new FlowGraphRunRecord(run, row.sourceKey, LocalDate.parse(row.scheduledOn),
                    TaskSlot.fromStorage(row.slot), row.queueOrder, Math.toIntExact(row.nextExecutionSequence),
                    row.createdAtEpochMillis, row.updatedAtEpochMillis);
        }
    }
}
