package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.StepEditRepository;

/** Resolves editor identities and checks execution progress inside the edit transaction. */
public final class RoomStepEditRepository implements StepEditRepository {
    private final StepEditDao dao;
    private final TaskEntityMapper mapper = new TaskEntityMapper();

    public RoomStepEditRepository(AppDatabase db) { dao = db.stepEdits(); }

    @Override public StepEditTarget findTarget(String id) {
        var row = dao.editTarget(id);
        if (row == null) return null;
        if (row.source == null || row.recurrence == null) return note(id, row);
        return new EditableStep(row.occurrenceStepId, row.graphStepId, mapper.toDomain(row.source),
                row.selectedText, row.selectedNote, "ONCE".equals(row.recurrence),
                row.started || row.acted || "DONE".equals(row.graphState) || "WAITING_TIME".equals(row.graphState));
    }

    @Override public void apply(StepEditPlan edit) {
        dao.updateTemplate(mapper.toEntity(edit.source));
        if (!edit.changesExecution()) return;
        String graph = edit.target.graphStepId;
        if (graph != null) {
            for (var details : dao.runtimeDetails(graph)) dao.updateOccurrenceDetails(details.apply(edit));
            dao.updateGraphDetails(dao.graphDetails(graph).apply(edit));
        } else if (edit.target.occurrenceStepId != null) {
            dao.updateOccurrenceDetails(dao.occurrenceDetails(edit.target.occurrenceStepId).apply(edit));
        }
    }

    @Override public RemovalTarget removalTarget(String occurrenceStepId) {
        var row = dao.removalTarget(occurrenceStepId);
        return row == null ? null : new RemovalTarget(mapper.toDomain(row.source),
                row.occurrenceId, row.started, row.hasRun);
    }

    @Override public StepNote findNote(String id) {
        var row = dao.editTarget(id);
        return row == null ? null : note(id, row);
    }

    private static StepNote note(String id, StepEditDao.EditRow row) {
        return new StepNote(id, row.selectedText, row.selectedNote);
    }

    @Override public boolean updateNote(String id, String note) {
        var row = dao.editTarget(id);
        if (row == null) return false;
        // A restored occurrence note targets that occurrence alone, even for a graph.
        if (row.occurrenceStepId != null) dao.updateOccurrenceNote(id, note);
        else if (row.graphStepId != null) dao.updateRuntimeOccurrenceNote(id, note);
        if (row.graphStepId != null) dao.updateGraphStepNote(row.graphStepId, note);
        if (row.source != null) dao.updateTemplateNote(row.source.id, note);
        return true;
    }
}
