package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.SetResult;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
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

/** Materialized steps and atomic set results. */
public final class RoomExecutionStepRepository implements ExecutionStepRepository {
    private final ExecutionStepDao dao;
    private final RoomIdQueries idQueries;
    private final TaskEntityMapper mapper;
    private final TransactionRunner transactions;

    public RoomExecutionStepRepository(AppDatabase database, TransactionRunner transactions) {
        this.dao = database.steps();
        idQueries = new RoomIdQueries(database);
        mapper = new TaskEntityMapper();
        this.transactions = transactions;
    }

    @Override public int nextExecutionPosition(String occurrenceId) {
        return dao.nextExecutionPosition(occurrenceId);
    }

    @Override public void insertOccurrenceSteps(List<OccurrenceStep> steps) {
        transactions.inTransaction(() -> {
            List<OccurrenceStepEntity> entities = new ArrayList<>();
            for (OccurrenceStep step : steps) entities.add(mapper.newOccurrenceStep(step));
            if (!entities.isEmpty()) dao.insertOccurrenceSteps(entities);
            List<RepetitionResultEntity> results = new ArrayList<>();
            for (OccurrenceStep step : steps) {
                if (step.repetitionProgress == null) continue;
                List<SetResult> values = step.repetitionProgress.results;
                for (int index = 0; index < values.size(); index++)
                    results.add(entity(step.id, index, values.get(index)));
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

    @Override public Map<String, List<OccurrenceStep>> carrySources(List<String> ids) {
        List<OccurrenceStepEntity> open = new ArrayList<>();
        Map<String, List<OccurrenceStep>> sources = new LinkedHashMap<>();
        for (var row : idQueries.byId(ids, dao::carrySources)) {
            if (row.step == null) sources.put(row.sourceId, java.util.Collections.emptyList());
            else open.add(row.step);
        }
        sources.putAll(OccurrenceStep.byOccurrence(mapOccurrenceSteps(open)));
        return sources;
    }

    @Override public Map<String, List<OpenStepOrder.Entry>> retainedStepOrders(List<String> ids) {
        Map<String, List<OpenStepOrder.Entry>> result = new LinkedHashMap<>();
        for (var row : idQueries.byId(ids, dao::retainedStepOrders))
            result.computeIfAbsent(row.occurrenceId, ignored -> new ArrayList<>())
                    .add(new OpenStepOrder.Entry(row.id, row.sourceTemplateId, row.position, row.tieOrder));
        return result;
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

    @Override public void updateExecutionProgress(List<OccurrenceStep.ProgressChange> changes) {
        if (changes.isEmpty()) return;
        Map<Boolean, List<String>> flags = new LinkedHashMap<>();
        Map<Integer, List<String>> prefixes = new LinkedHashMap<>();
        List<RepetitionResultEntity> results = new ArrayList<>();
        for (var change : changes) {
            flags.computeIfAbsent(change.done, ignored -> new ArrayList<>()).add(change.stepId);
            prefixes.computeIfAbsent(change.results.size(), ignored -> new ArrayList<>()).add(change.stepId);
            for (int i = 0; i < change.results.size(); i++)
                if (change.changed(i)) results.add(entity(change.stepId, i, change.results.get(i)));
        }
        transactions.inTransaction(() -> {
            // Compare against storage, since a full prefix can mask a stale done flag on read.
            flags.forEach((done, ids) -> RoomIdQueries.write(ids, 2, group -> dao.setDone(group, done)));
            if (!results.isEmpty()) dao.putRepetitionResults(results);
            // Also trim non-contiguous legacy suffixes ignored when restoring a step.
            prefixes.forEach((size, ids) -> RoomIdQueries.write(ids, 1,
                    group -> dao.deleteRepetitionResultsFrom(group, size)));
            return null;
        });
    }

    @Override public void deleteOccurrenceStep(String id) { dao.deleteOccurrenceStep(id); }

    @Override public void updateOccurrenceStepPositions(List<TodayStepPositionUpdate> updates) {
        for (TodayStepPositionUpdate update : updates)
            dao.updateOccurrenceStepPosition(update.stepId, update.position);
    }

    @Override public void compactOccurrenceStepPositions(String occurrenceId) {
        var rows = dao.positions(occurrenceId);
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
        else android.util.Log.w("RoomExecutionStepRepository", "Ignoring non-contiguous result for "
                + row.stepId + " at slot " + row.slotIndex);
    }

    private static SetResult setResult(RepetitionResultEntity value) {
        return SetResult.restore(value.actualRepetitions);
    }

    private static RepetitionResultEntity entity(String stepId, int index, SetResult value) {
        return new RepetitionResultEntity(stepId, index, value.repetitions);
    }
}
