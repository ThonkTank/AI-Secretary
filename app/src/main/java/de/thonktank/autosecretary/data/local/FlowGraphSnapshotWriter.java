package de.thonktank.autosecretary.data.local;

import android.content.ContentValues;
import android.database.sqlite.SQLiteDatabase;
import androidx.sqlite.db.SimpleSQLiteQuery;
import androidx.sqlite.db.SupportSQLiteDatabase;
import de.thonktank.autosecretary.domain.model.*;

/** Current graph persistence boundary. It must share the admission/action/ledger transaction. */
final class FlowGraphSnapshotWriter {
    private final SupportSQLiteDatabase database;

    public FlowGraphSnapshotWriter(SupportSQLiteDatabase database) {
        this.database = database;
    }

    public FlowGraphRunRecord insert(FlowCandidate candidate, FlowGraphRun run, long now) {
        requireTransaction(now);
        if (!candidate.taskId.equals(run.taskId)
                || !candidate.seedStepId.equals(run.steps.get(run.startStepId).source.id))
            throw new IllegalArgumentException("Candidate and run disagree");
        var record = new FlowGraphRunRecord(run, candidate.sourceKey, candidate.scheduledOn,
                candidate.slot, candidate.queueOrder, 0, now, now);
        database.execSQL("INSERT INTO step_flow_runs(id,taskId,seedStepId,startStepId,sourceKey,scheduledOn,slot,"
                        + "queueOrder,nextExecutionSequence,createdAtEpochMillis,updatedAtEpochMillis,alreadyPaidTau,collected,cancelled) "
                        + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", new Object[]{run.id, run.taskId.value,
                        candidate.seedStepId, run.startStepId, record.sourceKey, record.scheduledOn.toString(),
                        record.slot.storageCode, record.queueOrder, record.nextExecutionSequence,
                        record.createdAtEpochMillis, record.updatedAtEpochMillis, run.alreadyPaidTau,
                        run.collected ? 1 : 0, run.cancelled ? 1 : 0});
        int position = 0;
        for (String id : run.graph.stepIds) {
            FlowGraphRun.Step step = run.steps.get(id);
            ContentValues values = stepState(step);
            values.put("id", id); values.put("runId", run.id); values.put("position", position++);
            values.put("sourceTemplateId", step.source.id); values.put("text", step.source.title);
            putPrescription(values, step.source.prescription);
            values.put("note", step.source.note); values.put("delayMode", step.source.waitAfter.mode.name());
            values.put("defaultDelayMillis", step.source.waitAfter.defaultDelayMillis);
            values.put("lastUsedDelayMillis", step.source.waitAfter.lastUsedDelayMillis);
            database.insert("flow_run_steps", SQLiteDatabase.CONFLICT_ABORT, values);
        }
        for (FlowTileGraph.Link link : run.graph.links)
            database.execSQL("INSERT INTO flow_run_edges(runId,sourceStepId,targetStepId) VALUES (?,?,?)",
                    new Object[]{run.id, link.source, link.target});
        insertLeases(run, now);
        return record;
    }

    private void insertLeases(FlowGraphRun run, long now) {
        if (run.leases.isEmpty()) return;
        // Freeze name and limit in the same statement as the claim, without a cursor per lease.
        try (var insert = database.compileStatement(
                "INSERT INTO flow_run_resources(id,runId,sourceLeaseId,resourceId,resourceName,capacityAtCreation,"
                + "units,acquireStepId,releaseStepId,releaseAfterWait,state,reservedAtEpochMillis,activatedAtEpochMillis,releasedAtEpochMillis) "
                + "SELECT ?,?,?,id,name,capacity,?,?,?,?,?,?,?,? FROM capacity_resources WHERE id=?")) {
            for (FlowGraphRun.Lease lease : run.leases) {
                boolean reserved = lease.state != FlowResourceState.PLANNED;
                boolean activated = lease.state == FlowResourceState.ACTIVE || lease.state == FlowResourceState.RELEASED;
                SimpleSQLiteQuery.bind(insert, new Object[]{lease.id, run.id, lease.sourceLeaseId,
                        lease.units, lease.acquireStepId, lease.releaseStepId, lease.releaseAfterWait ? 1 : 0,
                        lease.state.name(), reserved ? now : null, activated ? now : null,
                        lease.state == FlowResourceState.RELEASED ? now : null, lease.resourceId});
                if (insert.executeInsert() == -1L)
                    throw new IllegalStateException("Capacity disappeared during admission");
            }
        } catch (java.io.IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    public void update(FlowRunTransition transition, long now) {
        requireTransaction(now);
        FlowGraphRun run = transition.after;
        for (var change : transition.steps) {
            FlowGraphRun.Step old = change.before;
            if (database.update("flow_run_steps", SQLiteDatabase.CONFLICT_ABORT, stepState(change.after),
                    "id=? AND runId=? AND state=? AND chosenDelayMillis IS ? AND readyAtEpochMillis IS ? "
                            + "AND actionAtEpochMillis IS ? AND earnedTau=?",
                    new Object[]{old.id, run.id, old.state.name(), old.chosenDelayMillis,
                            old.readyAtEpochMillis, old.actionAtEpochMillis, old.earnedTau}) != 1)
                throw new IllegalStateException("Execution step disappeared or changed");
        }
        for (var change : transition.leases) {
            FlowGraphRun.Lease old = change.before;
            FlowGraphRun.Lease lease = change.after;
            ContentValues values = new ContentValues(); values.put("state", lease.state.name());
            if (lease.state == FlowResourceState.PLANNED) {
                values.putNull("reservedAtEpochMillis");
                values.putNull("activatedAtEpochMillis");
            }
            if (lease.state != FlowResourceState.RELEASED) values.putNull("releasedAtEpochMillis");
            if (old.state == FlowResourceState.PLANNED) values.put("reservedAtEpochMillis", now);
            if ((old.state == FlowResourceState.PLANNED || old.state == FlowResourceState.RESERVED)
                    && (lease.state == FlowResourceState.ACTIVE || lease.state == FlowResourceState.RELEASED))
                values.put("activatedAtEpochMillis", now);
            if (lease.state == FlowResourceState.RELEASED) values.put("releasedAtEpochMillis", now);
            if (database.update("flow_run_resources", SQLiteDatabase.CONFLICT_ABORT, values,
                    "id=? AND runId=? AND state=?", new Object[]{lease.id, run.id, old.state.name()}) != 1)
                throw new IllegalStateException("Execution capacity disappeared or changed");
        }
        ContentValues header = new ContentValues();
        header.put("alreadyPaidTau", run.alreadyPaidTau);
        header.put("collected", run.collected ? 1 : 0);
        header.put("updatedAtEpochMillis", now);
        if (database.update("step_flow_runs", SQLiteDatabase.CONFLICT_ABORT, header,
                "id=? AND taskId=? AND startStepId=? AND alreadyPaidTau=? AND collected=? AND cancelled=?",
                new Object[]{run.id, run.taskId.value, run.startStepId, transition.before.alreadyPaidTau,
                        transition.before.collected ? 1 : 0, run.cancelled ? 1 : 0}) != 1)
            throw new IllegalStateException("Execution disappeared or changed");
    }

    private static ContentValues stepState(FlowGraphRun.Step step) {
        ContentValues values = new ContentValues();
        values.put("state", step.state.name()); values.put("chosenDelayMillis", step.chosenDelayMillis);
        values.put("readyAtEpochMillis", step.readyAtEpochMillis); values.put("actionAtEpochMillis", step.actionAtEpochMillis);
        values.put("earnedTau", step.earnedTau);
        return values;
    }

    /** Serialize the frozen graph payload directly; never create an old linear snapshot to write it. */
    private static void putPrescription(ContentValues values, StepPrescription prescription) {
        StepAmount amount = prescription.amount;
        values.put("amountKind", amount.kind().storageCode());
        values.putNull("plannedSets"); values.putNull("plannedReps"); values.putNull("plannedDurationSeconds");
        if (amount instanceof StepAmount.SetsReps) {
            values.put("plannedSets", ((StepAmount.SetsReps) amount).sets);
            values.put("plannedReps", ((StepAmount.SetsReps) amount).repetitions);
        } else if (amount instanceof StepAmount.Repetitions) {
            values.put("plannedReps", ((StepAmount.Repetitions) amount).repetitions);
        } else if (amount instanceof StepAmount.Duration) {
            values.put("plannedDurationSeconds", ((StepAmount.Duration) amount).seconds);
        }
        values.put("restTimerMode", prescription.rest.mode.name());
        values.put("restTimerSeconds", prescription.rest.customSeconds);
    }

    private void requireTransaction(long now) {
        if (!database.inTransaction()) throw new IllegalStateException("Snapshot write requires a transaction");
        if (now < 0L) throw new IllegalArgumentException("Timestamp must not be negative");
    }
}
