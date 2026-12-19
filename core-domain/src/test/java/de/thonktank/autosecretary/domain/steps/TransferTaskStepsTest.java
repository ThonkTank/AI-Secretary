package de.thonktank.autosecretary.domain.steps;

import static org.junit.Assert.assertEquals;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.StepRewardTransfer;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public final class TransferTaskStepsTest {
    @Test public void focusedDoubleExposesOnlyTheStepOrganizationPort() {
        StepDouble store = new StepDouble();
        Task source = task("source");
        Task target = task("target");
        store.tasks.put(source.id, source);
        store.tasks.put(target.id, target);
        store.templates.put("step", de.thonktank.autosecretary.testing.StepTestFixtures.template("step", source.id, 0,
                "Schritt", 0, StepAmount.none(), ""));

        StepTransferResult result = new TransferTaskSteps(store.catalog, store.steps, store,
                store.transactions).execute(new StepMoveRequest(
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

    private static TaskStepTemplate template(Task task, String id, int position) {
        return de.thonktank.autosecretary.testing.StepTestFixtures.template(id, task.id, position,
                id, 0, StepAmount.none(), "");
    }

    private static Task task(String id) {
        return Task.restore(TaskId.of(id), id, Recurrence.DAILY, 1, 0,
                false, "", false, false, LocalDate.of(2026, 8, 21), null, null,
                LocalDate.of(2026, 8, 21), 1_024, false, null, TaskBoundKind.FOREVER,
                null, null, null,
                null, "");
    }

    private static final class StepDouble implements StepRewardTransfer {
        final CatalogRepository catalog = adapter(CatalogRepository.class);
        final StepRepository steps = adapter(StepRepository.class);
        final TransactionRunner transactions = adapter(TransactionRunner.class);
        final Map<TaskId, Task> tasks = new LinkedHashMap<>();
        final Map<String, TaskStepTemplate> templates = new LinkedHashMap<>();
        TaskId accountTarget;

        private <T> T adapter(Class<T> port) {
            return port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[]{port},
                    (proxy, method, arguments) -> invoke(port, method, arguments)));
        }

        private Object invoke(Class<?> port, Method method, Object[] arguments) throws Throwable {
            try {
                return getClass().getMethod(method.getName(), method.getParameterTypes())
                        .invoke(this, arguments);
            } catch (NoSuchMethodException missing) {
                throw new AssertionError("Unexpected " + port.getSimpleName() + " call: "
                        + method.getName());
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        }

        public <T> T inTransaction(TransactionRunner.Transaction<T> operation) {
            return operation.execute();
        }
        public Task findTask(TaskId id) { return tasks.get(id); }
        public TaskStepTemplate findTemplate(String id) { return templates.get(id); }
        public List<TaskStepTemplate> templatesFor(List<TaskId> ids) {
            List<TaskStepTemplate> result = new ArrayList<>();
            for (TaskStepTemplate value : templates.values())
                if (ids.contains(value.taskId)) result.add(value);
            result.sort((left, right) -> Integer.compare(left.position, right.position));
            return result;
        }
        public void updateTemplates(List<TaskStepTemplate> values) {
            for (var value : values) templates.put(value.id, value);
        }
        public List<OpenStepOrder> openStepOrders(TaskId source, TaskId target) { return List.of(); }
        @Override public void moveStepAccount(String templateId, TaskId target) {
            assertEquals("step", templateId);
            accountTarget = target;
        }
        @Override public void assignRewardBookings(String stepId, String occurrenceId) {
            throw new AssertionError("A definition-only move cannot transfer execution bookings");
        }
    }
}
