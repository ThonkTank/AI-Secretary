package de.thonktank.autosecretary;

import androidx.annotation.Nullable;
import java.time.LocalDate;
import java.time.DayOfWeek;
import java.util.Objects;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskEditConflict;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.editor.EditorStepChange;

/** User intentions. Rendered snapshots never cross the editor's input boundary. */
public abstract class TaskEditorAction {
    private TaskEditorAction() { }

    public static final class Open extends TaskEditorAction {
        @Nullable public final String taskId;
        @Nullable public final String stepId;
        public final boolean addStep;
        private Open(@Nullable String taskId, @Nullable String stepId, boolean addStep) {
            this.taskId = taskId; this.stepId = stepId; this.addStep = addStep;
        }
    }

    /** A binding survives renders, but cannot address a later opening of the editor. */
    public static final class Input extends TaskEditorAction {
        public final long generation;
        public final TaskEditorAction event;
        private Input(long generation, TaskEditorAction event) {
            this.generation = generation;
            this.event = Objects.requireNonNull(event, "event");
            if (event instanceof Input || event instanceof Open || event instanceof RequestAcknowledged)
                throw new IllegalArgumentException("Only editor interactions can be session-bound");
        }
    }

    public static final class RequestAcknowledged extends TaskEditorAction {
        public final String requestId;
        private RequestAcknowledged(String requestId) { this.requestId = requiredText(requestId); }
    }

    public enum Intent {
        CUSTOM_DURATION, ADD_STEP, BEGIN_BATCH, UNDO, ADVANCE, BACK, PREVIOUS, APPLY_STEP_DETAIL,
        REQUEST_CLOSE, REQUEST_DELETE, CANCEL_PROMPT, CLOSE_CONFLICT, SAVE
    }
    public static final class Command extends TaskEditorAction {
        public final Intent intent;
        private Command(Intent intent) { this.intent = intent; }
    }

    /** A retained confirmation cannot acquire the meaning of a different current prompt. */
    public static final class Confirmation extends TaskEditorAction {
        public final EditorUiState.Prompt expected;
        private Confirmation(EditorUiState.Prompt expected) {
            this.expected = Objects.requireNonNull(expected, "expected prompt");
            if (expected == EditorUiState.Prompt.NONE)
                throw new IllegalArgumentException("An explicit prompt is required");
        }
    }

    public static final class Title extends TaskEditorAction {
        public final String value;
        private Title(String value) { this.value = value == null ? "" : value; }
    }

    public static final class Note extends TaskEditorAction {
        public final String value;
        private Note(String value) { this.value = value == null ? "" : value; }
    }

    public static final class Duration extends TaskEditorAction {
        @Nullable public final Integer value;
        private Duration(@Nullable Integer value) { this.value = value; }
    }

    public static final class RecurrenceSelected extends TaskEditorAction {
        public final Recurrence value;
        private RecurrenceSelected(Recurrence value) { this.value = Objects.requireNonNull(value); }
    }

    public static final class IntervalChanged extends TaskEditorAction {
        public final int value;
        private IntervalChanged(int value) { this.value = value; }
    }

    public static final class TimeToggled extends TaskEditorAction {
        public final TimeOfDay value;
        private TimeToggled(TimeOfDay value) { this.value = Objects.requireNonNull(value); }
    }

    public static final class DeadlineSelected extends TaskEditorAction {
        @Nullable public final LocalDate value;
        private DeadlineSelected(@Nullable LocalDate value) { this.value = value; }
    }

    public static final class BoundKindSelected extends TaskEditorAction {
        public final TaskBoundKind value;
        private BoundKindSelected(TaskBoundKind value) { this.value = Objects.requireNonNull(value); }
    }

    public static final class BoundDateChanged extends TaskEditorAction {
        public final LocalDate value;
        private BoundDateChanged(LocalDate value) { this.value = Objects.requireNonNull(value); }
    }

    public static final class BoundWeeksChanged extends TaskEditorAction {
        @Nullable public final Integer value;
        private BoundWeeksChanged(@Nullable Integer value) { this.value = value; }
    }

    public static final class BoundCountChanged extends TaskEditorAction {
        @Nullable public final Integer value;
        private BoundCountChanged(@Nullable Integer value) { this.value = value; }
    }

    public static final class MissedOccurrencesChanged extends TaskEditorAction {
        public final MissedOccurrenceMode value;
        private MissedOccurrencesChanged(MissedOccurrenceMode value) { this.value = Objects.requireNonNull(value); }
    }

    public static final class WeekdayToggled extends TaskEditorAction {
        public final int bit;
        private WeekdayToggled(int bit) {
            if (bit <= 0 || (bit & ~0x7f) != 0 || Integer.bitCount(bit) != 1)
                throw new IllegalArgumentException("One weekday bit is required");
            this.bit = bit;
        }
    }
    public static final class StepChanged extends TaskEditorAction {
        public final String stepId;
        public final EditorStepChange change;
        private StepChanged(String stepId, EditorStepChange change) {
            this.stepId = requiredText(stepId); this.change = Objects.requireNonNull(change);
        }
    }
    /** A null source toggles the target. A drag moves one assignment atomically. */
    public static final class StepDay extends TaskEditorAction {
        public final String stepId;
        @Nullable public final DayOfWeek source;
        public final DayOfWeek target;
        private StepDay(String stepId, DayOfWeek source, DayOfWeek target) {
            this.stepId = requiredText(stepId);
            this.source = source;
            this.target = Objects.requireNonNull(target);
        }
    }
    public static final class StepMoved extends TaskEditorAction {
        public final String stepId;
        public final String anchorId;
        public final boolean after;
        private StepMoved(String stepId, String anchorId, boolean after) {
            this.stepId = requiredText(stepId); this.anchorId = requiredText(anchorId); this.after = after;
        }
    }
    public static final class StepExpanded extends TaskEditorAction {
        @Nullable public final String stepId;
        private StepExpanded(@Nullable String stepId) { this.stepId = stepId; }
    }
    public static final class StepRemoved extends TaskEditorAction {
        public final String stepId;
        private StepRemoved(String stepId) { this.stepId = requiredText(stepId); }
    }
    public static final class Navigate extends TaskEditorAction {
        public final EditorUiState.Page page;
        public final boolean returnToSummary;
        private Navigate(EditorUiState.Page page, boolean returnToSummary) {
            this.page = Objects.requireNonNull(page); this.returnToSummary = returnToSummary;
        }
    }
    public static final class ConflictChoice extends TaskEditorAction {
        public final TaskEditConflict.Field field;
        public final boolean mine;
        private ConflictChoice(TaskEditConflict.Field field, boolean mine) {
            this.field = Objects.requireNonNull(field); this.mine = mine;
        }
    }

    public static TaskEditorAction openNew() { return new Open(null, null, false); }
    public static TaskEditorAction open(String taskId) { return new Open(requiredText(taskId), null, false); }
    public static TaskEditorAction open(String taskId, @Nullable String stepId, boolean addStep) {
        return new Open(requiredText(taskId), stepId, addStep);
    }
    public static TaskEditorAction input(long generation, TaskEditorAction event) { return new Input(generation, event); }
    public static TaskEditorAction acknowledgeRequest(String requestId) { return new RequestAcknowledged(requestId); }
    public static TaskEditorAction title(String value) { return new Title(value); }
    public static TaskEditorAction note(String value) { return new Note(value); }
    public static TaskEditorAction duration(@Nullable Integer value) { return new Duration(value); }
    public static TaskEditorAction recurrence(Recurrence value) { return new RecurrenceSelected(value); }
    public static TaskEditorAction interval(int value) { return new IntervalChanged(value); }
    public static TaskEditorAction toggleTime(TimeOfDay value) { return new TimeToggled(value); }
    public static TaskEditorAction deadline(@Nullable LocalDate value) { return new DeadlineSelected(value); }
    public static TaskEditorAction boundKind(TaskBoundKind value) { return new BoundKindSelected(value); }
    public static TaskEditorAction boundDate(LocalDate value) { return new BoundDateChanged(value); }
    public static TaskEditorAction boundWeeks(@Nullable Integer value) { return new BoundWeeksChanged(value); }
    public static TaskEditorAction boundCount(@Nullable Integer value) { return new BoundCountChanged(value); }
    public static TaskEditorAction missedOccurrences(MissedOccurrenceMode value) { return new MissedOccurrencesChanged(value); }
    public static TaskEditorAction toggleWeekday(int bit) { return new WeekdayToggled(bit); }
    public static TaskEditorAction changeStep(String id, EditorStepChange change) { return new StepChanged(id, change); }
    public static TaskEditorAction moveStep(String id, String anchorId, boolean after) { return new StepMoved(id, anchorId, after); }
    public static TaskEditorAction expandStep(@Nullable String id) { return new StepExpanded(id); }
    public static TaskEditorAction removeStep(String id) { return new StepRemoved(id); }
    public static TaskEditorAction navigate(EditorUiState.Page page, boolean returnToSummary) { return new Navigate(page, returnToSummary); }
    public static TaskEditorAction chooseConflict(TaskEditConflict.Field field, boolean mine) { return new ConflictChoice(field, mine); }
    public static TaskEditorAction customDuration() { return new Command(Intent.CUSTOM_DURATION); }
    public static TaskEditorAction addStep() { return new Command(Intent.ADD_STEP); }
    public static TaskEditorAction beginBatch() { return new Command(Intent.BEGIN_BATCH); }
    public static TaskEditorAction undo() { return new Command(Intent.UNDO); }
    public static TaskEditorAction stepDay(String id, @Nullable DayOfWeek source, DayOfWeek target) {
        return new StepDay(id, source, target);
    }
    public static TaskEditorAction advance() { return new Command(Intent.ADVANCE); }
    public static TaskEditorAction back() { return new Command(Intent.BACK); }
    public static TaskEditorAction previous() { return new Command(Intent.PREVIOUS); }
    public static TaskEditorAction applyStepDetail() { return new Command(Intent.APPLY_STEP_DETAIL); }
    public static TaskEditorAction requestClose() { return new Command(Intent.REQUEST_CLOSE); }
    public static TaskEditorAction requestDelete() { return new Command(Intent.REQUEST_DELETE); }
    public static TaskEditorAction cancelPrompt() { return new Command(Intent.CANCEL_PROMPT); }
    public static TaskEditorAction confirmPrompt(EditorUiState.Prompt expected) { return new Confirmation(expected); }
    public static TaskEditorAction closeConflict() { return new Command(Intent.CLOSE_CONFLICT); }
    public static TaskEditorAction save() { return new Command(Intent.SAVE); }

    private static String requiredText(String value) {
        if (value == null || value.isEmpty()) throw new IllegalArgumentException("Text is required");
        return value;
    }
}
