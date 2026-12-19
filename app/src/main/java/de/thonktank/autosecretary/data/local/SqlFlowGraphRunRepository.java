package de.thonktank.autosecretary.data.local;

import android.database.Cursor;
import androidx.sqlite.db.SupportSQLiteDatabase;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository;
import java.util.*;
import java.util.function.Supplier;

/** Schema-25 execution capability on the same Room connection as occurrences and the ledger. */
public final class SqlFlowGraphRunRepository implements FlowGraphRunRepository {
    private final Supplier<SupportSQLiteDatabase> connection;

    public SqlFlowGraphRunRepository(Supplier<SupportSQLiteDatabase> connection) {
        this.connection = Objects.requireNonNull(connection);
    }

    @Override public FlowGraphRunRecord find(String runId) {
        List<FlowGraphRunRecord> records = new FlowGraphSnapshotReader(database())
                .readRecords("id=?", new Object[]{runId});
        return records.isEmpty() ? null : records.get(0);
    }

    @Override public FlowGraphRunRecord findBySourceKey(String sourceKey) {
        return findSelected("SELECT id FROM step_flow_runs WHERE sourceKey=?", sourceKey);
    }

    @Override public FlowGraphRunRecord findByStepId(String runtimeStepId) {
        return findSelected("SELECT runId FROM flow_run_steps WHERE id=?", runtimeStepId);
    }

    private FlowGraphRunRecord findSelected(String query, String identity) {
        String id;
        try (Cursor cursor = database().query(query, new Object[]{identity})) {
            if (!cursor.moveToFirst()) return null;
            id = cursor.getString(0);
        }
        return find(id);
    }

    @Override public List<FlowGraphRunRecord> active() { return activeRecords(null); }

    @Override public List<FlowGraphRunRecord> active(TaskId taskId) {
        return activeRecords(Objects.requireNonNull(taskId));
    }

    private static final String ACTIVE = "collected=0 AND cancelled=0";

    private List<FlowGraphRunRecord> activeRecords(TaskId taskId) {
        String filter = ACTIVE + (taskId == null ? "" : " AND taskId=?");
        Object[] args = taskId == null ? new Object[]{} : new Object[]{taskId.value};
        return new FlowGraphSnapshotReader(database()).readRecords(filter, args);
    }

    // Include restored BLOCKED steps whose predecessors are already done, even without a timer.
    // A due predecessor selects its entire run. Admission and allocation stay in FlowGraphExecution.
    private static final String ACTIVATION = ACTIVE + " AND EXISTS ("
            + "SELECT 1 FROM flow_run_steps r WHERE r.runId=step_flow_runs.id AND ("
            + "(r.state='WAITING_TIME' AND r.readyAtEpochMillis<=?) "
            + "OR r.state='WAITING_RESOURCE' "
            + "OR (r.state='BLOCKED' AND NOT EXISTS (SELECT 1 FROM flow_run_edges e "
            + "JOIN flow_run_steps p ON p.id=e.sourceStepId WHERE e.targetStepId=r.id AND p.state!='DONE')) "
            // Zero offers require repair. Duplicates must reach the existing integrity check.
            + "OR (r.state='AVAILABLE' AND 1!=(SELECT COUNT(*)" + StepDao.OFFER_SOURCE
            + "WHERE " + StepDao.OPEN_OFFER + "))))";

    @Override public List<FlowGraphRunRecord> activationCandidates(long now) {
        requireTime(now);
        return new FlowGraphSnapshotReader(database()).readRecords(ACTIVATION, new Object[]{now});
    }

    @Override public Long nextReadyAtEpochMillis() {
        try (Cursor cursor = database().query("SELECT MIN(s.readyAtEpochMillis) FROM flow_run_steps s "
                + "JOIN step_flow_runs r ON r.id=s.runId WHERE s.state='WAITING_TIME' "
                + "AND r.collected=0 AND r.cancelled=0")) {
            return cursor.moveToFirst() && !cursor.isNull(0) ? cursor.getLong(0) : null;
        }
    }

    @Override public Map<String, Long> consumingUnitsFor(Set<String> resourceIds) {
        return units(resourceIds, "");
    }

    @Override public Map<String, Long> activeUnitsFor(Set<String> resourceIds) {
        return units(resourceIds, " AND EXISTS (SELECT 1 FROM step_flow_runs WHERE id=flow_run_resources.runId AND "
                + ACTIVE + ")");
    }

    private Map<String, Long> units(Set<String> resourceIds, String scope) {
        SupportSQLiteDatabase db = database();
        List<String> ids = new ArrayList<>(resourceIds);
        Map<String, Long> result = new HashMap<>();
        // Frozen claims survive removal of their definition. Never join to current resources.
        for (int i = 0; i < ids.size(); i += RoomIdQueries.LIMIT) {
            List<String> batch = ids.subList(i, Math.min(i + RoomIdQueries.LIMIT, ids.size()));
            String params = String.join(",", Collections.nCopies(batch.size(), "?"));
            try (Cursor cursor = db.query("SELECT resourceId,SUM(units) FROM flow_run_resources "
                    + "WHERE resourceId IN (" + params + ") AND state IN ('RESERVED','ACTIVE')"
                    + scope + " GROUP BY resourceId",
                    batch.toArray())) {
                while (cursor.moveToNext()) result.put(cursor.getString(0), cursor.getLong(1));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    @Override public FlowGraphRunRecord insert(FlowCandidate candidate, FlowGraphRun run, long now) {
        return new FlowGraphSnapshotWriter(database()).insert(candidate, run, now);
    }

    @Override public void update(FlowRunTransition transition, long now) {
        new FlowGraphSnapshotWriter(database()).update(transition, now);
    }

    @Override public boolean reorder(String runId, long queueOrder, long now) {
        requireIdentity(runId); requireTime(now);
        if (queueOrder < 0L) throw new IllegalArgumentException("Queue order must not be negative");
        FlowGraphRunRecord before = find(runId);
        if (before == null || before.run.collected || before.run.cancelled || before.queueOrder == queueOrder)
            return false;
        database().execSQL("UPDATE step_flow_runs SET queueOrder=?,updatedAtEpochMillis=? WHERE id=?",
                new Object[]{queueOrder, now, runId});
        return true;
    }

    @Override public Map<String, Allocation> allocateExecutions(Map<String, Demand> byRun) {
        for (String id : byRun.keySet()) requireIdentity(id);
        return new FlowExecutionAllocator(database()).reserve(byRun);
    }

    private SupportSQLiteDatabase database() {
        SupportSQLiteDatabase db = connection.get();
        if (!db.inTransaction()) throw new IllegalStateException("Flow execution requires a consistent Room transaction");
        return db;
    }

    private static void requireIdentity(String value) {
        if (value == null || value.trim().isEmpty()) throw new IllegalArgumentException("Run identity is missing");
    }

    private static void requireTime(long now) {
        if (now < 0L) throw new IllegalArgumentException("Timestamp must not be negative");
    }
}
