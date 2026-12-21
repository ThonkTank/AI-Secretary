package de.thonktank.autosecretary.domain.steps;

import static org.junit.Assert.assertEquals;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepId;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.repository.StepTransferRepository;
import de.thonktank.autosecretary.domain.repository.StepRewardTransfer;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class TransferTaskStepsTest {
    @Test public void focusedDoubleExposesOnlyTheStepOrganizationPort() {
        StepDouble store = new StepDouble();
        Task source = task("source");
        Task target = task("target");
        store.tasks.put(source.id, source);
        store.tasks.put(target.id, target);
        store.templates.put("step", template(source, "step", 0));

        StepTransferResult result = new TransferTaskSteps(store.tasks::get, store, store, store).execute(new StepMoveRequest(
                TaskStepId.of("step"), target.id, Optional.empty()));

        assertEquals(StepTransferResult.DEFINITION_ONLY_FOR_FUTURE, result);
        assertEquals(target.id, store.accountTarget);
        assertEquals(target.id, store.templates.get("step").taskId);
    }

    @Test public void localMoveChangesOnlyTheDisplacedRangeAndDoesNotInventExecutionChanges() {
        Task source = task("source");
        var a = template(source, "a", 0);
        var b = template(source, "b", 1);
        var c = template(source, "c", 2);
        var d = template(source, "d", 3);
        var definitions = List.of(a, b, c, d);
        var plan = StepTransferPlan.prepare(source, source, b, d, false, definitions, List.of());
        assertEquals(StepTransferResult.DEFINITION_ONLY_FOR_FUTURE, plan.result);
        assertEquals(2, plan.templates.size());
        assertEquals("c", plan.templates.get(0).id);
        assertEquals(1, plan.templates.get(0).position);
        assertEquals("b", plan.templates.get(1).id);
        assertEquals(2, plan.templates.get(1).position);

        var unchanged = StepTransferPlan.prepare(source, source, b, c, false, definitions, List.of());
        assertEquals(StepTransferResult.UNCHANGED, unchanged.result);
        assertEquals(List.of(), unchanged.templates);
    }

    @Test public void conflictInAnotherSlotDiscardsTheEntirePlan() {
        Task source = task("source");
        Task target = task("target");
        var first = template(source, "a", 0);
        var orders = List.of(
                new OpenStepOrder(source.id, TaskSlot.MORNING, "morning", List.of(
                        new OpenStepOrder.Entry("one", "a", 0, 1))),
                new OpenStepOrder(target.id, TaskSlot.MORNING, "empty", List.of()),
                new OpenStepOrder(source.id, TaskSlot.EVENING, "evening", List.of()),
                new OpenStepOrder(target.id, TaskSlot.EVENING, "occupied", List.of(
                        new OpenStepOrder.Entry("two", "a", 0, 2))));
        var plan = StepTransferPlan.prepare(source, target, first, null, false, List.of(first), orders);
        assertEquals(StepTransferResult.REJECTED_OCCUPIED_TARGET, plan.result);
        assertEquals(List.of(), plan.templates);
        assertEquals(List.of(), plan.positions);
    }

    private static TemplatePlacement template(Task task, String id, int position) {
        return new TemplatePlacement(id, task.id, position, 0, 0);
    }

    private static Task task(String id) {
        return Task.restore(TaskId.of(id), id, Recurrence.DAILY, 1, 0,
                false, "", false, false, LocalDate.of(2026, 8, 21), null, null,
                LocalDate.of(2026, 8, 21), 1_024, false, null, TaskBoundKind.FOREVER,
                null, null, null,
                null, "");
    }

    private static final class StepDouble implements StepTransferRepository, StepRewardTransfer, TransactionRunner {
        final Map<TaskId, Task> tasks = new LinkedHashMap<>();
        final Map<String, TemplatePlacement> templates = new LinkedHashMap<>();
        TaskId accountTarget;

        @Override public <T> T inTransaction(TransactionRunner.Transaction<T> operation) {
            return operation.execute();
        }
        @Override public TemplatePlacement placement(String id) { return templates.get(id); }
        @Override public List<TemplatePlacement> placements(TaskId source, TaskId target) {
            List<TemplatePlacement> result = new ArrayList<>();
            for (TemplatePlacement value : templates.values())
                if (source.equals(value.taskId) || target.equals(value.taskId)) result.add(value);
            result.sort((left, right) -> Integer.compare(left.position, right.position));
            return result;
        }
        @Override public void placeTemplate(TemplatePlacement value) {
            templates.put(value.id, value);
        }
        @Override public List<OpenStepOrder> openStepOrders(TaskId source, TaskId target) { return List.of(); }
        @Override public void relocateOccurrenceStep(String stepId, String occurrenceId, int position) {
            throw new AssertionError("A definition-only move cannot transfer executions");
        }
        @Override public void moveStepAccount(String templateId, TaskId target) {
            assertEquals("step", templateId);
            accountTarget = target;
        }
        @Override public void assignRewardBookings(String stepId, String occurrenceId) {
            throw new AssertionError("A definition-only move cannot transfer execution bookings");
        }
    }
}
