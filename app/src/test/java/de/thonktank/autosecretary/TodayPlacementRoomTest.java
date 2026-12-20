package de.thonktank.autosecretary;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
import static org.junit.Assert.*;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.usecase.*;
import de.thonktank.autosecretary.presentation.DashboardTexts;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.ui.today.TodayOverviewView;
import de.thonktank.autosecretary.ui.today.SwipeHeader;
import de.thonktank.autosecretary.ui.today.XpVesselView;
import de.thonktank.autosecretary.timer.*;
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger;
import de.thonktank.autosecretary.domain.today.TaskResumption;
import de.thonktank.autosecretary.widget.WidgetDashboardMapper;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TodayPlacementRoomTest {
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private int sequence;
    private final RoomTrace trace = RoomTrace.scoped();
    private LocalDate date = LocalDate.of(2026, 9, 12);
    private final Clock clock = new Clock() {
        public LocalDate today() { return date; }
        public LocalTime time() { return LocalTime.NOON; }
    };
    @Before public void setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries().setQueryCallback(trace, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
    }
    @After public void tearDown() { database.close(); }

    @Test public void relativeDropUsesTheFullQueueAndOnlyChangesDisplayPlacement() {
        var a = add("A", TaskSlot.MORNING, date.minusDays(1));
        var b = add("B", TaskSlot.MORNING, date);
        var c = add("C", TaskSlot.MIDDAY, date);
        var keys = queue().stream().map(TodayQueue.Entry::key).collect(Collectors.toList());
        assertTrue(mover().drop(keys.get(0), keys.get(2), true));
        assertOrder(b, c, a);
        assertEquals(TaskSlot.MIDDAY, queue().get(2).slot);
        assertEquals(TaskSlot.MORNING, repository.today.findOccurrence(a.id).slot);
        assertEquals(date.minusDays(1), repository.today.findOccurrence(a.id).scheduledOn);
        assertFalse(mover().drop(keys.get(0), keys.get(2), true));
        assertFalse(mover().drop(keys.get(1), "missing", false));
        assertOrder(b, c, a);
    }

    @Test public void visibleDropWithHiddenPositionSurvivesReloadAndRestore() {
        verifyHiddenDrop(new String[]{"z-hidden", "b-visible", "a-moving"});
    }

    @Test public void visibleDropIsIndependentOfReversedIdentityOrder() {
        verifyHiddenDrop(new String[]{"a-hidden", "y-visible", "z-moving"});
    }

    private void verifyHiddenDrop(String[] ids) {
        android.content.Context context = ApplicationProvider.getApplicationContext();
        String name = "today-hidden-position-restart";
        database.close(); context.deleteDatabase(name);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        try {
            List<Occurrence> rows = new ArrayList<>();
            for (int i = 0; i < ids.length; i++) {
                TaskId taskId = TaskId.of("task-" + ids[i]);
                TaskDefinition definition = TaskDefinition.basic(ids[i], TaskSlot.MORNING,
                        Recurrence.ONCE, 1, 0, List.of());
                repository.catalog.insertTask(Task.create(taskId, definition, date, i));
                repository.catalog.insertScheduleEntries(List.of(new TaskScheduleEntry(
                        "schedule-" + ids[i], taskId, TaskSlot.MORNING, i)));
                Occurrence row = new Occurrence(ids[i], taskId, date, TaskSlot.MORNING,
                        OccurrenceState.OPEN, i, null);
                repository.today.insertOccurrence(row);
                repository.placements.putTodayPlacements(List.of(new TodayPlacement(
                        TodayPlacement.Kind.OCCURRENCE, row.id, date, row.slot, i)));
                rows.add(row);
            }
            Occurrence a = rows.get(0), b = rows.get(1), c = rows.get(2);
            assertOrder(a, b, c);
            move(a, MoveTodayItem.Action.HIDE);
            assertOrder(b, c);
            assertTrue(mover().drop("OCCURRENCE:" + c.id, "OCCURRENCE:" + b.id, false));
            assertOrder(c, b);

            database.close();
            database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
            repository = new RoomRepositoryFixture(database);
            assertOrder(c, b);
            Dashboard data = repository.dashboard().execute(date);
            assertEquals(c.id, new WidgetDashboardMapper((id, args) -> "text").map(repository.dashboard().focus(date)).focus.itemId);
            assertEquals(c.id, DashboardTexts.projection((id, args) -> "text").mapOverview(data, date).openTasks.get(0).detail.itemId());
            move(a, MoveTodayItem.Action.RESTORE);
            assertOrder(a, c, b);
        } finally { database.close(); context.deleteDatabase(name); }
    }

    @Test public void visibleNoOpsAndBothDropDirectionsPreserveHiddenAnchors() {
        var a = add("A", TaskSlot.MORNING, date);
        var b = add("B", TaskSlot.MORNING, date);
        var c = add("C", TaskSlot.MORNING, date);
        move(c, MoveTodayItem.Action.FIRST);
        move(a, MoveTodayItem.Action.HIDE);
        assertOrder(c, b);
        String ck = "OCCURRENCE:" + c.id, bk = "OCCURRENCE:" + b.id;
        String ak = "OCCURRENCE:" + a.id;
        trace.run(() -> {
            assertFalse(mover().drop(ck, bk, false));
            move(c, MoveTodayItem.Action.FIRST);
            assertFalse(mover().drop(ck, ak, false));
            assertFalse(mover().drop(ak, bk, true));
        });
        assertEquals(0L, placementWrites());
        assertTrue(mover().drop(ck, bk, true));
        assertOrder(b, c);
        assertTrue(mover().drop(ck, bk, false));
        assertOrder(c, b);
        move(a, MoveTodayItem.Action.RESTORE);
        assertOrder(a, c, b);
    }

    @Test public void firstAndLaterUseVisibleAnchorsWithoutOverwritingFuturePlacement() {
        var a = add("A", TaskSlot.MORNING, date);
        var b = add("B", TaskSlot.MORNING, date);
        var c = add("C", TaskSlot.MORNING, date);
        var d = add("D", TaskSlot.MIDDAY, date);
        var future = add("Future", TaskSlot.EVENING, date);
        repository.placements.putTodayPlacements(List.of(new TodayPlacement(TodayPlacement.Kind.OCCURRENCE,
                future.id, date.plusDays(2), future.slot, Integer.MAX_VALUE)));
        move(a, MoveTodayItem.Action.HIDE);
        move(c, MoveTodayItem.Action.FIRST);
        assertOrder(c, b, d);
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, b.id, null));
        later(c);
        assertOrder(d, c);
        assertEquals(TaskSlot.MIDDAY, queue().get(1).slot);
        later(c);
        later(c);
        later(c);
        assertOrder(d);
        move(a, MoveTodayItem.Action.RESTORE);
        assertOrder(a, d);
        var saved = TodayQueue.placementsByKey(repository.placements.todayPlacements());
        assertEquals(date.plusDays(1), saved.get("OCCURRENCE:" + c.id).displayOn);
        assertEquals(Integer.MAX_VALUE, saved.get("OCCURRENCE:" + c.id).position);
        assertEquals(date.plusDays(2), saved.get("OCCURRENCE:" + future.id).displayOn);
        assertEquals(Integer.MAX_VALUE, saved.get("OCCURRENCE:" + future.id).position);
        date = date.plusDays(1);
        assertOrder(a, b, c, d);
    }

    @Test public void failedBatchRollsBackTomorrowAndResumptionTogether() {
        var a = add("First", TaskSlot.MORNING, date);
        var b = add("Last", TaskSlot.LATER, date);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER reject_today BEFORE INSERT ON today_placements "
                + "WHEN NEW.position=0 BEGIN SELECT RAISE(ABORT,'reject rank'); END");
        try {
            assertThrows(RuntimeException.class, () -> mover().execute(
                    TodayPlacement.Kind.OCCURRENCE, b.id, MoveTodayItem.Action.LATER));
        } finally { sql.execSQL("DROP TRIGGER reject_today"); }
        assertTrue(repository.placements.todayPlacements().isEmpty());
        assertTrue(repository.placements.resumptions().isEmpty());
        assertOrder(a, b);
        later(b);
        assertOrder(a);
        assertEquals(b.id, repository.placements.resumptions().get(0).ownerId());
    }

    @Test public void failureWritingHiddenPositionRollsBackVisibleMove() {
        var a = add("A", TaskSlot.MORNING, date);
        var b = add("B", TaskSlot.MORNING, date);
        var c = add("C", TaskSlot.MORNING, date);
        move(c, MoveTodayItem.Action.FIRST);
        move(a, MoveTodayItem.Action.HIDE);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TRIGGER reject_hidden_position BEFORE INSERT ON today_placements "
                + "WHEN NEW.position=0 BEGIN SELECT RAISE(ABORT,'reject rank'); END");
        try {
            mover().drop("OCCURRENCE:" + c.id, "OCCURRENCE:" + b.id, true);
            fail("Expected hidden rank write to fail");
        } catch (RuntimeException expected) { }
        finally { sql.execSQL("DROP TRIGGER reject_hidden_position"); }
        assertOrder(c, b);
        move(a, MoveTodayItem.Action.RESTORE);
        assertOrder(c, a, b);
    }

    @Test @Config(sdk = 35)
    public void queueMoveReadsOnlyQueueDataAndWritesChangedOrMissingPositions() {
        measureMove(20);
    }

    @Test @Config(sdk = 35)
    public void largeQueueMoveReadsOnlyQueueDataAndWritesChangedOrMissingPositions() {
        measureMove(1200);
    }

    private void measureMove(int size) {
        List<Occurrence> open = new ArrayList<>();
        database.runInTransaction(() -> {
            TaskDefinition def = TaskDefinition.basic("Wachstum", TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of());
            for (int i = 0; i < size; i++) {
                TaskId id = TaskId.of("scale-" + i);
                repository.catalog.insertTask(Task.create(id, def, date, i));
                repository.catalog.insertScheduleEntries(List.of(new TaskScheduleEntry("morning-" + i, id, TaskSlot.MORNING, i)));
                Occurrence row = new Occurrence("work-" + i, id, date, TaskSlot.MORNING, OccurrenceState.OPEN, i, null);
                repository.today.insertOccurrence(row);
                open.add(row);
            }
        });
        String first = "OCCURRENCE:" + open.get(0).id;
        String second = "OCCURRENCE:" + open.get(1).id;
        MoveTodayItem move = mover();

        trace.run(() -> assertTrue(move.drop(first, second, true)));
        assertEquals(size, placementWrites());
        Occurrence extra = add("Neue überfällige Aufgabe", TaskSlot.MORNING, date.minusDays(1));
        var oldReadPath = trace.measure(this::queue);
        long dashboardReads = trace.reads().size();
        assertEquals(extra.id, oldReadPath.get(size).id);

        trace.run(() -> assertTrue(move.drop(first, second, false)));
        var sqlLog = sqlLog();
        assertEquals(sqlLog.toString(), 3L, placementWrites());
        long movementReads = trace.reads().size();
        assertTrue(sqlLog.toString(), movementReads <= 9);
        assertTrue(movementReads < dashboardReads);
        assertFalse(sqlLog.toString(), sqlLog.stream().anyMatch(sql -> sql.contains("reward_booking")
                || sql.contains("combo_progress") || sql.contains("actualrepetitions")
                || sql.contains("from occurrence_steps") || sql.equals("select * from tasks")));
        System.out.printf(Locale.ROOT, "Queue size=%d full-dashboard reads=%d movement reads=%d placement writes=%d%n",
                oldReadPath.size(), dashboardReads, movementReads, placementWrites());
        List<TodayQueue.Entry> visible = queue();
        assertEquals(first, visible.get(0).key());
        assertEquals(second, visible.get(1).key());
        assertEquals(extra.id, visible.get(size).id);
    }

    private List<String> sqlLog() {
        return trace.snapshot().stream().map(q -> q.sql().toLowerCase(Locale.ROOT).replace("`", "")).toList();
    }

    private List<?> stepOwners() {
        return trace.bindings("SELECT * FROM occurrence_steps WHERE occurrenceId IN");
    }

    private long placementWrites() {
        var writes = trace.writesTo("today_placements");
        assertTrue(writes.stream().allMatch(q -> q.sql().startsWith("INSERT OR REPLACE")));
        return writes.size();
    }

    @Test public void heldExecutionUsesCompletedResultsEvenWithLegacyOpenFlag() {
        var row = add("Training", TaskSlot.MORNING, date);
        var next = add("Danach", TaskSlot.MIDDAY, date);
        var completed = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence(
                "sets", row.id, 0, "Sätze", false, StepAmount.setsReps(2, 5), "", List.of(5, 4));
        var pending = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence(
                "open", row.id, 1, "Übrig", false);
        repository.steps.insertOccurrenceSteps(List.of(completed, pending));
        database.steps().setDone(List.of(completed.id), false);
        var move = mover();
        var kind = TodayPlacement.Kind.OCCURRENCE;
        assertTrue(move.tomorrow(kind, row.id, pending.id));
        assertOrder(next);
        assertEquals(next.id, repository.dashboard().focus(date).first.id);
        assertFalse(move.execute(kind, row.id, MoveTodayItem.Action.HIDE));
        assertFalse(move.tomorrow(kind, row.id, completed.id));
        assertEquals(2, database.steps().repetitionResults(completed.id).size());
        assertFalse(database.steps().occurrenceStep(completed.id).done);
    }

    @Test public void focusUsesOnlyIdentitiesForHoldsOutsideTheFirstCardAcrossSqliteBatches() {
        var first = add("Zuerst", TaskSlot.MORNING, date.minusDays(1));
        var rows = new ArrayList<Occurrence>();
        var steps = new ArrayList<OccurrenceStep>();
        var holds = new ArrayList<TaskResumption>();
        database.runInTransaction(() -> {
            for (int i = 0; i < 1000; i++) {
                var row = add("Training " + i, TaskSlot.MIDDAY, date);
                rows.add(row);
                var held = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence(
                        "held-" + i, row.id, 0, "Sätze", false, StepAmount.setsReps(2, 5), "", List.of(5));
                steps.add(held);
                holds.add(TaskResumption.deferUntil(TodayPlacement.Kind.OCCURRENCE, row.id, held.id, date.plusDays(1)));
            }
            steps.add(de.thonktank.autosecretary.testing.StepTestFixtures.occurrence(
                    "remaining", rows.get(999).id, 1, "Übrig", false));
            repository.steps.insertOccurrenceSteps(steps);
            repository.placements.putResumptions(holds, date);
        });
        var reader = repository.dashboard();
        var focus = measureAgenda(() -> reader.focus(date));
        assertEquals(first.id, focus.first.id);
        assertTrue(focus.first.overdue);
        assertEquals("Training 999", focus.afterTitle);
        assertEquals(List.of(first.id), stepOwners());
        assertEquals(2, sqlLog().stream().filter(sql -> sql.startsWith("select s.occurrenceid, s.id from occurrence_steps")).count());
        assertFalse(sqlLog().stream().anyMatch(sql -> sql.startsWith("select * from repetition_results")));
        var agenda = measureAgenda(() -> reader.agenda(date));
        assertEquals(List.of(first.id, rows.get(999).id), stepOwners());
        assertEquals(2, agenda.items.size());
        assertEquals(List.of("remaining"), agenda.items.get(1).steps.stream().map(step -> step.id).toList());
    }

    @Test public void agendaReadsDetailsOnlyForVisibleWorkAndWidgetStopsAtFocus() {
        var definition = new TaskDefinition("Rückstand", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, List.of());
        TaskId id = composition().catalog.definitions.create(definition);
        List<Occurrence> open = new ArrayList<>();
        List<OccurrenceStep> steps = new ArrayList<>();
        for (int i = 0; i <= 1000; i++) {
            var row = new Occurrence("work-" + i, id, date.minusDays(i), TaskSlot.MORNING,
                    OccurrenceState.OPEN, i, null);
            open.add(row);
            steps.add(de.thonktank.autosecretary.testing.StepTestFixtures.occurrence(
                    "step-" + i, row.id, 0, "Satz " + i, false, StepAmount.setsReps(2, 5), "Notiz", List.of(3)));
        }
        repository.today.insertOccurrences(open);
        assertEquals(List.of("work-1000"), database.todayPlacements().openQueueRows().stream()
                .map(row -> row.id).toList());
        repository.steps.insertOccurrenceSteps(steps);
        var hidden = add("Versteckt", TaskSlot.MORNING, date.minusDays(1200));
        move(hidden, MoveTodayItem.Action.HIDE);
        var deferred = add("Morgen", TaskSlot.MORNING, date.minusDays(1100));
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, deferred.id, null));
        // None of these markers can affect the visible queue, even across the SQL batch limit.
        var holds = new ArrayList<TaskResumption>();
        var kind = TodayPlacement.Kind.OCCURRENCE;
        for (int i = 0; i < 1000; i++)
            holds.add(TaskResumption.deferUntil(kind, open.get(i).id, steps.get(i).id, date.plusDays(1)));
        for (var row : List.of(hidden, deferred)) {
            var step = de.thonktank.autosecretary.testing.StepTestFixtures.occurrence(
                    "step-" + row.id, row.id, 0, "Satz", false);
            repository.steps.insertOccurrenceSteps(List.of(step));
            holds.add(TaskResumption.deferUntil(kind, row.id, step.id, date.plusDays(1)));
        }
        repository.placements.putResumptions(holds, date);
        var after = add("Danach", TaskSlot.EVENING, date);
        var history = add("Erledigt", TaskSlot.MIDDAY, date);
        repository.today.updateOccurrenceState(history.complete(date));

        var reader = repository.dashboard();
        var full = reader.execute(date);
        assertEquals(1000, full.additionalExecutions.size());
        var expected = AgendaReference.all(full, date);
        var focus = measureAgenda(() -> reader.focus(date));
        assertEquals(List.of("work-1000"), stepOwners());
        assertFalse(sqlLog().stream().anyMatch(sql -> sql.startsWith("select s.occurrenceid, s.id from occurrence_steps")));
        assertEquals(expected.items.get(0).key, focus.first.key);
        assertEquals("Danach", focus.afterTitle);
        assertEquals("step-1000", focus.first.steps.get(0).id);
        assertFalse(focus.first.steps.get(0).done);
        assertEquals("Notiz", focus.first.steps.get(0).note);

        var agenda = measureAgenda(() -> reader.agenda(date));
        assertEquals(List.of("work-1000", after.id), stepOwners());
        assertFalse(sqlLog().stream().anyMatch(sql -> sql.startsWith("select s.occurrenceid, s.id from occurrence_steps")));
        assertEquals(expected.items.stream().map(row -> row.key).toList(),
                agenda.items.stream().map(row -> row.key).toList());
        repository.today.updateOccurrenceState(open.get(1000).endForToday(date));
        assertEquals(after.id, measureAgenda(() -> reader.focus(date)).first.id);
        assertEquals(List.of(after.id), stepOwners());
    }

    private <T> T measureAgenda(java.util.function.Supplier<T> load) {
        T value = trace.measure(load);
        var sqlLog = sqlLog();
        assertFalse(sqlLog.toString(), sqlLog.stream().anyMatch(sql -> sql.contains("reward_bookings")
                || sql.contains("from combo_progress") || sql.contains("from stats")
                || sql.contains("lastcompletedon=") || sql.contains("select * from occurrences where state in")
                || sql.startsWith("insert ") || sql.startsWith("delete ") || sql.startsWith("update ")));
        return value;
    }

    @Test public void oldestDayKeepsTiesForDomainOrderingAndSeparatesSlots() {
        var definition = new TaskDefinition("Rückstand", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, List.of());
        TaskId id = composition().catalog.definitions.create(definition);
        LocalDate first = date.minusDays(2);
        // SQLite BINARY orders these IDs differently from Java String.compareTo.
        String winner = "\uD800\uDC00";
        for (String key : List.of("a", "\uE000", winner)) {
            repository.today.insertOccurrence(new Occurrence(key, id, first, TaskSlot.MORNING,
                    OccurrenceState.OPEN, key.equals("a") ? 2 : 1, null,
                    OccurrenceKind.SCHEDULED, "carry:" + key, null, 0));
        }
        repository.today.insertOccurrence(new Occurrence("newer", id, date, TaskSlot.MORNING,
                OccurrenceState.OPEN, 0, null));
        repository.today.insertOccurrence(new Occurrence("evening", id, date, TaskSlot.EVENING,
                OccurrenceState.OPEN, 0, null));
        repository.today.insertOccurrence(Occurrence.flowStep("internal", id, first.minusDays(1),
                TaskSlot.MORNING, 0, "run", 1));
        var reader = repository.dashboard();
        var expected = AgendaReference.all(reader.execute(date), date);
        assertEquals(4, database.todayPlacements().openQueueRows().size());
        assertEquals(List.of(winner, "evening"), expected.items.stream().map(row -> row.id).toList());
        assertEquals(expected.items.stream().map(row -> row.key).toList(),
                reader.agenda(date).items.stream().map(row -> row.key).toList());
        assertEquals(winner, reader.focus(date).first.id);
    }

    @Test public void accumulatedBacklogCanBeDeferredButOnlyTheVisiblePrimaryCanBeReordered() {
        var definition = new TaskDefinition("Rückstand", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, List.of());
        TaskId id = composition().catalog.definitions.create(definition);
        Occurrence oldest = new Occurrence("old", id, date.minusDays(2), TaskSlot.MORNING, OccurrenceState.OPEN, 0, null);
        Occurrence newest = new Occurrence("new", id, date.minusDays(1), TaskSlot.MORNING, OccurrenceState.OPEN, 0, null);
        repository.today.insertOccurrence(newest);
        repository.today.insertOccurrence(oldest);
        assertOrder(oldest);
        assertFalse(mover().execute(TodayPlacement.Kind.OCCURRENCE, newest.id, MoveTodayItem.Action.FIRST));
        assertTrue(mover().execute(TodayPlacement.Kind.OCCURRENCE, oldest.id, MoveTodayItem.Action.HIDE));
        assertTrue(queue().isEmpty());
        assertTrue(mover().execute(TodayPlacement.Kind.OCCURRENCE, oldest.id, MoveTodayItem.Action.RESTORE));
        assertOrder(oldest);

        repository.today.updateOccurrenceState(oldest.endForToday(date));
        assertTrue(queue().isEmpty());
        assertFalse(mover().execute(TodayPlacement.Kind.OCCURRENCE, newest.id, MoveTodayItem.Action.HIDE));
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, newest.id, null));
    }

    @Test public void priorityDropMovesTheDefinitionAndPreservesOtherPrioritySlots() {
        var a = add("A", TaskSlot.MORNING, date).taskId;
        var b = add("B", TaskSlot.MORNING, date).taskId;
        var c = add("C", TaskSlot.MORNING, date).taskId;
        var definitions = composition().catalog.definitions;
        definitions.setPriority(b, TaskPriority.HIGH);
        long bOrder = repository.catalog.findTask(b).catalogOrder;
        long first = repository.catalog.findTask(a).catalogOrder;
        definitions.reorderWithinPriority(c, b, false);
        assertEquals(first, repository.catalog.findTask(a).catalogOrder);
        definitions.reorderWithinPriority(c, a, false);
        assertEquals(first, repository.catalog.findTask(c).catalogOrder);
        assertEquals(bOrder, repository.catalog.findTask(b).catalogOrder);
        assertTrue(repository.catalog.findTask(a).catalogOrder > bOrder);
        assertTrue(repository.placements.todayPlacements().isEmpty());
    }

    @Test public void overdueMovesToSectionEndThenNextSectionWithoutChangingDueDate() {
        Occurrence a = add("A", TaskSlot.MORNING, date.minusDays(4));
        Occurrence b = add("B", TaskSlot.MORNING, date);
        Occurrence c = add("C", TaskSlot.MIDDAY, date);
        later(a); assertOrder(b, a, c);
        later(a); assertOrder(b, c, a);
        assertEquals(TaskSlot.MIDDAY, queue().get(2).slot);
        assertEquals(a.scheduledOn, repository.today.findOccurrence(a.id).scheduledOn);
        assertEquals(TaskSlot.MORNING, repository.today.findOccurrence(a.id).slot);
        assertEquals(TaskSlot.MORNING, repository.catalog.scheduleEntries(a.taskId).get(0).slot);
    }
    @Test public void titleMovesAcrossDatesAndSlotsAndPersistsForNewReader() {
        Occurrence a = add("A", TaskSlot.MORNING, date.minusDays(4));
        Occurrence b = add("B", TaskSlot.MIDDAY, date);
        Occurrence c = add("C", TaskSlot.EVENING, date);
        move(c, MoveTodayItem.Action.FIRST); assertOrder(c, a, b);
        assertEquals(TaskSlot.MORNING, queue().get(0).slot);
        repository = new RoomRepositoryFixture(database);
        assertOrder(c, a, b);
        move(c, MoveTodayItem.Action.FIRST); assertOrder(c, a, b);
        Dashboard data = repository.dashboard().execute(date);
        assertEquals(c.id, new WidgetDashboardMapper((id, args) -> "text").map(repository.dashboard().focus(date)).focus.itemId);
        assertEquals(c.id, DashboardTexts.projection((id, args) -> "text").mapOverview(data, date).openTasks.get(0).detail.itemId());
    }
    @Test public void singleItemTraversesEmptySectionsThenHidesUntilTomorrow() {
        Occurrence a = add("A", TaskSlot.MORNING, date.minusDays(2));
        later(a); assertEquals(TaskSlot.MIDDAY, queue().get(0).slot);
        later(a); assertEquals(TaskSlot.EVENING, queue().get(0).slot);
        later(a); assertEquals(TaskSlot.LATER, queue().get(0).slot);
        later(a); assertTrue(queue().isEmpty());
        repository = new RoomRepositoryFixture(database);
        assertTrue(queue().isEmpty());
        assertTrue(DashboardTexts.projection((id, args) -> "text").mapOverview(repository.dashboard().execute(date), date).openTasks.isEmpty());
        date = date.plusDays(1);
        assertOrder(a); assertEquals(TaskSlot.MORNING, queue().get(0).slot);
        assertEquals(a.scheduledOn, repository.today.findOccurrence(a.id).scheduledOn);
    }
    @Test public void tomorrowReturnsAfterItsSectionEvenWhenOverdueDatesInterleaveSections() {
        Occurrence a = add("A", TaskSlot.MIDDAY, date.minusDays(2));
        Occurrence b = add("B", TaskSlot.MIDDAY, date.minusDays(1));
        Occurrence c = add("C", TaskSlot.MORNING, date);
        later(a); later(a); later(a); later(a);
        assertOrder(b, c);
        date = date.plusDays(1);
        assertOrder(b, a, c);
    }

    @Test public void placementSurvivesDatabaseCloseAndCompletedTargetIsCleaned() {
        android.content.Context context = ApplicationProvider.getApplicationContext();
        String name = "today-placement-restart";
        database.close(); context.deleteDatabase(name);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        try {
            Occurrence a = add("A", TaskSlot.MORNING, date);
            Occurrence b = add("B", TaskSlot.MORNING, date);
            later(a);
            database.close();
            database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
            repository = new RoomRepositoryFixture(database);
            assertOrder(b, a);
            repository.today.updateOccurrenceState(b.complete(date));
            var sql = database.getOpenHelper().getWritableDatabase();
            sql.execSQL("CREATE TRIGGER dashboard_must_not_delete BEFORE DELETE ON today_placements "
                    + "BEGIN SELECT RAISE(ABORT,'dashboard read deleted data'); END");
            assertOrder(a);
            assertFalse(repository.placements.todayPlacements().stream().anyMatch(p -> p.id.equals(b.id)));
            assertTrue(database.todayPlacements().todayPlacements().stream().anyMatch(p -> p.id.equals(b.id)));
            sql.execSQL("DROP TRIGGER dashboard_must_not_delete");
            composition().today.materializeDue.execute();
            assertFalse(database.todayPlacements().todayPlacements().stream().anyMatch(p -> p.id.equals(b.id)));
        } finally { database.close(); context.deleteDatabase(name); }
    }

    @Test public void staleTargetDoesNotMoveOtherWorkAndFailureRollsBackQueue() {
        Occurrence a = add("A", TaskSlot.MORNING, date);
        Occurrence b = add("B", TaskSlot.MORNING, date);
        assertFalse(mover().execute(TodayPlacement.Kind.OCCURRENCE, "missing", MoveTodayItem.Action.FIRST));
        database.getOpenHelper().getWritableDatabase().execSQL(
                "CREATE TRIGGER fail_placement BEFORE INSERT ON today_placements WHEN NEW.position=1 "
                + "BEGIN SELECT RAISE(ABORT, 'test failure'); END");
        try { later(a); fail("Expected transaction failure"); } catch (RuntimeException expected) { }
        assertTrue(repository.placements.todayPlacements().isEmpty()); assertOrder(a, b);
    }
    @Test public void deferredSetResumesWithSameIdentityAfterPartialHarvestAndReopen() {
        for (MissedOccurrenceMode mode : MissedOccurrenceMode.values()) verifyResumption(mode, false, false);
    }

    @Test public void deferredWholeRoutineRetainsItsRecordedSetAfterReopening() {
        for (MissedOccurrenceMode mode : MissedOccurrenceMode.values()) verifyResumption(mode, true, false);
    }

    @Test public void laterReturnsTheSamePartialExecutionAfterReopenAndDayPlanning() {
        for (MissedOccurrenceMode mode : MissedOccurrenceMode.values()) verifyResumption(mode, true, true);
    }

    private void verifyResumption(MissedOccurrenceMode mode, boolean whole, boolean later) {
        var context = ApplicationProvider.<android.content.Context>getApplicationContext();
        String name = "step-resume-" + mode.name() + whole;
        database.close();
        context.deleteDatabase(name);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        var app = composition();
        var definition = new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, 1, TaskBoundKind.FOREVER, null, null, null, null, "", mode, List.of(
                new TaskStepDefinition(null, 0, "Start", 0, 0, StepPrescription.forAmount(StepAmount.none()),
                        "", StepActivationKind.SCHEDULED),
                new TaskStepDefinition(null, 1, "Sätze", 0, 0, StepPrescription.forAmount(StepAmount.setsReps(2, 8)),
                        "", StepActivationKind.SCHEDULED)));
        var taskId = app.catalog.definitions.create(definition);
        app.today.materializeDue.execute();
        repository = new RoomRepositoryFixture(database);
        Occurrence occurrence = repository.today.openOccurrence(taskId);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        String first = steps.get(0).id, second = steps.get(1).id;
        app.today.steps.recordRepetitionResult(second, 5);
        if (later) {
            for (int section = 0; section < TaskSlot.values().length; section++) later(occurrence);
        } else {
            assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, whole ? "" : second));
        }
        List<Integer> heldBases = new ArrayList<>();
        List<Integer> expectedHeldBases = new ArrayList<>();
        if (!whole) {
            assertEquals(first, queue().get(0).task.steps.get(0).id);
            var mapper = DashboardTexts.projection((key, args) -> "Test");
            var before = mapper.mapOverview(repository.dashboard().execute(date), date);
            var visible = before.openTasks.stream()
                    .filter(row -> occurrence.id.equals(row.row.itemId)).findFirst().orElseThrow();
            var full = before.otherTasks.stream()
                    .filter(row -> occurrence.id.equals(row.row.itemId)).findFirst().orElseThrow();
            int base = repository.rewards.rewardBookings(occurrence.id).stream()
                    .filter(booking -> booking.target == RewardBooking.Target.VESSEL)
                    .mapToInt(booking -> booking.xpDelta).sum();
            assertTrue(base > 0);
            assertEquals(1, visible.detail.steps.size());
            assertEquals(2, full.detail.steps.size());
            heldBases.addAll(List.of(visible.detail.reward.baseXp, visible.row.reward.baseXp,
                    full.detail.reward.baseXp, full.row.reward.baseXp));
            expectedHeldBases.addAll(List.of(base, base, base, base));
            assertIncompleteActions(before, false, occurrence.id);
            assertTrue(mover().execute(TodayPlacement.Kind.OCCURRENCE, occurrence.id, MoveTodayItem.Action.FIRST));
            app.today.steps.toggleStep(first);
            var after = mapper.mapOverview(repository.dashboard().execute(date), date);
            assertFalse(after.openTasks.stream().anyMatch(row -> occurrence.id.equals(row.row.itemId)));
            assertTrue(after.openTasks.isEmpty());
            assertNull(after.select(visible.key()).focus);
            var all = after.otherTasks.stream()
                    .filter(row -> occurrence.id.equals(row.row.itemId)).findFirst().orElseThrow();
            int afterBase = repository.rewards.rewardBookings(occurrence.id).stream()
                    .filter(booking -> booking.target == RewardBooking.Target.VESSEL)
                    .mapToInt(booking -> booking.xpDelta).sum();
            heldBases.addAll(List.of(all.detail.reward.baseXp, all.row.reward.baseXp));
            expectedHeldBases.addAll(List.of(afterBase, afterBase));
            assertIncompleteActions(after, true, occurrence.id);
            assertEquals(0, app.today.occurrences.collectReadyOccurrence(occurrence.id).xp);
            assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
            var partial = app.today.occurrences.endForToday(occurrence.id, date);
            assertTrue(partial.xp > 0);
            assertEquals(Integer.valueOf(afterBase), partial.bookings.stream()
                    .filter(booking -> booking.kind == RewardBooking.Kind.PARTIAL_HARVEST)
                    .findFirst().orElseThrow().plannedXp);
            assertEquals(0, app.today.occurrences.endForToday(occurrence.id, date).xp);
        }
        assertTrue(queue().isEmpty());
        assertFalse(mover().execute(TodayPlacement.Kind.OCCURRENCE, occurrence.id, MoveTodayItem.Action.FIRST));
        int previousXp = repository.rewards.xp();
        database.close();
        date = date.plusDays(1);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        app = composition();
        app.today.settlePreviousPartialOccurrences.execute();
        app.today.materializeDue.execute();
        assertEquals(occurrence.id, queue().get(0).id);
        assertTrue(mover().execute(TodayPlacement.Kind.OCCURRENCE, occurrence.id, MoveTodayItem.Action.FIRST));
        assertEquals(5, repository.steps.findOccurrenceStep(second).repetitionProgress.results.get(0).repetitions);
        assertEquals(previousXp, repository.rewards.xp());
        var projection = DashboardTexts.projection((key, args) -> "Test")
                .mapOverview(repository.dashboard().execute(date), date);
        if (!whole) {
            assertEquals(0, projection.openTasks.get(0).detail.reward.resultXp);
            assertEquals(0, projection.openTasks.get(0).detail.reward.baseXp);
        }
        assertEquals(!whole, repository.steps.findOccurrenceStep(first).done);
        if (whole) app.today.steps.toggleStep(first);
        app.today.steps.recordRepetitionResult(second, 8);
        int expectedReward = -1;
        if (!whole) {
            var overviewModel = DashboardTexts.projection((key, args) -> "Test")
                    .mapOverview(repository.dashboard().execute(date), date);
            var resumed = overviewModel.openTasks.stream()
                    .filter(row -> occurrence.id.equals(row.row.itemId)).findFirst().orElseThrow();
            var bookings = repository.rewards.rewardBookings(occurrence.id);
            int vessel = bookings.stream().filter(b -> b.target == RewardBooking.Target.VESSEL)
                    .mapToInt(b -> b.xpDelta).sum();
            int collected = bookings.stream()
                    .filter(b -> b.kind == RewardBooking.Kind.PARTIAL_HARVEST && b.plannedXp != null)
                    .mapToInt(b -> b.plannedXp).sum();
            assertTrue(collected > 0);
            int basis = Math.max(0, vessel - collected);
            assertEquals(basis, resumed.detail.reward.baseXp);
            assertEquals(basis, resumed.row.reward.baseXp);
            expectedReward = resumed.detail.reward.resultXp;
            assertEquals(expectedReward, resumed.row.reward.resultXp);
            assertEquals(resumed.row.total, resumed.row.done);
            try (var host = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup()) {
                var actions = new TodayActionRecorder();
                var overview = new TodayOverviewView(host.get(), actions, new RewardAnchorRegistry());
                host.get().setContentView(overview);
                overview.bind(overviewModel, DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO),
                        TaskListCatalog.empty(), false, action -> {});
                org.robolectric.shadows.ShadowLooper.idleMainLooper();
                var header = firstView(overview, SwipeHeader.class);
                assertNotNull(header);
                assertEquals(R.string.action_complete, header.right().label());
                header.right().perform().run();
                assertEquals(occurrence.id, actions.lastToday(TodayAction.CollectReady.class).occurrenceId);
            }
        }
        var finalReward = app.today.occurrences.collectReadyOccurrence(occurrence.id);
        assertTrue(finalReward.xp > 0);
        if (!whole) assertEquals(expectedReward, finalReward.xp);
        assertEquals(0, app.today.occurrences.collectReadyOccurrence(occurrence.id).xp);
        assertEquals(previousXp + finalReward.xp, repository.rewards.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals("held steps change visible rows, not the occurrence ledger balance",
                expectedHeldBases, heldBases);
    }

    private static void assertIncompleteActions(TodayUiModel model, boolean all, String occurrenceId) {
        try (var host = org.robolectric.Robolectric.buildActivity(android.app.Activity.class).setup()) {
            var actions = new TodayActionRecorder();
            var overview = new TodayOverviewView(host.get(), actions, new RewardAnchorRegistry());
            host.get().setContentView(overview);
            overview.bind(model.select(null, all ? TaskListScope.ALL : TaskListScope.TODAY),
                    DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO), TaskListCatalog.empty(), false, action -> {});
            org.robolectric.shadows.ShadowLooper.idleMainLooper();
            var vessel = firstView(overview, XpVesselView.class);
            var header = firstView(overview, SwipeHeader.class);
            assertNotNull(vessel);
            assertNotNull(header);
            assertTrue(vessel.performClick());
            assertEquals(occurrenceId, actions.lastToday(TodayAction.EndDayHint.class).occurrenceId);
            assertTrue(vessel.performLongClick());
            assertEquals(occurrenceId, actions.lastToday(TodayAction.RequestEndDay.class).target.item.id);
            assertEquals(R.string.today_end_day, header.right().label());
            header.right().perform().run(); // actual bound swipe command; touch delivery is covered by native tests
            assertTrue(vessel.performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK, null));
            assertEquals(List.of(TodayAction.EndDayHint.class, TodayAction.RequestEndDay.class,
                    TodayAction.RequestEndDay.class, TodayAction.RequestEndDay.class),
                    actions.todayActions().stream().map(Object::getClass).collect(Collectors.toList()));
            for (var action : actions.todayActions())
                if (action instanceof TodayAction.RequestEndDay end)
                    assertEquals(occurrenceId, end.target.item.id);
        }
    }

    private static <T extends android.view.View> T firstView(android.view.View view, Class<T> type) {
        if (type.isInstance(view)) return type.cast(view);
        if (view instanceof android.view.ViewGroup group)
            for (int i = 0; i < group.getChildCount(); i++) {
                T found = firstView(group.getChildAt(i), type);
                if (found != null) return found;
            }
        return null;
    }

    @Test public void deferredWholeCollapseRoutineIncludesNewlyDueWeekdayStepAfterReopen() {
        verifyNewlyDueCollapseStep(true);
    }

    @Test public void deferredCollapseStepIncludesNewlyDueWeekdayStepAfterReopen() {
        verifyNewlyDueCollapseStep(false);
    }

    private void verifyNewlyDueCollapseStep(boolean whole) {
        var context = ApplicationProvider.<android.content.Context>getApplicationContext();
        String name = "collapse-newly-due-" + whole;
        database.close();
        context.deleteDatabase(name);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        try {
            date = LocalDate.of(2026, 9, 14); // Monday
            var app = composition();
            var definition = new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY,
                    1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null,
                    "", MissedOccurrenceMode.COLLAPSE, List.of(
                    new TaskStepDefinition(null, 0, "Montag", 1, 0,
                            StepPrescription.forAmount(StepAmount.setsReps(2, 8)), "A", StepActivationKind.SCHEDULED),
                    new TaskStepDefinition(null, 1, "Dienstag", 2, 0,
                            StepPrescription.forAmount(StepAmount.none()), "B", StepActivationKind.SCHEDULED)));
            TaskId taskId = app.catalog.definitions.create(definition);
            app.currentDay(() -> { }).prepare();
            Occurrence original = repository.today.openOccurrence(taskId);
            var monday = repository.steps.occurrenceSteps(original.id);
            assertEquals(List.of("Montag"), monday.stream().map(s -> s.text).collect(Collectors.toList()));
            String first = monday.get(0).id;
            app.today.steps.recordRepetitionResult(first, 5);
            assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, original.id,
                    whole ? "" : first));
            assertTrue(queue().isEmpty());
            int previousXp = repository.rewards.xp();
            database.close();
            date = date.plusDays(1);
            database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
            repository = new RoomRepositoryFixture(database);
            app = composition();
            var preparation = app.currentDay(() -> { });
            preparation.prepare();

            assertEquals(original.id, repository.today.openOccurrence(taskId).id);
            assertEquals(original.id, queue().get(0).id);
            assertEquals(5, repository.steps.findOccurrenceStep(first).repetitionProgress.results.get(0).repetitions);
            assertEquals(previousXp, repository.rewards.xp());
            assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).calendar.nextDueOn);
            var tuesday = repository.steps.occurrenceSteps(original.id);
            assertEquals(List.of("Montag", "Dienstag"),
                    tuesday.stream().map(s -> s.text).collect(Collectors.toList()));
            assertEquals(first, tuesday.get(0).id);
            OccurrenceStep second = tuesday.get(1);
            assertEquals("B", second.note);
            assertFalse(second.done);
            assertEquals(List.of(first, second.id), queue().get(0).task.steps.stream()
                    .map(s -> s.id).collect(Collectors.toList()));
            var obligations = repository.openComboObligations(
                    ComboProgress.stepOwner(second.sourceTemplateId), TaskSlot.MORNING);
            assertEquals(1, obligations.size());
            assertEquals(date, obligations.get(0).scheduledOn);
            assertEquals(original.id, obligations.get(0).occurrenceId);

            preparation.prepare();
            assertEquals(List.of(first, second.id), repository.steps.occurrenceSteps(original.id).stream()
                    .map(s -> s.id).collect(Collectors.toList()));
            assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).calendar.nextDueOn);
            assertEquals(1, repository.openComboObligations(
                    ComboProgress.stepOwner(second.sourceTemplateId), TaskSlot.MORNING).size());
            assertEquals(previousXp, repository.rewards.xp());

            String owner = ComboProgress.stepOwner(second.sourceTemplateId);
            String obligationId = obligations.get(0).id;
            app.today.steps.toggleStep(second.id);
            assertTrue(repository.steps.findOccurrenceStep(second.id).done);
            assertTrue(repository.openComboObligations(owner, TaskSlot.MORNING).isEmpty());
            assertEquals(List.of(obligationId), repository.resolvedComboObligations(
                    owner, TaskSlot.MORNING, original.id, date).stream()
                    .map(o -> o.id).collect(Collectors.toList()));
            app.today.steps.toggleStep(second.id);
            assertFalse(repository.steps.findOccurrenceStep(second.id).done);
            assertEquals(List.of(obligationId), repository.openComboObligations(
                    owner, TaskSlot.MORNING).stream().map(o -> o.id).collect(Collectors.toList()));
            assertTrue(repository.resolvedComboObligations(
                    owner, TaskSlot.MORNING, original.id, date).isEmpty());
            assertEquals(previousXp, repository.rewards.xp());
            app.today.steps.toggleStep(second.id);
            app.today.steps.recordRepetitionResult(first, 8);
            var harvest = app.today.occurrences.collectReadyOccurrence(original.id);
            assertTrue(harvest.xp > 0);
            assertEquals(previousXp + harvest.xp, repository.rewards.xp());
            assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(original.id).state);
            assertEquals(0, app.today.occurrences.collectReadyOccurrence(original.id).xp);
            preparation.prepare();
            assertEquals(List.of(first, second.id), repository.steps.occurrenceSteps(original.id)
                    .stream().map(s -> s.id).collect(Collectors.toList()));
            assertEquals(previousXp + harvest.xp, repository.rewards.xp());
            assertTrue(repository.openComboObligations(owner, TaskSlot.MORNING).isEmpty());

            var reversal = app.today.occurrences.undoOccurrence(original.id);
            assertEquals(-harvest.xp, reversal.xp);
            assertEquals(previousXp, repository.rewards.xp());
            assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(original.id).state);
            assertTrue(repository.steps.findOccurrenceStep(first).done);
            assertTrue(repository.steps.findOccurrenceStep(second.id).done);
            assertTrue(repository.openComboObligations(owner, TaskSlot.MORNING).isEmpty());
            assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).calendar.nextDueOn);
            var recollected = app.today.occurrences.collectReadyOccurrence(original.id);
            assertTrue(recollected.xp > 0);
            assertEquals(previousXp + recollected.xp, repository.rewards.xp());
            assertEquals(0, app.today.occurrences.collectReadyOccurrence(original.id).xp);
        } finally {
            database.close();
            context.deleteDatabase(name);
        }
    }

    @Test public void emptyCollapseExecutionDeferredByLaterReceivesItsFirstDueStep() {
        date = LocalDate.of(2026, 9, 14); // Monday
        var app = composition();
        TaskId taskId = app.catalog.definitions.create(new TaskDefinition("Routine", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", MissedOccurrenceMode.COLLAPSE,
                List.of(simpleScheduled(0, "Dienstag", 2, 0))));
        var preparation = app.currentDay(() -> { });
        preparation.prepare();
        Occurrence original = repository.today.openOccurrence(taskId);
        assertNotNull(original);
        assertTrue(repository.steps.occurrenceSteps(original.id).isEmpty());
        assertOrder(original);
        later(original); assertEquals(TaskSlot.MIDDAY, queue().get(0).slot);
        later(original); assertEquals(TaskSlot.EVENING, queue().get(0).slot);
        later(original); assertEquals(TaskSlot.LATER, queue().get(0).slot);
        later(original); assertTrue(queue().isEmpty());
        var holds = repository.placements.resumptions();
        assertEquals(1, holds.size());
        assertEquals(original.id, holds.get(0).ownerId());
        assertTrue(holds.get(0).isWholeExecution());
        assertEquals(date.plusDays(1), holds.get(0).resumeOn());
        assertTrue(repository.steps.occurrenceSteps(original.id).isEmpty());
        int previousXp = repository.rewards.xp();

        date = date.plusDays(1);
        preparation.prepare();
        assertEquals(original.id, repository.today.openOccurrence(taskId).id);
        assertOrder(original);
        assertEquals(TaskSlot.MORNING, queue().get(0).slot);
        var snapshots = repository.steps.occurrenceSteps(original.id);
        assertEquals(1, snapshots.size());
        OccurrenceStep first = snapshots.get(0);
        assertEquals("Dienstag", first.text);
        assertEquals(0, first.position);
        assertFalse(first.done);
        assertEquals(List.of(first.id), queue().get(0).task.steps.stream()
                .map(s -> s.id).collect(Collectors.toList()));
        String owner = ComboProgress.stepOwner(first.sourceTemplateId);
        var obligations = repository.openComboObligations(owner, TaskSlot.MORNING);
        assertEquals(1, obligations.size());
        assertEquals(original.id, obligations.get(0).occurrenceId);
        assertEquals(date, obligations.get(0).scheduledOn);
        assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).calendar.nextDueOn);

        preparation.prepare();
        assertEquals(original.id, repository.today.openOccurrence(taskId).id);
        assertEquals(List.of(first.id), repository.steps.occurrenceSteps(original.id).stream()
                .map(s -> s.id).collect(Collectors.toList()));
        assertEquals(List.of(obligations.get(0).id),
                repository.openComboObligations(owner, TaskSlot.MORNING).stream()
                        .map(o -> o.id).collect(Collectors.toList()));
        assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).calendar.nextDueOn);
        assertEquals(previousXp, repository.rewards.xp());
    }

    @Test public void retainedCollapseAppendsDuringWholeHoldWithoutShowingItEarly() {
        verifyLongCollapseHold(true);
    }

    @Test public void retainedCollapseAppendsDuringStepHoldAndShowsOtherWork() {
        verifyLongCollapseHold(false);
    }

    private void verifyLongCollapseHold(boolean whole) {
        date = LocalDate.of(2026, 9, 14); // Monday
        var app = composition();
        var definition = new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES, null, null, 4, null,
                "", MissedOccurrenceMode.COLLAPSE, List.of(
                new TaskStepDefinition(null, 0, "A", 1, 0,
                        StepPrescription.forAmount(StepAmount.setsReps(2, 8)), "A-Notiz", StepActivationKind.SCHEDULED),
                simpleScheduled(1, "C", 3, 0),
                simpleScheduled(2, "Intervall", 0, 2),
                simpleScheduled(3, "B", 2, 0),
                simpleScheduled(4, "D", 2, 0)));
        TaskId taskId = app.catalog.definitions.create(definition);
        var preparation = app.currentDay(() -> { });
        preparation.prepare();
        Occurrence original = repository.today.openOccurrence(taskId);
        var monday = repository.steps.occurrenceSteps(original.id);
        assertEquals(List.of("A", "C", "Intervall"),
                monday.stream().map(s -> s.text).collect(Collectors.toList()));
        String a = monday.get(0).id, c = monday.get(1).id, interval = monday.get(2).id;
        app.today.steps.recordRepetitionResult(a, 5);
        app.today.steps.toggleStep(c);
        // Model a persisted reordered list with gaps, not a malformed template definition.
        repository.transfers.relocateOccurrenceStep(a, original.id, 9);
        repository.transfers.relocateOccurrenceStep(c, original.id, 4);
        repository.transfers.relocateOccurrenceStep(interval, original.id, 6);
        LocalDate returnOn = date.plusDays(2);
        repository.placements.putResumption(
                TaskResumption.deferUntil(
                        TodayPlacement.Kind.OCCURRENCE, original.id, whole ? "" : a, returnOn), date);
        var existingBookingIds = repository.rewards.rewardBookings(original.id).stream()
                .map(b -> b.id).collect(Collectors.toSet());
        int previousXp = repository.rewards.xp();
        assertEquals(Integer.valueOf(3), repository.catalog.findTask(taskId).calendar.remainingCount);

        date = date.plusDays(1);
        preparation.prepare();
        var tuesday = repository.steps.occurrenceSteps(original.id);
        assertEquals(List.of(c, interval, a), tuesday.subList(0, 3).stream()
                .map(s -> s.id).collect(Collectors.toList()));
        assertEquals(List.of("C", "Intervall", "A", "B", "D"),
                tuesday.stream().map(s -> s.text).collect(Collectors.toList()));
        assertEquals(List.of(4, 6, 9, 10, 11),
                tuesday.stream().map(s -> s.position).collect(Collectors.toList()));
        assertTrue(tuesday.get(0).done);
        assertEquals("A-Notiz", tuesday.get(2).note);
        assertEquals(5, tuesday.get(2).repetitionProgress.results.get(0).repetitions);
        assertFalse(tuesday.get(3).done);
        assertFalse(tuesday.get(4).done);
        assertEquals(original.id, repository.today.openOccurrence(taskId).id);
        assertEquals(Integer.valueOf(2), repository.catalog.findTask(taskId).calendar.remainingCount);
        assertEquals(returnOn, repository.catalog.findTask(taskId).calendar.nextDueOn);
        if (whole) assertTrue(queue().isEmpty());
        else assertEquals(List.of(c, interval, tuesday.get(3).id, tuesday.get(4).id),
                queue().get(0).task.steps.stream().map(s -> s.id).collect(Collectors.toList()));

        var retainedIds = tuesday.stream().map(s -> s.id).collect(Collectors.toList());
        preparation.prepare();
        assertEquals(Integer.valueOf(2), repository.catalog.findTask(taskId).calendar.remainingCount);
        date = returnOn;
        preparation.prepare();
        assertEquals(original.id, queue().get(0).id);
        assertEquals(retainedIds, queue().get(0).task.steps.stream()
                .map(s -> s.id).collect(Collectors.toList()));
        assertEquals(retainedIds, repository.steps.occurrenceSteps(original.id).stream()
                .map(s -> s.id).collect(Collectors.toList()));
        assertEquals(Integer.valueOf(1), repository.catalog.findTask(taskId).calendar.remainingCount);
        assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).calendar.nextDueOn);
        assertEquals(previousXp, repository.rewards.xp());
        assertTrue(repository.rewards.rewardBookings(original.id).stream()
                .map(b -> b.id).collect(Collectors.toSet()).containsAll(existingBookingIds));
    }

    @Test public void alreadyDoneTemplateIsNotDuplicatedAndItsNextObligationKeepsExistingSemantics() {
        date = LocalDate.of(2026, 9, 14);
        var app = composition();
        TaskId taskId = app.catalog.definitions.create(new TaskDefinition("Routine", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", MissedOccurrenceMode.COLLAPSE, List.of(
                simpleScheduled(0, "A", 1, 0), simpleScheduled(1, "C", 3, 0),
                simpleScheduled(2, "B", 2, 0))));
        var preparation = app.currentDay(() -> { });
        preparation.prepare();
        Occurrence original = repository.today.openOccurrence(taskId);
        var monday = repository.steps.occurrenceSteps(original.id);
        String a = monday.get(0).id, c = monday.get(1).id;
        String owner = ComboProgress.stepOwner(monday.get(1).sourceTemplateId);
        var mondayObligation = repository.openComboObligations(owner, TaskSlot.MORNING).get(0);
        app.today.steps.toggleStep(c);
        assertTrue(repository.openComboObligations(owner, TaskSlot.MORNING).isEmpty());
        assertEquals(List.of(mondayObligation.id), repository.resolvedComboObligations(
                owner, TaskSlot.MORNING, original.id, date).stream().map(o -> o.id).collect(Collectors.toList()));
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, original.id, a));

        date = date.plusDays(1);
        preparation.prepare();
        var tuesday = repository.steps.occurrenceSteps(original.id);
        assertEquals(List.of("A", "C", "B"), tuesday.stream().map(s -> s.text).collect(Collectors.toList()));
        assertEquals(c, tuesday.get(1).id);
        assertTrue(tuesday.get(1).done);
        // Characterization of the pre-existing obligation policy; #504 owns its correction.
        var open = repository.openComboObligations(owner, TaskSlot.MORNING);
        assertEquals(1, open.size());
        var tuesdayObligation = open.get(0);
        assertEquals(date, tuesdayObligation.scheduledOn);
        assertEquals(original.id, tuesdayObligation.occurrenceId);
        assertNotEquals(mondayObligation.id, tuesdayObligation.id);
        assertNull(repository.rewards.comboDecayEvent(owner, date));
        app.today.steps.toggleStep(a);
        app.today.steps.toggleStep(tuesday.get(2).id);
        assertTrue(app.today.occurrences.collectReadyOccurrence(original.id).xp > 0);
        assertEquals(List.of(tuesdayObligation.id), repository.openComboObligations(
                owner, TaskSlot.MORNING).stream().map(o -> o.id).collect(Collectors.toList()));

        date = date.plusDays(1);
        preparation.prepare();
        var decay = repository.rewards.comboDecayEvent(owner, date);
        assertNotNull(decay);
        assertNotNull(decay.bookingId);
        assertEquals(List.of(tuesdayObligation.id), repository.openComboObligations(
                owner, TaskSlot.MORNING).stream().map(o -> o.id).collect(Collectors.toList()));
    }

    private static TaskStepDefinition simpleScheduled(int position, String title, int weekdays, int interval) {
        return new TaskStepDefinition(null, position, title, weekdays, interval,
                StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED);
    }

    @Test public void failedCollapseAppendRollsBackPreparationAndIndependentSettlementBeforeRetry() {
        date = LocalDate.of(2026, 9, 14);
        var context = ApplicationProvider.<android.content.Context>getApplicationContext();
        List<String> cancelled = new ArrayList<>();
        var scheduler = new TimerScheduler() {
            public boolean schedule(TimerSession session) { return true; }
            public void cancel(TimerSession session) { cancelled.add(session.id); }
            public boolean exactAlarmsAvailable() { return true; }
        };
        var timerClock = new TimerClock() {
            public Integer bootCount() { return 7; }
            public long elapsedRealtime() { return 100_000; }
            public long epochMillis() { return 105_000; }
        };
        var timers = new TimerManager(
                new RoomTimerSessionStore(database), scheduler,
                new TimerNotificationPublisher(context), timerClock,
                Runnable::run, new AndroidAppLogger());
        var app = new ApplicationUseCaseComposition(database, clock, new SystemMomentSource(),
                () -> "resume-" + (++sequence),
                de.thonktank.autosecretary.domain.repository.ComboPolicySource.defaults(), timers);
        var wakes = new java.util.concurrent.atomic.AtomicInteger();
        var preparation = app.currentDay(wakes::incrementAndGet);
        var partial = new TaskStepDefinition(null, 0, "Sätze", 0, 0,
                StepPrescription.forAmount(StepAmount.setsReps(2, 8)), "", StepActivationKind.SCHEDULED);
        TaskId independentId = app.catalog.definitions.create(new TaskDefinition("Andere Routine", null,
                TaskSlot.MIDDAY, Recurrence.DAILY, 1, 0, TimeOfDay.MIDDAY.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", List.of(partial)));
        TaskId retainedId = app.catalog.definitions.create(new TaskDefinition("Verschoben", null,
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES,
                null, null, 3, null, "", MissedOccurrenceMode.COLLAPSE, List.of(
                new TaskStepDefinition(null, 0, "A", 1, 0, partial.prescription, "", StepActivationKind.SCHEDULED),
                simpleScheduled(1, "B", 2, 0))));
        preparation.prepare();
        Occurrence independent = repository.today.openOccurrence(independentId);
        Occurrence retained = repository.today.openOccurrence(retainedId);
        String otherStep = repository.steps.occurrenceSteps(independent.id).get(0).id;
        String a = repository.steps.occurrenceSteps(retained.id).get(0).id;
        app.today.steps.recordRepetitionResult(otherStep, 4);
        app.today.steps.recordRepetitionResult(a, 5);
        timers.start(otherStep, "Timer", TimerSession.Kind.DURATION, 30);
        timers.start(a, "Timer", TimerSession.Kind.DURATION, 30);
        var timerStore = new RoomTimerSessionStore(database);
        var otherTimers = timerStore.forStep(otherStep);
        var retainedTimers = timerStore.forStep(a);
        assertEquals(2, otherTimers.size());
        assertEquals(2, retainedTimers.size());
        assertEquals(Set.of(TimerSession.Kind.REST, TimerSession.Kind.DURATION),
                otherTimers.stream().map(s -> s.kind).collect(Collectors.toSet()));
        assertEquals(Set.of(TimerSession.Kind.REST, TimerSession.Kind.DURATION),
                retainedTimers.stream().map(s -> s.kind).collect(Collectors.toSet()));
        var otherIds = otherTimers.stream().map(s -> s.id).collect(Collectors.toSet());
        assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, retained.id, a));
        int xp = repository.rewards.xp(), wakeCount = wakes.get();
        var oldBookings = repository.rewards.rewardBookings(independent.id).stream()
                .map(b -> b.id).collect(Collectors.toList());
        var retainedBookings = repository.rewards.rewardBookings(retained.id).stream()
                .map(b -> b.id).collect(Collectors.toList());
        var oldObligations = repository.rewards.openComboObligations().stream()
                .map(o -> o.id).collect(Collectors.toSet());

        date = date.plusDays(1);
        var sql = database.getOpenHelper().getWritableDatabase();
        for (String trigger : List.of(
                "BEFORE INSERT ON occurrence_steps WHEN NEW.occurrenceId='" + retained.id + "'",
                "BEFORE INSERT ON combo_obligations WHEN NEW.occurrenceId='" + retained.id + "'",
                "BEFORE UPDATE ON tasks WHEN OLD.id='" + retainedId.value + "' AND NEW.nextDueOn<>OLD.nextDueOn")) {
            sql.execSQL("CREATE TRIGGER reject_prepare " + trigger
                    + " BEGIN SELECT RAISE(ABORT,'reject prepare'); END");
            try {
                assertThrows(android.database.sqlite.SQLiteConstraintException.class, preparation::prepare);
                assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(independent.id).state);
                assertFalse(repository.steps.findOccurrenceStep(otherStep).done);
                assertEquals(4, repository.steps.findOccurrenceStep(otherStep).repetitionProgress.results.get(0).repetitions);
                assertEquals(oldBookings, repository.rewards.rewardBookings(independent.id).stream()
                        .map(b -> b.id).collect(Collectors.toList()));
                assertEquals(retainedBookings, repository.rewards.rewardBookings(retained.id).stream()
                        .map(b -> b.id).collect(Collectors.toList()));
                assertEquals(List.of(a), repository.steps.occurrenceSteps(retained.id).stream()
                        .map(s -> s.id).collect(Collectors.toList()));
                assertEquals(5, repository.steps.findOccurrenceStep(a).repetitionProgress.results.get(0).repetitions);
                assertEquals(oldObligations, repository.rewards.openComboObligations().stream()
                        .map(o -> o.id).collect(Collectors.toSet()));
                assertEquals(Integer.valueOf(2), repository.catalog.findTask(retainedId).calendar.remainingCount);
                assertEquals(date, repository.catalog.findTask(retainedId).calendar.nextDueOn);
                assertEquals(xp, repository.rewards.xp());
                assertEquals(otherTimers, timerStore.forStep(otherStep));
                assertEquals(retainedTimers, timerStore.forStep(a));
                assertTrue(cancelled.isEmpty());
                assertEquals(wakeCount, wakes.get());
            } finally {
                sql.execSQL("DROP TRIGGER reject_prepare");
            }
        }
        preparation.prepare();
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(independent.id).state);
        assertEquals(List.of("A", "B"), repository.steps.occurrenceSteps(retained.id).stream()
                .map(s -> s.text).collect(Collectors.toList()));
        assertEquals(Integer.valueOf(1), repository.catalog.findTask(retainedId).calendar.remainingCount);
        assertTrue(timerStore.forStep(otherStep).isEmpty());
        assertEquals(retainedTimers, timerStore.forStep(a));
        assertEquals(otherIds, new HashSet<>(cancelled));
        assertEquals(otherIds.size(), cancelled.size());
        assertEquals(wakeCount + 1, wakes.get());
        assertTrue(repository.rewards.xp() > xp);
        int settledXp = repository.rewards.xp();
        var insertedIds = repository.steps.occurrenceSteps(retained.id).stream()
                .map(s -> s.id).collect(Collectors.toList());
        preparation.prepare();
        assertEquals(settledXp, repository.rewards.xp());
        assertEquals(insertedIds, repository.steps.occurrenceSteps(retained.id).stream()
                .map(s -> s.id).collect(Collectors.toList()));
        assertEquals(Integer.valueOf(1), repository.catalog.findTask(retainedId).calendar.remainingCount);
        assertEquals(otherIds, new HashSet<>(cancelled));
        assertEquals(otherIds.size(), cancelled.size());
    }

    @Test public void wholeOccurrenceReturnsWithOriginalStepsAfterDayPlanning() {
        var occurrence = add("Verschieben", TaskSlot.MORNING, date);
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, null));
        var stored = database.todayPlacements().resumptions().get(0);
        assertEquals("", stored.stepId);
        assertEquals(date.plusDays(1).toString(), stored.resumeOn);
        assertTrue(queue().isEmpty());
        date = date.plusDays(1);
        composition().today.materializeDue.execute();
        assertEquals(occurrence.id, queue().get(0).id);
    }

    @Test public void endingManyStepsPrunesOnceAndReplayDoesNotRewriteSkippedSteps() {
        var app = composition();
        var task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of("Morgen", "A", "B", "C", "D")));
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, steps.get(0).id));

        for (int attempt = 0; attempt < 2; attempt++) {
            trace.run(() -> app.today.occurrences.endForToday(occurrence.id, date));
            var markers = repository.placements.resumptions();
            assertEquals(5, markers.size());
            assertEquals(4, markers.stream().filter(TaskResumption::isSkippedStep).count());
            assertTrue(markers.stream().anyMatch(row -> row.stepId().equals(steps.get(0).id)
                    && row.resumeOn().equals(date.plusDays(1))));
            assertEquals(attempt == 0 ? 1 : 0, sqlLog().stream()
                    .filter(sql -> sql.startsWith("delete from task_resumptions")).count());
            if (attempt > 0) assertFalse(sqlLog().stream().anyMatch(sql ->
                    sql.startsWith("insert") && sql.contains("task_resumptions")));
        }
    }

    @Test public void completionReadsOnlyItsOwnStepMarkersOnce() {
        var app = composition();
        var task = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of("Heute", "Morgen")));
        app.today.materializeDue.execute();
        var occurrence = repository.today.openOccurrence(task);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, steps.get(1).id));
        var other = add("Andere", TaskSlot.MORNING, date);
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, other.id, null));

        trace.run(() -> app.today.occurrences.completeOccurrence(occurrence.id));
        assertTrue(repository.steps.findOccurrenceStep(steps.get(0).id).done);
        assertFalse(repository.steps.findOccurrenceStep(steps.get(1).id).done);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertTrue(repository.placements.preservedOccurrenceIds().contains(other.id));
        assertScopedStepRead();

        date = date.plusDays(1);
        assertEquals(Set.of(other.id, occurrence.id), repository.placements.preservedOccurrenceIds());
        assertTrue(app.today.occurrences.collectReadyOccurrence(occurrence.id).bookings.isEmpty());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        app.today.occurrences.completeRemainingSteps(occurrence.id);
        trace.run(() -> assertTrue(app.today.occurrences.collectReadyOccurrence(occurrence.id).xp > 0));
        assertScopedStepRead();
        assertEquals(Set.of(other.id), repository.placements.preservedOccurrenceIds());
        assertEquals(1, sqlLog().stream().filter(sql -> sql.startsWith("select * from occurrence_steps")).count());
    }

    private void assertScopedStepRead() {
        var reads = sqlLog().stream().filter(sql -> sql.startsWith("select") && sql.contains("from task_resumptions"))
                .collect(Collectors.toList());
        assertEquals(reads.toString(), 1, reads.size());
        assertTrue(reads.toString(), reads.get(0).contains("ownerid=?"));
    }

    @Test public void completedDeferredAndSkippedStepsProjectAcrossDaysAndAwardXpOnce() {
        var context = ApplicationProvider.<android.content.Context>getApplicationContext();
        String name = "mixed-resumption";
        database.close();
        context.deleteDatabase(name);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        try {
            var app = composition();
            TaskId taskId = app.catalog.definitions.create(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                    Recurrence.ONCE, 1, 0, List.of("Erledigt", "Verschoben", "Übersprungen")));
            app.today.materializeDue.execute();
            Occurrence occurrence = repository.today.openOccurrence(taskId);
            List<OccurrenceStep> steps = repository.steps.occurrenceSteps(occurrence.id);
            String done = steps.get(0).id;
            String deferred = steps.get(1).id;
            String skipped = steps.get(2).id;

            app.today.steps.toggleStep(done);
            assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, deferred));
            var sql = database.getOpenHelper().getWritableDatabase();
            sql.execSQL("CREATE TRIGGER reject_harvest BEFORE INSERT ON reward_bookings WHEN NEW.target='HEAD' "
                    + "BEGIN SELECT RAISE(ABORT, 'reject harvest'); END");
            try {
                app.today.occurrences.endForToday(occurrence.id, date);
                fail("Expected the harvest booking to fail");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals(List.of(deferred), repository.placements.resumptions().stream()
                        .map(row -> row.stepId()).collect(Collectors.toList()));
                assertEquals(0, repository.rewards.xp());
            } finally {
                sql.execSQL("DROP TRIGGER reject_harvest");
            }
            var partial = app.today.occurrences.endForToday(occurrence.id, date);
            assertTrue(partial.xp > 0);
            assertTrue(app.today.occurrences.endForToday(occurrence.id, date).bookings.isEmpty());
            assertTrue(app.today.occurrences.completeOccurrence(occurrence.id).bookings.isEmpty());
            assertEquals(partial.xp, repository.rewards.xp());
            assertEquals(Map.of(deferred, date.plusDays(1).toString(), skipped, LocalDate.MAX.toString()),
                    database.todayPlacements().resumptions().stream().collect(Collectors.toMap(row -> row.stepId, row -> row.resumeOn)));

            var appMapper = DashboardTexts.projection((id, args) -> id == R.string.task_tomorrow ? "Morgen" : "Text");
            var widgetMapper = new WidgetDashboardMapper((id, args) -> "Text");
            Dashboard dashboard = repository.dashboard().execute(date);
            var overview = appMapper.mapOverview(dashboard, date);
            assertTrue(overview.openTasks.isEmpty());
            assertNull(widgetMapper.map(repository.dashboard().focus(date)).focus);
            var later = overview.otherTasks.get(0);
            assertEquals(occurrence.id, later.row.actionTarget.item.id);
            assertTrue(later.tomorrow);
            assertTrue(later.hasDeferredSteps);
            assertEquals(List.of(done, deferred), later.detail.steps.stream().map(step -> step.id)
                    .collect(Collectors.toList()));
            assertEquals("Morgen", later.detail.steps.get(1).amountLabel);

            database.close();
            date = date.plusDays(1);
            database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
            repository = new RoomRepositoryFixture(database);
            app = composition();
            app.today.settlePreviousPartialOccurrences.execute();
            app.today.materializeDue.execute();
            dashboard = repository.dashboard().execute(date);
            var focus = appMapper.mapOverview(dashboard, date).openTasks.get(0).detail;
            var widget = widgetMapper.map(repository.dashboard().focus(date)).focus;
            assertEquals(occurrence.id, focus.actionTarget.item.id);
            assertEquals(occurrence.id, widget.itemId);
            assertEquals(List.of(done, deferred), focus.steps.stream().map(step -> step.id).collect(Collectors.toList()));
            assertEquals(List.of(done, deferred), widget.steps.stream().map(step -> step.id).collect(Collectors.toList()));
            assertEquals("", focus.steps.get(1).amountLabel);
            assertTrue(focus.steps.get(0).done);
            assertTrue(widget.steps.get(0).done);
            assertFalse(focus.steps.get(1).done);
            assertFalse(widget.steps.get(1).done);
            assertEquals(partial.xp, repository.rewards.xp());

            assertTrue(app.today.occurrences.completeRemainingSteps(occurrence.id).xp > 0);
            assertTrue(app.today.occurrences.completeRemainingSteps(occurrence.id).bookings.isEmpty());
            assertFalse(repository.steps.findOccurrenceStep(skipped).done);
            var collected = app.today.occurrences.collectReadyOccurrence(occurrence.id);
            assertTrue(collected.xp > 0);
            assertEquals(partial.xp + collected.xp, repository.rewards.xp());
            assertEquals(OccurrenceState.HARVESTED_WITH_MISSED_STEPS, repository.today.findOccurrence(occurrence.id).state);
            var bookings = repository.rewards.rewardBookings(occurrence.id);
            assertEquals(List.of(done, deferred), bookings.stream()
                    .filter(booking -> booking.kind == RewardBooking.Kind.STEP_EARNED)
                    .map(booking -> booking.occurrenceStepId).collect(Collectors.toList()));
            assertTrue(app.today.occurrences.completeOccurrence(occurrence.id).bookings.isEmpty());
            assertTrue(app.today.occurrences.collectReadyOccurrence(occurrence.id).bookings.isEmpty());
            assertEquals(bookings.size(), repository.rewards.rewardBookings(occurrence.id).size());
            assertEquals(partial.xp + collected.xp, repository.rewards.xp());
        } finally {
            database.close();
            context.deleteDatabase(name);
        }
    }

    private ApplicationUseCaseComposition composition() {
        return new ApplicationUseCaseComposition(database, clock, () -> "resume-" + (++sequence),
                de.thonktank.autosecretary.domain.repository.ComboPolicySource.defaults());
    }

    private Occurrence add(String title, TaskSlot slot, LocalDate due) {
        TaskDefinition definition = new TaskDefinition(title, null, slot, Recurrence.ONCE,
                1, 0, 0, TaskBoundKind.FOREVER, null, null, null, null, "", Collections.emptyList());
        TaskId task = repository.definitions(clock, () -> "id-" + (++sequence)).create(definition);
        Occurrence occurrence = new Occurrence("occ-" + (++sequence), task, due, slot,
                OccurrenceState.OPEN, sequence, null);
        repository.today.insertOccurrence(occurrence); return occurrence;
    }
    private MoveTodayItem mover() { return composition().today.moveItem; }
    private void move(Occurrence value, MoveTodayItem.Action action) {
        assertTrue(mover().execute(TodayPlacement.Kind.OCCURRENCE, value.id, action));
    }
    private void later(Occurrence value) { move(value, MoveTodayItem.Action.LATER); }
    private List<TodayQueue.Entry> queue() { return TodayQueue.visible(repository.dashboard().execute(date), date); }
    private void assertOrder(Occurrence... expected) {
        assertEquals(Arrays.stream(expected).map(e -> e.id).collect(Collectors.toList()),
                queue().stream().map(e -> e.id).collect(Collectors.toList()));
    }
}
