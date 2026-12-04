package de.thonktank.autosecretary.presentation.management;

import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskPriority;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepId;
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest;
import de.thonktank.autosecretary.domain.steps.StepMoveRequest;
import de.thonktank.autosecretary.domain.steps.StepSwapRequest;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Closed input boundary for every management-screen interaction. */
public abstract class TaskManagementAction {
    private TaskManagementAction() { }

    public static final class QueryChanged extends TaskManagementAction {
        public final String value;
        private QueryChanged(String value) { this.value = value == null ? "" : value; }
    }
    public static final class StatusChanged extends TaskManagementAction {
        public final TaskListFilter.Status value;
        private StatusChanged(TaskListFilter.Status value) { this.value = required(value); }
    }
    public static final class SlotsChanged extends TaskManagementAction {
        public final Set<TaskSlot> value;
        private SlotsChanged(Set<TaskSlot> value) { this.value = immutableEnums(value); }
    }
    public static final class RecurrencesChanged extends TaskManagementAction {
        public final Set<Recurrence> value;
        private RecurrencesChanged(Set<Recurrence> value) {
            this.value = immutableEnums(value);
        }
    }
    public static final class WeekdayChanged extends TaskManagementAction {
        public final int value;
        private WeekdayChanged(int value) { this.value = value; }
    }
    public static final class ModeChanged extends TaskManagementAction {
        public final TaskManagementUiState.Mode value;
        private ModeChanged(TaskManagementUiState.Mode value) { this.value = required(value); }
    }
    public static final class ResetFilters extends TaskManagementAction {
        private ResetFilters() { }
    }
    public static final class CardToggled extends TaskManagementAction {
        public final String cardKey;
        private CardToggled(String cardKey) { this.cardKey = requiredText(cardKey); }
    }
    public static final class ReorderPriority extends TaskManagementAction {
        public final TaskId source, target;
        public final boolean after;

        public ReorderPriority(TaskId source, TaskId target, boolean after) {
            this.source = required(source);
            this.target = required(target);
            this.after = after;
        }
    }
    public static final class SetPriority extends TaskManagementAction {
        public final TaskId taskId;
        public final TaskPriority priority;
        public SetPriority(TaskId taskId, TaskPriority priority) {
            this.taskId = required(taskId);
            this.priority = required(priority);
        }
    }
    public static final class EditTask extends TaskManagementAction {
        public final TaskId taskId;
        private EditTask(TaskId taskId) { this.taskId = required(taskId); }
    }
    public static final class EditStep extends TaskManagementAction {
        public final TaskId taskId;
        public final TaskStepId stepId;
        private EditStep(TaskId taskId, TaskStepId stepId) {
            this.taskId = required(taskId);
            this.stepId = required(stepId);
        }
    }
    public static final class AddStep extends TaskManagementAction {
        public final TaskId taskId;
        private AddStep(TaskId taskId) { this.taskId = required(taskId); }
    }
    public static final class DeleteRequested extends TaskManagementAction {
        public final TaskId taskId;
        public final String title;
        private DeleteRequested(TaskId taskId, String title) {
            this.taskId = required(taskId);
            this.title = requiredText(title);
        }
    }
    public static final class RequestAcknowledged extends TaskManagementAction {
        public final String requestId;
        private RequestAcknowledged(String requestId) {
            this.requestId = requiredText(requestId);
        }
    }
    public static final class DeleteConfirmed extends TaskManagementAction {
        public final String requestId;
        private DeleteConfirmed(String requestId) { this.requestId = requiredText(requestId); }
    }
    public static final class ScheduleMoved extends TaskManagementAction {
        public final ScheduleMoveRequest request;
        private ScheduleMoved(ScheduleMoveRequest request) { this.request = required(request); }
    }
    public static final class StepMoved extends TaskManagementAction {
        public final StepMoveRequest request;
        private StepMoved(StepMoveRequest request) { this.request = required(request); }
    }
    public static final class StepsSwapped extends TaskManagementAction {
        public final StepSwapRequest request;
        private StepsSwapped(StepSwapRequest request) { this.request = required(request); }
    }

    public static TaskManagementAction queryChanged(String value) { return new QueryChanged(value); }
    public static TaskManagementAction statusChanged(TaskListFilter.Status value) {
        return new StatusChanged(value);
    }
    public static TaskManagementAction slotsChanged(Set<TaskSlot> value) {
        return new SlotsChanged(value);
    }
    public static TaskManagementAction recurrencesChanged(Set<Recurrence> value) {
        return new RecurrencesChanged(value);
    }
    public static TaskManagementAction weekdayChanged(int value) { return new WeekdayChanged(value); }
    public static TaskManagementAction modeChanged(TaskManagementUiState.Mode value) {
        return new ModeChanged(value);
    }
    public static TaskManagementAction resetFilters() { return new ResetFilters(); }
    public static TaskManagementAction cardToggled(String cardKey) { return new CardToggled(cardKey); }
    public static TaskManagementAction editTask(TaskId taskId) { return new EditTask(taskId); }
    public static TaskManagementAction editStep(TaskId taskId, TaskStepId stepId) {
        return new EditStep(taskId, stepId);
    }
    public static TaskManagementAction addStep(TaskId taskId) { return new AddStep(taskId); }
    public static TaskManagementAction deleteRequested(TaskId taskId, String title) {
        return new DeleteRequested(taskId, title);
    }
    public static TaskManagementAction acknowledgeRequest(String requestId) {
        return new RequestAcknowledged(requestId);
    }
    public static TaskManagementAction confirmDelete(String requestId) {
        return new DeleteConfirmed(requestId);
    }
    public static TaskManagementAction scheduleMoved(ScheduleMoveRequest request) {
        return new ScheduleMoved(request);
    }
    public static TaskManagementAction stepMoved(StepMoveRequest request) {
        return new StepMoved(request);
    }
    public static TaskManagementAction stepsSwapped(StepSwapRequest request) {
        return new StepsSwapped(request);
    }

    private static String requiredText(String value) {
        if (value == null || value.isEmpty()) throw new IllegalArgumentException("Text is required");
        return value;
    }

    private static <T> T required(T value) {
        if (value == null) throw new IllegalArgumentException("Action value is required");
        return value;
    }

    private static <E extends Enum<E>> Set<E> immutableEnums(Set<E> value) {
        required(value);
        if (value.isEmpty()) return Collections.emptySet();
        return Collections.unmodifiableSet(EnumSet.copyOf(value));
    }
}
