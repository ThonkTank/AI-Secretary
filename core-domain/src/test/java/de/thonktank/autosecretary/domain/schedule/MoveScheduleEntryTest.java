package de.thonktank.autosecretary.domain.schedule;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceKind;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.ScheduleEntryId;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSchedule;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.repository.DefinitionCatalog;
import de.thonktank.autosecretary.domain.repository.ScheduleCatalog;
import de.thonktank.autosecretary.domain.repository.ScheduleExecutions;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public final class MoveScheduleEntryTest {
    @Test public void reorderReadsAndNormalizesOnlySourceAndTargetSlots() {
        ScheduleDouble store = new ScheduleDouble();
        Task morningTask = task("morning");
        Task eveningTask = task("evening");
        Task untouched = task("midday");
        store.add(morningTask, new TaskScheduleEntry("m", morningTask.id,
                TaskSlot.MORNING, 1_024));
        store.add(eveningTask, new TaskScheduleEntry("e", eveningTask.id,
                TaskSlot.EVENING, 1_024));
        store.add(untouched, new TaskScheduleEntry("u", untouched.id,
                TaskSlot.MIDDAY, 7_168));
        store.add(open("mo", morningTask.id, TaskSlot.MORNING, 9));
        store.add(open("eo", eveningTask.id, TaskSlot.EVENING, 8));
        store.add(open("older", TaskId.of("no-placement"), TaskSlot.EVENING, 1));
        store.add(open("uo", untouched.id, TaskSlot.MIDDAY, 77));

        ScheduleMoveResult result = new MoveScheduleEntry(store.catalog, store.today,
                store.transactions).execute(
                new ScheduleMoveRequest(ScheduleEntryId.of("m"), TaskSlot.EVENING,
                        Optional.empty()));

        assertEquals(ScheduleMoveResult.MOVED, result);
        assertEquals(EnumSet.of(TaskSlot.MORNING, TaskSlot.EVENING), store.readSlots);
        assertFalse(store.readSlots.contains(TaskSlot.MIDDAY));
        assertEquals(1, store.occurrences.get("eo").sortOrder);
        assertEquals(2, store.occurrences.get("mo").sortOrder);
        assertEquals(3, store.occurrences.get("older").sortOrder);
        assertEquals(77, store.occurrences.get("uo").sortOrder);
        assertEquals(TaskSlot.MIDDAY, store.schedule.get("u").slot);
    }

    @Test public void droppingOneSlotNeedsNoSlotScanOrRewriteOfTheRetainedPlacement() {
        ScheduleDouble store = new ScheduleDouble();
        Task routine = task("routine");
        var retained = new TaskScheduleEntry("m", routine.id, TaskSlot.MORNING, 17);
        store.add(routine, retained);
        store.add(routine, new TaskScheduleEntry("e", routine.id, TaskSlot.EVENING, 1_024));
        store.transactions.inTransaction(() -> {
            var current = new TaskSchedule(store.catalog.scheduleEntries(routine.id));
            new DefinitionOrder(store.definitions, () -> "unused")
                    .sync(routine.id, current.placements(routine.id), TaskDefinition.basic("routine", TaskSlot.MORNING,
                            Recurrence.DAILY, 1, 0, List.of()));
            return null;
        });
        assertTrue(store.readSlots.isEmpty());
        assertTrue(store.written.isEmpty());
        assertEquals(Map.of("m", retained), store.schedule);
    }

    @Test public void todayResolvesTheSourceInsideTheMoveAndPersistsEvenAnUnchangedRankAcrossSlots() {
        ScheduleDouble store = new ScheduleDouble();
        Task routine = task("routine");
        store.add(routine, new TaskScheduleEntry("e", routine.id, TaskSlot.EVENING, 1_024));
        store.add(routine, new TaskScheduleEntry("m", routine.id, TaskSlot.MORNING, 1_024));
        MoveScheduleEntry move = new MoveScheduleEntry(store.catalog, store.today, store.transactions);

        assertEquals(ScheduleMoveResult.MOVED, move.moveToEnd(routine.id, null, TaskSlot.MIDDAY));
        assertEquals(TaskSlot.MIDDAY, store.schedule.get("m").slot);
        assertEquals(List.of("m"), store.written);
        assertEquals(ScheduleMoveResult.NOT_FOUND,
                move.moveToEnd(routine.id, TaskSlot.MORNING, TaskSlot.LATER));
        assertEquals(List.of("m"), store.written);
    }

    @Test public void adjacentMoveWritesOnlyChangedRanksAndReplayStillReconcilesOpenRows() {
        ScheduleDouble store = new ScheduleDouble();
        for (int i = 1; i <= 100; i++) {
            Task task = task("task" + i);
            store.add(task, new TaskScheduleEntry("p" + i, task.id, TaskSlot.MORNING, i * 1_024L));
        }
        var move = new MoveScheduleEntry(store.catalog, store.today, store.transactions);
        var request = new ScheduleMoveRequest(ScheduleEntryId.of("p52"), TaskSlot.MORNING,
                Optional.of(ScheduleEntryId.of("p51")));
        assertEquals(ScheduleMoveResult.MOVED, move.execute(request));
        assertEquals(List.of("p52", "p51"), store.written);
        store.written.clear();
        store.add(open("open", TaskId.of("task52"), TaskSlot.MORNING, 99));
        assertEquals(ScheduleMoveResult.MOVED, move.execute(request));
        assertTrue(store.written.isEmpty());
        assertEquals(51, store.occurrences.get("open").sortOrder);
    }

    private static Task task(String id) {
        return Task.restore(TaskId.of(id), id, Recurrence.DAILY, 1, 0,
                false, "", false, false, LocalDate.of(2026, 8, 21), null, null,
                LocalDate.of(2026, 8, 21), 1_024, false, null, TaskBoundKind.FOREVER,
                null, null, null,
                null, "");
    }

    private static Occurrence open(String id, TaskId task, TaskSlot slot, int order) {
        return new Occurrence(id, task, LocalDate.of(2026, 8, 21), slot,
                OccurrenceState.OPEN, order, null, OccurrenceKind.SCHEDULED);
    }

    /** Focused double: it cannot accidentally provide catalog, template, reward or global reads. */
    private static final class ScheduleDouble {
        final ScheduleCatalog catalog = adapter(ScheduleCatalog.class);
        final DefinitionCatalog definitions = adapter(DefinitionCatalog.class);
        final ScheduleExecutions today = adapter(ScheduleExecutions.class);
        final TransactionRunner transactions = adapter(TransactionRunner.class);
        final Map<TaskId, Task> tasks = new LinkedHashMap<>();
        final Map<String, TaskScheduleEntry> schedule = new LinkedHashMap<>();
        final Map<String, Occurrence> occurrences = new LinkedHashMap<>();
        boolean inTransaction;
        final List<String> written = new ArrayList<>();
        final Set<TaskSlot> readSlots = EnumSet.noneOf(TaskSlot.class);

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

        void add(Task task, TaskScheduleEntry entry) {
            tasks.put(task.id, task);
            schedule.put(entry.id, entry);
        }
        void add(Occurrence value) { occurrences.put(value.id, value); }

        public <T> T inTransaction(TransactionRunner.Transaction<T> operation) {
            assertFalse(inTransaction);
            inTransaction = true;
            try {
                return operation.execute();
            } finally {
                inTransaction = false;
            }
        }
        public Task findTask(TaskId id) { return tasks.get(id); }
        public TaskScheduleEntry findScheduleEntry(String id) {
            return schedule.get(id);
        }
        public List<TaskScheduleEntry> scheduleEntries() {
            throw new AssertionError("Scheduling mutations must not perform a global read");
        }
        public List<TaskScheduleEntry> scheduleEntries(TaskId taskId) {
            assertTrue("Source selection must share the move transaction", inTransaction);
            List<TaskScheduleEntry> result = new ArrayList<>();
            for (TaskScheduleEntry value : schedule.values())
                if (value.taskId.equals(taskId)) result.add(value);
            return result;
        }
        public List<TaskScheduleEntry> scheduleEntries(TaskSlot slot) {
            readSlots.add(slot);
            List<TaskScheduleEntry> result = new ArrayList<>();
            for (TaskScheduleEntry value : schedule.values())
                if (value.slot == slot) result.add(value);
            return result;
        }
        public void moveScheduleEntries(List<TaskScheduleEntry> entries) {
            assertTrue(inTransaction);
            for (TaskScheduleEntry value : entries) {
                written.add(value.id);
                schedule.put(value.id, value);
            }
        }
        public void deleteScheduleEntry(String id) { schedule.remove(id); }
        public ScheduleExecutions.MoveSource moveSource(TaskId task, TaskSlot from, TaskSlot to) {
            assertTrue(inTransaction);
            var open = occurrences.values().stream().filter(row -> row.taskId.equals(task)
                    && row.slot == from && row.kind != OccurrenceKind.FLOW_STEP && row.state == OccurrenceState.OPEN)
                    .min(java.util.Comparator.comparing(row -> row.scheduledOn)).orElse(null);
            if (open == null) return null;
            boolean occupied = occurrences.values().stream().anyMatch(row -> row.taskId.equals(task)
                    && row.slot == to && row.scheduledOn.equals(open.scheduledOn));
            return new ScheduleExecutions.MoveSource(open.id, occupied);
        }
        public List<ScheduleExecutions.Order> openOrders(TaskSlot slot) {
            assertTrue(inTransaction);
            readSlots.add(slot);
            List<ScheduleExecutions.Order> result = new ArrayList<>();
            for (Occurrence row : occurrences.values()) {
                if (row.slot != slot || row.state != OccurrenceState.OPEN) continue;
                boolean placed = schedule.values().stream().anyMatch(entry ->
                        entry.taskId.equals(row.taskId) && entry.slot == slot);
                result.add(new ScheduleExecutions.Order(row.taskId, placed ? null : row.id,
                        row.sortOrder, row.sortOrder));
            }
            return result;
        }
        public void moveOpenOccurrence(String id, TaskSlot slot, int rank) {
            assertTrue(inTransaction);
            Occurrence row = occurrences.get(id);
            occurrences.put(id, new Occurrence(id, row.taskId, row.scheduledOn, slot, row.state, rank,
                    row.completedOn, row.kind, row.sourceKey, row.flowRunId, row.flowExecutionSequence));
        }
        public void rankOpenTask(TaskId task, TaskSlot slot, int rank) {
            for (Occurrence row : occurrences.values())
                if (row.taskId.equals(task) && row.slot == slot && row.state == OccurrenceState.OPEN)
                    moveOpenOccurrence(row.id, slot, rank);
        }
        public void rankOpenOccurrence(String id, int rank) {
            moveOpenOccurrence(id, occurrences.get(id).slot, rank);
        }
    }
}
