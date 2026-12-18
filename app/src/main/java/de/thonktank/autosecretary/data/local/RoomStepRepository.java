package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.SetResult;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder;
import de.thonktank.autosecretary.domain.steps.StepPositionCompaction;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.today.TodayStepOrder;
import de.thonktank.autosecretary.domain.today.TodayStepPositionUpdate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Focused Room adapter for reusable and materialized step rows and their atomic set results. */
public final class RoomStepRepository implements StepRepository {
    private final StepDao dao;
    private final RoomIdQueries idQueries;
    private final TaskEntityMapper mapper;
    private final TransactionRunner transactions;

    public RoomStepRepository(AppDatabase database, TransactionRunner transactions) {
        this(database, new TaskEntityMapper(), transactions);
    }

    RoomStepRepository(AppDatabase database, TaskEntityMapper mapper,
                       TransactionRunner transactions) {
        this.dao = database.steps();
        idQueries = new RoomIdQueries(database);
        this.mapper = mapper;
        this.transactions = transactions;
    }

    @Override public de.thonktank.autosecretary.domain.model.StepNote findNote(String stepId) {
        OccurrenceStepEntity step = dao.occurrenceStep(stepId);
        if (step != null) return new de.thonktank.autosecretary.domain.model.StepNote(step.id, step.text, step.note);
        GraphRunStepEntity graph = dao.graphStep(stepId);
        if (graph != null) return new de.thonktank.autosecretary.domain.model.StepNote(graph.id, graph.text, graph.note);
        TaskStepEntity template = dao.template(stepId);
        return template == null ? null : new de.thonktank.autosecretary.domain.model.StepNote(template.id, template.text, template.note);
    }

    @Override public boolean updateNote(String stepId, String note) {
        OccurrenceStepEntity step = dao.occurrenceStep(stepId);
        if (step != null) {
            dao.updateOccurrenceNote(step.id, note);
            if (step.sourceTemplateId != null) dao.updateTemplateNote(step.sourceTemplateId, note);
            if (step.flowRunStepId != null) dao.updateGraphStepNote(step.flowRunStepId, note);
            return true;
        }
        GraphRunStepEntity graph = dao.graphStep(stepId);
        if (graph == null) return dao.updateTemplateNote(stepId, note) == 1;
        dao.updateGraphStepNote(graph.id, note);
        dao.updateRuntimeOccurrenceNote(graph.id, note);
        dao.updateTemplateNote(graph.sourceTemplateId, note);
        return true;
    }

    @Override public void insertTemplates(List<TaskStepTemplate> steps) {
        if (!steps.isEmpty()) dao.insertTemplates(templateEntities(steps));
    }

    @Override public void upsertTemplates(List<TaskStepTemplate> steps) {
        if (!steps.isEmpty()) dao.upsertTemplates(templateEntities(steps));
    }

    private List<TaskStepEntity> templateEntities(List<TaskStepTemplate> steps) {
        List<TaskStepEntity> entities = new ArrayList<>(steps.size());
        for (TaskStepTemplate step : steps) entities.add(mapper.toEntity(step));
        return entities;
    }

    @Override public void updateTemplate(TaskStepTemplate template) {
        dao.updateTemplate(mapper.toEntity(template));
    }

    @Override public void deleteTemplates(TaskId taskId) { dao.deleteTemplates(taskId.value); }

    @Override public void deleteTemplate(String id) { dao.deleteTemplate(id); }

    @Override public List<TaskStepTemplate> templates(TaskId taskId) {
        return mapTemplates(dao.templates(taskId.value));
    }

    @Override public List<TaskStepTemplate> allTemplates() {
        return mapTemplates(dao.allTemplates());
    }

    private List<TaskStepTemplate> mapTemplates(List<TaskStepEntity> entities) {
        List<TaskStepTemplate> result = new ArrayList<>(entities.size());
        for (TaskStepEntity entity : entities) result.add(mapper.toDomain(entity));
        return result;
    }

    @Override public TaskStepTemplate findTemplate(String id) {
        TaskStepEntity entity = dao.template(id);
        return entity == null ? null : mapper.toDomain(entity);
    }

    @Override public List<TaskStepTemplate> templatesFor(List<TaskId> taskIds) {
        if (taskIds.isEmpty()) return new ArrayList<>();
        List<String> values = new ArrayList<>();
        for (TaskId id : taskIds) values.add(id.value);
        return mapTemplates(idQueries.byId(values, dao::templatesFor));
    }

    @Override public void insertOccurrenceSteps(List<OccurrenceStep> steps) {
        transactions.inTransaction(() -> {
            List<OccurrenceStepEntity> entities = new ArrayList<>();
            for (OccurrenceStep step : steps) entities.add(mapper.newOccurrenceStep(step));
            if (!entities.isEmpty()) dao.insertOccurrenceSteps(entities);
            List<RepetitionResultEntity> results = new ArrayList<>();
            for (OccurrenceStep step : steps) {
                List<Integer> values = step.repetitionProgress == null
                        ? java.util.Collections.emptyList()
                        : step.repetitionProgress.repetitions();
                for (int index = 0; index < values.size(); index++)
                    results.add(new RepetitionResultEntity(step.id, index, values.get(index)));
            }
            if (!results.isEmpty()) dao.putRepetitionResults(results);
            return null;
        });
    }

    @Override public boolean hasOpenSteps(String occurrenceId) {
        return dao.hasOpenSteps(occurrenceId);
    }

    @Override public String occurrenceIdForStep(String stepId) {
        return dao.occurrenceIdForStep(stepId);
    }

    @Override public TodayStepOrder stepOrder(String occurrenceId) {
        List<TodayStepOrder.Entry> slots = new ArrayList<>();
        for (var row : dao.stepOrder(occurrenceId))
            slots.add(new TodayStepOrder.Entry(row.id, row.position, row.done));
        return new TodayStepOrder(occurrenceId, slots);
    }

    @Override public List<OccurrenceStep> occurrenceSteps(String occurrenceId) {
        return mapOccurrenceSteps(dao.occurrenceSteps(occurrenceId));
    }

    @Override public List<OccurrenceStep> occurrenceStepsFor(List<String> occurrenceIds) {
        if (occurrenceIds.isEmpty()) return new ArrayList<>();
        return mapOccurrenceSteps(idQueries.byId(occurrenceIds, dao::occurrenceStepsFor));
    }

    @Override public Set<String> openFlowOfferIds(List<String> runtimeStepIds) {
        List<String> open = idQueries.byId(runtimeStepIds, dao::openFlowOfferIds);
        Set<String> unique = new HashSet<>(open);
        if (unique.size() != open.size())
            throw new IllegalStateException("Runtime step has duplicate open execution offers");
        return unique;
    }

    @Override public Map<String, OccurrenceStep> openFlowOffers(List<String> runtimeStepIds) {
        Map<String, OccurrenceStep> offers = new LinkedHashMap<>();
        for (OccurrenceStep step : mapOccurrenceSteps(idQueries.byId(runtimeStepIds, dao::openFlowOffers))) {
            if (offers.put(step.flowRunStepId, step) != null)
                throw new IllegalStateException("Runtime step has duplicate open execution offers");
        }
        return offers;
    }

    @Override public OccurrenceStep findOccurrenceStep(String id) {
        OccurrenceStepEntity entity = dao.occurrenceStep(id);
        return entity == null ? null : mapper.toDomain(entity, results(id));
    }

    @Override public void updateExecutionProgress(OccurrenceStep before, OccurrenceStep step) {
        if (!before.id.equals(step.id) || !before.occurrenceId.equals(step.occurrenceId))
            throw new IllegalArgumentException("Progress cannot change execution identity");
        transactions.inTransaction(() -> {
            dao.updateExecutionProgress(step.id, step.done);
            syncResults(before, step);
            return null;
        });
    }

    @Override public List<OpenStepOrder> openStepOrders(TaskId source, TaskId target) {
        List<StepDao.OrderRow> rows = dao.openStepOrders(source.value, target.value);
        List<OpenStepOrder> orders = new ArrayList<>();
        for (int i = 0; i < rows.size();) {
            StepDao.OrderRow first = rows.get(i);
            List<OpenStepOrder.Entry> entries = new ArrayList<>();
            while (i < rows.size() && first.occurrenceId.equals(rows.get(i).occurrenceId)) {
                StepDao.OrderRow row = rows.get(i++);
                if (row.stepId != null)
                    entries.add(new OpenStepOrder.Entry(row.stepId, row.sourceTemplateId, row.position, row.tieOrder));
            }
            orders.add(new OpenStepOrder(TaskId.of(first.taskId), TaskSlot.fromStorage(first.slot),
                    first.occurrenceId, entries));
        }
        return orders;
    }

    @Override public void relocateOccurrenceStep(String stepId, String occurrenceId, int position) {
        dao.relocateOccurrenceStep(stepId, occurrenceId, position);
    }

    @Override public void deleteOccurrenceStep(String id) { dao.deleteOccurrenceStep(id); }

    @Override public void updateOccurrenceStepPositions(List<TodayStepPositionUpdate> updates) {
        for (TodayStepPositionUpdate update : updates)
            dao.updateOccurrenceStepPosition(update.stepId, update.position);
    }

    @Override public void compactTemplatePositions(TaskId taskId) {
        List<TaskStepEntity> rows = dao.templates(taskId.value);
        for (int index : StepPositionCompaction.changedIndices(rows, row -> row.position))
            dao.updateTemplatePosition(rows.get(index).id, index);
    }

    @Override public void compactOccurrenceStepPositions(String occurrenceId) {
        List<OccurrenceStepEntity> rows = dao.occurrenceSteps(occurrenceId);
        if (rows.stream().anyMatch(row -> row.flowRunStepId != null)) return;
        List<TodayStepPositionUpdate> updates = new ArrayList<>();
        for (int index : StepPositionCompaction.changedIndices(rows, row -> row.position))
            updates.add(new TodayStepPositionUpdate(rows.get(index).id, index));
        updateOccurrenceStepPositions(updates);
    }

    private List<OccurrenceStep> mapOccurrenceSteps(List<OccurrenceStepEntity> entities) {
        if (entities.isEmpty()) return new ArrayList<>();
        List<String> ids = new ArrayList<>();
        Map<String, List<SetResult>> results = new LinkedHashMap<>();
        for (OccurrenceStepEntity entity : entities) {
            ids.add(entity.id);
            results.put(entity.id, new ArrayList<>());
        }
        for (RepetitionResultEntity result : idQueries.byId(ids, dao::repetitionResultsFor)) {
            List<SetResult> values = results.get(result.stepId);
            if (values == null) continue;
            appendResult(values, result);
        }
        List<OccurrenceStep> result = new ArrayList<>();
        for (OccurrenceStepEntity entity : entities)
            result.add(mapper.toDomain(entity, results.get(entity.id)));
        return result;
    }

    private List<SetResult> results(String stepId) {
        List<SetResult> result = new ArrayList<>();
        for (RepetitionResultEntity value : dao.repetitionResults(stepId)) appendResult(result, value);
        return result;
    }

    private static void appendResult(List<SetResult> values, RepetitionResultEntity row) {
        if (row.slotIndex == values.size()) values.add(setResult(row));
        else android.util.Log.w("RoomStepRepository", "Ignoring non-contiguous result for "
                + row.stepId + " at slot " + row.slotIndex);
    }

    private void syncResults(OccurrenceStep before, OccurrenceStep step) {
        List<SetResult> stored = before.repetitionProgress == null
                ? java.util.Collections.emptyList() : before.repetitionProgress.results;
        List<SetResult> desired = step.repetitionProgress == null
                ? java.util.Collections.emptyList() : step.repetitionProgress.results;
        for (int index = 0; index < desired.size(); index++) {
            SetResult value = desired.get(index);
            if (index >= stored.size() || !value.equals(stored.get(index)))
                dao.putRepetitionResult(entity(step.id, index, value));
        }
        // Also remove any non-contiguous suffix ignored when restoring the snapshot.
        dao.deleteRepetitionResultsFrom(step.id, desired.size());
    }

    private static SetResult setResult(RepetitionResultEntity value) {
        return SetResult.restore(value.actualRepetitions);
    }

    private static RepetitionResultEntity entity(String stepId, int index, SetResult value) {
        return new RepetitionResultEntity(stepId, index, value.repetitions);
    }
}
