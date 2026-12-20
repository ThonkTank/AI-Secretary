package de.thonktank.autosecretary.domain.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class OccurrenceStep {
    public final String id;
    public final String occurrenceId;
    public final int position;
    public final String text;
    public final boolean done;
    public final StepPrescription prescription;
    public final String note;
    public final RepetitionProgress repetitionProgress;
    public final String sourceTemplateId;
    /** Frozen runtime identity, distinct from the editable template and the whole chain. */
    public final String flowRunStepId;
    public final String comboOwnerId;
    public final String originOccurrenceId;
    public final CarryForwardReason carryForwardReason;

    private OccurrenceStep(String id, String occurrenceId, int position, String text, boolean done,
                           StepPrescription prescription, String note,
                           List<SetResult> setResults, String sourceTemplateId,
                           String comboOwnerId, String originOccurrenceId,
                           CarryForwardReason carryForwardReason) {
        this(id, occurrenceId, position, text, done, prescription, note, setResults,
                sourceTemplateId, comboOwnerId, originOccurrenceId, carryForwardReason, null);
    }

    private OccurrenceStep(String id, String occurrenceId, int position, String text, boolean done,
                           StepPrescription prescription, String note, List<SetResult> setResults,
                           String sourceTemplateId, String comboOwnerId, String originOccurrenceId,
                           CarryForwardReason carryForwardReason, String flowRunStepId) {
        if (id == null || id.isEmpty() || occurrenceId == null || occurrenceId.isEmpty()
                || setResults == null || comboOwnerId == null)
            throw new IllegalArgumentException(
                    "Occurrence step identity, occurrence and text are required");
        TaskStepDefinition checked = new TaskStepDefinition(id, position, text, 0, 0,
                prescription, note, StepActivationKind.SCHEDULED);
        RepetitionProgress progress = RepetitionProgress.forAmount(
                checked.prescription.amount, setResults, done);
        this.id = id;
        this.occurrenceId = occurrenceId;
        this.position = checked.position;
        this.text = checked.text;
        this.prescription = checked.prescription;
        this.note = checked.note;
        this.repetitionProgress = progress;
        this.done = progress == null ? done : progress.completed();
        this.sourceTemplateId = sourceTemplateId == null || sourceTemplateId.isEmpty()
                ? null : sourceTemplateId;
        if (flowRunStepId != null && (flowRunStepId.trim().isEmpty() || this.sourceTemplateId == null))
            throw new IllegalArgumentException("Runtime step identity needs its frozen source identity");
        this.flowRunStepId = flowRunStepId;
        this.comboOwnerId = comboOwnerId.isEmpty() ? "step:" + id : comboOwnerId;
        this.originOccurrenceId = originOccurrenceId == null || originOccurrenceId.isEmpty()
                ? null : originOccurrenceId;
        this.carryForwardReason = carryForwardReason == null
                ? CarryForwardReason.NONE : carryForwardReason;
    }

    /** Complete persistence/test-fixture boundary. Product creation uses StepSnapshotFactory. */
    public static OccurrenceStep rehydrate(
            String id, String occurrenceId, int position, String text, boolean done,
            StepPrescription prescription, String note, List<SetResult> setResults,
            String sourceTemplateId, String comboOwnerId, String originOccurrenceId,
            CarryForwardReason carryForwardReason) {
        return new OccurrenceStep(id, occurrenceId, position, text, done, prescription, note,
                setResults, sourceTemplateId, comboOwnerId, originOccurrenceId,
                carryForwardReason);
    }

    /** Graph persistence boundary; ordinary occurrences use the overload without a runtime ID. */
    public static OccurrenceStep rehydrate(
            String id, String occurrenceId, int position, String text, boolean done,
            StepPrescription prescription, String note, List<SetResult> setResults,
            String sourceTemplateId, String comboOwnerId, String originOccurrenceId,
            CarryForwardReason carryForwardReason, String flowRunStepId) {
        return new OccurrenceStep(id, occurrenceId, position, text, done, prescription, note,
                setResults, sourceTemplateId, comboOwnerId, originOccurrenceId,
                carryForwardReason, flowRunStepId);
    }

    /** Work eligible for settlement without filling unrecorded slots. */
    public boolean hasPositivePartialResult() {
        return !done && repetitionProgress != null
                && repetitionProgress.results.stream().anyMatch(value -> value.repetitions > 0);
    }

    public OccurrenceStep complete() {
        if (done) return this;
        return repetitionProgress == null
                ? copy(true, Collections.emptyList())
                : withProgress(repetitionProgress.completeWithoutResults());
    }

    public OccurrenceStep reopen() {
        if (!done) return this;
        return repetitionProgress == null
                ? copy(false, Collections.emptyList()) : withProgress(repetitionProgress.reopen());
    }

    /** Retain actual slots and fill the missing suffix in one pass. */
    public OccurrenceStep fillPlannedResults() {
        if (repetitionProgress == null || done)
            throw new IllegalStateException("Step does not accept repetition progress");
        int planned = prescribedRepetitions();
        SetResult value = SetResult.repetitions(planned);
        List<SetResult> filled = new java.util.ArrayList<>(repetitionProgress.results);
        while (filled.size() < repetitionProgress.plannedSlots) filled.add(value);
        return copy(true, filled);
    }

    public Integer prescribedRepetitions() {
        if (prescription.amount instanceof StepAmount.SetsReps sets) return sets.repetitions;
        if (prescription.amount instanceof StepAmount.Repetitions reps) return reps.repetitions;
        return null;
    }

    public OccurrenceStep recordRepetitionResult(int repetitions) {
        return recordSetResult(SetResult.repetitions(repetitions));
    }

    public OccurrenceStep recordSetResult(SetResult result) {
        if (repetitionProgress == null || done)
            throw new IllegalStateException("Step does not accept repetition progress");
        return withProgress(repetitionProgress.record(result));
    }

    public OccurrenceStep correctRepetitionResult(int index, int repetitions) {
        return correctSetResult(index, new SetResult(repetitions));
    }

    public OccurrenceStep correctSetResult(int index, SetResult result) {
        if (repetitionProgress == null)
            throw new IllegalStateException("Step does not accept repetition progress");
        return withProgress(repetitionProgress.correct(index, result));
    }

    private OccurrenceStep copy(boolean completed, List<SetResult> results) {
        return new OccurrenceStep(id, occurrenceId, position, text, completed, prescription,
                note, results, sourceTemplateId, comboOwnerId, originOccurrenceId,
                carryForwardReason, flowRunStepId);
    }

    private OccurrenceStep withProgress(RepetitionProgress progress) {
        return copy(progress.completed(), progress.results);
    }

    public OccurrenceStep withCarryOrigin(String originId, CarryForwardReason reason) {
        return new OccurrenceStep(id, occurrenceId, position, text, done, prescription, note,
                results(), sourceTemplateId, comboOwnerId, originId, reason, flowRunStepId);
    }

    public OccurrenceStep relocate(String targetOccurrenceId, int targetPosition) {
        return new OccurrenceStep(id, targetOccurrenceId, targetPosition, text, done,
                prescription, note, results(), sourceTemplateId, comboOwnerId,
                originOccurrenceId, carryForwardReason, flowRunStepId);
    }

    /** Only the completion flag and confirmed prefix can cross the progress write boundary. */
    public static final class ProgressChange {
        public final String stepId;
        public final boolean done;
        public final List<SetResult> results;
        private final List<SetResult> previous;

        public ProgressChange(OccurrenceStep before, OccurrenceStep after) {
            if (!before.id.equals(after.id) || !before.occurrenceId.equals(after.occurrenceId))
                throw new IllegalArgumentException("Progress cannot change execution identity");
            stepId = after.id;
            done = after.done;
            results = after.results();
            previous = before.results();
        }

        public boolean changed(int index) {
            return index >= previous.size() || !previous.get(index).equals(results.get(index));
        }

        public OccurrenceStep applyTo(OccurrenceStep stored) {
            if (!stepId.equals(stored.id)) throw new IllegalArgumentException("Wrong step");
            return stored.copy(done, results);
        }
    }

    private List<SetResult> results() {
        return repetitionProgress == null ? Collections.emptyList()
                : repetitionProgress.results;
    }

    /** Preserve repository order within each execution. */
    public static Map<String, List<OccurrenceStep>> byOccurrence(List<OccurrenceStep> rows) {
        Map<String, List<OccurrenceStep>> result = new HashMap<>();
        for (OccurrenceStep row : rows)
            result.computeIfAbsent(row.occurrenceId, ignored -> new ArrayList<>()).add(row);
        return result;
    }
}
