package de.thonktank.autosecretary.data.local;

import android.database.Cursor;
import androidx.sqlite.db.SupportSQLiteDatabase;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import java.util.*;
import java.util.function.Supplier;

/** Schema-25 graph capability sharing the catalog's Room connection and transaction. */
public final class SqlFlowGraphDefinitionRepository implements FlowGraphDefinitionRepository {
    private final Supplier<SupportSQLiteDatabase> connection;
    private final StepRepository steps;

    public SqlFlowGraphDefinitionRepository(Supplier<SupportSQLiteDatabase> connection, StepRepository steps) {
        this.connection = connection; this.steps = steps;
    }

    @Override public boolean isFlowTask(TaskId taskId) {
        try (Cursor cursor = database().query("SELECT taskKind FROM tasks WHERE id=?", new Object[]{taskId.value})) {
            return cursor.moveToFirst() && "FLOW".equals(cursor.getString(0));
        }
    }

    @Override public FlowGraphDefinition find(TaskId taskId) {
        if (!isFlowTask(taskId)) return null;
        return loadDefinition(taskId, steps.templates(taskId));
    }

    @Override public FlowGraphDefinition loadDefinition(TaskId taskId, List<TaskStepTemplate> templates) {
        SupportSQLiteDatabase db = database();
        Object[] args = {taskId.value};
        Map<String, FlowDelayPolicy> waits = new HashMap<>();
        List<FlowTileGraph.Link> links = new ArrayList<>();
        List<FlowGraphDefinition.Lease> leases = new ArrayList<>();
        try (Cursor c = db.query("SELECT w.stepId,w.mode,w.defaultDelayMillis,w.lastUsedDelayMillis "
                + "FROM flow_step_waits w JOIN task_steps s ON s.id=w.stepId WHERE s.taskId=?", args)) {
            while (c.moveToNext()) waits.put(c.getString(0), new FlowDelayPolicy(
                    FlowDelayPolicy.Mode.valueOf(c.getString(1)), c.getLong(2), c.isNull(3) ? null : c.getLong(3)));
        }
        try (Cursor c = db.query("SELECT t.sourceStepId,t.targetStepId FROM step_transitions t "
                + "JOIN task_steps s ON s.id=t.sourceStepId WHERE s.taskId=? ORDER BY s.position,t.targetStepId", args)) {
            while (c.moveToNext()) links.add(new FlowTileGraph.Link(c.getString(0), c.getString(1)));
        }
        try (Cursor c = db.query("SELECT id,resourceId,acquireStepId,releaseStepId,units,releaseAfterWait "
                + "FROM step_resource_leases WHERE taskId=? ORDER BY id", args)) {
            while (c.moveToNext()) leases.add(new FlowGraphDefinition.Lease(
                    c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getInt(4), c.getInt(5) != 0));
        }
        List<String> ids = new ArrayList<>();
        List<FlowGraphDefinition.Node> nodes = new ArrayList<>();
        for (TaskStepTemplate step : templates) {
            ids.add(step.id);
            nodes.add(new FlowGraphDefinition.Node(step.id, step.text, step.prescription, step.note,
                    Objects.requireNonNull(waits.get(step.id), "Missing flow step wait")));
        }
        return new FlowGraphDefinition(taskId, new FlowTileGraph(ids, links), nodes, leases);
    }

    @Override public void rememberDelay(TaskId taskId, String stepId, long expectedDefault, Long chosen) {
        database().execSQL("UPDATE flow_step_waits SET lastUsedDelayMillis=? WHERE stepId=? "
                + "AND mode='REMEMBER_LAST' AND defaultDelayMillis=? AND lastUsedDelayMillis IS NOT ? "
                + "AND EXISTS (SELECT 1 FROM task_steps s JOIN tasks t ON t.id=s.taskId "
                + "WHERE s.id=flow_step_waits.stepId AND t.id=? AND t.taskKind='FLOW')",
                new Object[]{chosen, stepId, expectedDefault, chosen, taskId.value});
    }

    @Override public void replace(FlowGraphDefinition definition) {
        SupportSQLiteDatabase db = database();
        Set<String> templateIds = new HashSet<>();
        for (TaskStepTemplate step : steps.templates(definition.taskId)) templateIds.add(step.id);
        if (!templateIds.equals(definition.nodes.keySet()))
            throw new IllegalArgumentException("Definition does not own exactly these task steps");
        db.execSQL("UPDATE tasks SET taskKind='FLOW' WHERE id=?", new Object[]{definition.taskId.value});
        db.execSQL("DELETE FROM step_resource_leases WHERE taskId=?", new Object[]{definition.taskId.value});
        db.execSQL("DELETE FROM step_transitions WHERE sourceStepId IN (SELECT id FROM task_steps WHERE taskId=?)",
                new Object[]{definition.taskId.value});
        db.execSQL("DELETE FROM flow_step_waits WHERE stepId IN (SELECT id FROM task_steps WHERE taskId=?)",
                new Object[]{definition.taskId.value});
        for (FlowGraphDefinition.Node node : definition.nodes.values())
            db.execSQL("INSERT INTO flow_step_waits(stepId,mode,defaultDelayMillis,lastUsedDelayMillis) VALUES (?,?,?,?)",
                    new Object[]{node.id, node.waitAfter.mode.name(), node.waitAfter.defaultDelayMillis, node.waitAfter.lastUsedDelayMillis});
        for (FlowTileGraph.Link link : definition.graph.links)
            db.execSQL("INSERT INTO step_transitions(sourceStepId,targetStepId) VALUES (?,?)", new Object[]{link.source, link.target});
        for (FlowGraphDefinition.Lease lease : definition.leases)
            db.execSQL("INSERT INTO step_resource_leases(id,taskId,resourceId,acquireStepId,releaseStepId,units,releaseAfterWait) VALUES (?,?,?,?,?,?,?)",
                    new Object[]{lease.id, definition.taskId.value, lease.resourceId, lease.acquireStepId, lease.releaseStepId,
                            lease.units, lease.releaseAfterWait ? 1 : 0});
    }

    @Override public TaskId findSaveResult(String requestKey) {
        try (Cursor cursor = database().query("SELECT taskId FROM flow_editor_saves WHERE requestKey=?", new Object[]{requestKey})) {
            return cursor.moveToFirst() ? TaskId.of(cursor.getString(0)) : null;
        }
    }

    @Override public void recordSaveResult(String requestKey, TaskId taskId) {
        database().execSQL("INSERT INTO flow_editor_saves(requestKey,taskId) VALUES (?,?)", new Object[]{requestKey, taskId.value});
    }

    private SupportSQLiteDatabase database() {
        SupportSQLiteDatabase db = connection.get();
        if (!db.inTransaction()) throw new IllegalStateException("Graph definitions require a consistent Room transaction");
        return db;
    }
}
