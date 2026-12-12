package de.thonktank.autosecretary;

import static org.junit.Assert.*;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.domain.usecase.*;
import de.thonktank.autosecretary.presentation.DashboardUiMapper;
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
    private final List<String> sqlLog = new ArrayList<>();
    private Thread measuredThread;
    private LocalDate date = LocalDate.of(2026, 9, 12);
    private final Clock clock = new Clock() {
        public LocalDate today() { return date; }
        public LocalTime time() { return LocalTime.NOON; }
    };
    @Before public void setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries().setQueryCallback((sql, args) -> {
                    if (Thread.currentThread() == measuredThread && !sql.contains("room_table_modification_log"))
                        sqlLog.add(sql.toLowerCase(Locale.ROOT).replace("`", ""));
                }, Runnable::run).build();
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
                repository.catalog.putScheduleEntries(List.of(new TaskScheduleEntry(
                        "schedule-" + ids[i], taskId, TaskSlot.MORNING, i)));
                Occurrence row = new Occurrence(ids[i], taskId, date, TaskSlot.MORNING,
                        OccurrenceState.OPEN, i, null);
                repository.today.insertOccurrence(row);
                repository.placements.putTodayPlacement(new TodayPlacement(
                        TodayPlacement.Kind.OCCURRENCE, row.id, date, row.slot, i));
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
            assertEquals(c.id, new WidgetDashboardMapper((id, args) -> "text").map(data, date).focus.itemId);
            assertEquals(c.id, new DashboardUiMapper((id, args) -> "text").map(data, date).focus.actionTarget.item.id);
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
        measuredThread = Thread.currentThread();
        try {
            assertFalse(mover().drop(ck, bk, false));
            move(c, MoveTodayItem.Action.FIRST);
            assertFalse(mover().drop(ck, ak, false));
            assertFalse(mover().drop(ak, bk, true));
        } finally { measuredThread = null; }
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
        repository.placements.putTodayPlacement(new TodayPlacement(TodayPlacement.Kind.OCCURRENCE,
                future.id, date.plusDays(2), future.slot, Integer.MAX_VALUE));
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
                repository.catalog.putScheduleEntries(List.of(new TaskScheduleEntry("morning-" + i, id, TaskSlot.MORNING, i)));
                Occurrence row = new Occurrence("work-" + i, id, date, TaskSlot.MORNING, OccurrenceState.OPEN, i, null);
                repository.today.insertOccurrence(row);
                open.add(row);
            }
        });
        String first = "OCCURRENCE:" + open.get(0).id;
        String second = "OCCURRENCE:" + open.get(1).id;
        MoveTodayItem move = mover();

        measuredThread = Thread.currentThread();
        assertTrue(move.drop(first, second, true));
        measuredThread = null;
        assertEquals(size, placementWrites());
        Occurrence extra = add("Neue überfällige Aufgabe", TaskSlot.MORNING, date.minusDays(1));
        sqlLog.clear();
        measuredThread = Thread.currentThread();
        List<TodayQueue.Entry> oldReadPath = queue();
        measuredThread = null;
        long dashboardReads = reads();
        assertEquals(extra.id, oldReadPath.get(size).id);

        sqlLog.clear();
        measuredThread = Thread.currentThread();
        assertTrue(move.drop(first, second, false));
        measuredThread = null;
        assertEquals(sqlLog.toString(), 3L, placementWrites());
        long movementReads = reads();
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

    private long reads() {
        return sqlLog.stream().filter(sql -> sql.startsWith("select ") || sql.startsWith("with ")).count();
    }

    private long placementWrites() {
        return sqlLog.stream().filter(sql -> sql.startsWith("insert or replace into today_placements")).count();
    }

    @Test public void accumulatedBacklogCanBeDeferredButOnlyTheVisiblePrimaryCanBeReordered() {
        var definition = new TaskDefinition("Rückstand", null, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null, "",
                MissedOccurrenceMode.ACCUMULATE, List.of());
        TaskId id = composition().catalog.create.execute(definition);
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

        repository.today.updateOccurrence(oldest.endForToday(date));
        assertTrue(queue().isEmpty());
        assertFalse(mover().execute(TodayPlacement.Kind.OCCURRENCE, newest.id, MoveTodayItem.Action.HIDE));
        assertTrue(mover().tomorrow(TodayPlacement.Kind.OCCURRENCE, newest.id, null));
    }

    @Test public void priorityDropMovesTheDefinitionAndPreservesOtherPrioritySlots() {
        var a = add("A", TaskSlot.MORNING, date).taskId;
        var b = add("B", TaskSlot.MORNING, date).taskId;
        var c = add("C", TaskSlot.MORNING, date).taskId;
        var update = composition().catalog.update;
        update.setPriority(b, TaskPriority.HIGH);
        long bOrder = repository.catalog.findTask(b).catalogOrder;
        long first = repository.catalog.findTask(a).catalogOrder;
        update.reorderWithinPriority(c, b, false);
        assertEquals(first, repository.catalog.findTask(a).catalogOrder);
        update.reorderWithinPriority(c, a, false);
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
        assertEquals(c.id, new WidgetDashboardMapper((id, args) -> "text").map(data, date).focus.itemId);
        assertEquals(c.id, new DashboardUiMapper((id, args) -> "text").map(data, date).focus.actionTarget.item.id);
    }
    @Test public void singleItemTraversesEmptySectionsThenHidesUntilTomorrow() {
        Occurrence a = add("A", TaskSlot.MORNING, date.minusDays(2));
        later(a); assertEquals(TaskSlot.MIDDAY, queue().get(0).slot);
        later(a); assertEquals(TaskSlot.EVENING, queue().get(0).slot);
        later(a); assertEquals(TaskSlot.LATER, queue().get(0).slot);
        later(a); assertTrue(queue().isEmpty());
        repository = new RoomRepositoryFixture(database);
        assertTrue(queue().isEmpty());
        assertTrue(new DashboardUiMapper((id, args) -> "text").map(repository.dashboard().execute(date), date).focus == null);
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
            repository.today.updateOccurrence(b.complete(date));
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
        var taskId = app.catalog.create.execute(definition);
        app.today.materializeDue.execute();
        repository = new RoomRepositoryFixture(database);
        Occurrence occurrence = repository.today.openOccurrence(taskId);
        var steps = repository.steps.occurrenceSteps(occurrence.id);
        String first = steps.get(0).id, second = steps.get(1).id;
        app.today.recordRepetitionResult.execute(second, 5);
        if (later) {
            for (int section = 0; section < TaskSlot.values().length; section++) later(occurrence);
        } else {
            assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, whole ? "" : second));
        }
        if (!whole) {
            assertEquals(first, queue().get(0).task.steps.get(0).id);
            assertTrue(mover().execute(TodayPlacement.Kind.OCCURRENCE, occurrence.id, MoveTodayItem.Action.FIRST));
            app.today.toggleStep.execute(first);
            assertTrue(app.today.harvest.endForToday(occurrence.id, date).xp > 0);
            assertEquals(0, app.today.harvest.endForToday(occurrence.id, date).xp);
        }
        assertTrue(queue().isEmpty());
        assertFalse(mover().execute(TodayPlacement.Kind.OCCURRENCE, occurrence.id, MoveTodayItem.Action.FIRST));
        int previousXp = repository.today.xp();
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
        assertEquals(previousXp, repository.today.xp());
        var projection = new DashboardUiMapper((key, args) -> "Test")
                .map(repository.dashboard().execute(date), date);
        if (!whole) assertEquals(0, projection.focus.reward.resultXp);
        assertEquals(!whole, repository.steps.findOccurrenceStep(first).done);
        if (whole) app.today.toggleStep.execute(first);
        app.today.recordRepetitionResult.execute(second, 8);
        var finalReward = app.today.harvest.collectReady(occurrence.id);
        assertTrue(finalReward.xp > 0);
        assertEquals(0, app.today.harvest.collectReady(occurrence.id).xp);
        assertEquals(previousXp + finalReward.xp, repository.today.xp());
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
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
            TaskId taskId = app.catalog.create.execute(definition);
            app.currentDay(() -> { }).prepare();
            Occurrence original = repository.today.openOccurrence(taskId);
            var monday = repository.steps.occurrenceSteps(original.id);
            assertEquals(List.of("Montag"), monday.stream().map(s -> s.text).collect(Collectors.toList()));
            String first = monday.get(0).id;
            app.today.recordRepetitionResult.execute(first, 5);
            assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, original.id,
                    whole ? "" : first));
            assertTrue(queue().isEmpty());
            int previousXp = repository.today.xp();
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
            assertEquals(previousXp, repository.today.xp());
            assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).nextDueOn);
            var tuesday = repository.steps.occurrenceSteps(original.id);
            assertEquals(List.of("Montag", "Dienstag"),
                    tuesday.stream().map(s -> s.text).collect(Collectors.toList()));
            assertEquals(first, tuesday.get(0).id);
            OccurrenceStep second = tuesday.get(1);
            assertEquals("B", second.note);
            assertFalse(second.done);
            assertEquals(List.of(first, second.id), queue().get(0).task.steps.stream()
                    .map(s -> s.id).collect(Collectors.toList()));
            var obligations = repository.today.openComboObligations(
                    ComboProgress.stepOwner(second.sourceTemplateId), TaskSlot.MORNING);
            assertEquals(1, obligations.size());
            assertEquals(date, obligations.get(0).scheduledOn);
            assertEquals(original.id, obligations.get(0).occurrenceId);

            preparation.prepare();
            assertEquals(List.of(first, second.id), repository.steps.occurrenceSteps(original.id).stream()
                    .map(s -> s.id).collect(Collectors.toList()));
            assertEquals(date.plusDays(1), repository.catalog.findTask(taskId).nextDueOn);
            assertEquals(1, repository.today.openComboObligations(
                    ComboProgress.stepOwner(second.sourceTemplateId), TaskSlot.MORNING).size());
            assertEquals(previousXp, repository.today.xp());

            String owner = ComboProgress.stepOwner(second.sourceTemplateId);
            String obligationId = obligations.get(0).id;
            app.today.toggleStep.execute(second.id);
            assertTrue(repository.steps.findOccurrenceStep(second.id).done);
            assertTrue(repository.today.openComboObligations(owner, TaskSlot.MORNING).isEmpty());
            assertEquals(List.of(obligationId), repository.today.resolvedComboObligations(
                    owner, TaskSlot.MORNING, original.id, date).stream()
                    .map(o -> o.id).collect(Collectors.toList()));
            app.today.toggleStep.execute(second.id);
            assertFalse(repository.steps.findOccurrenceStep(second.id).done);
            assertEquals(List.of(obligationId), repository.today.openComboObligations(
                    owner, TaskSlot.MORNING).stream().map(o -> o.id).collect(Collectors.toList()));
            assertTrue(repository.today.resolvedComboObligations(
                    owner, TaskSlot.MORNING, original.id, date).isEmpty());
            assertEquals(previousXp, repository.today.xp());
            app.today.toggleStep.execute(second.id);
            app.today.recordRepetitionResult.execute(first, 8);
            var harvest = app.today.harvest.collectReady(original.id);
            assertTrue(harvest.xp > 0);
            assertEquals(previousXp + harvest.xp, repository.today.xp());
            assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(original.id).state);
            assertEquals(0, app.today.harvest.collectReady(original.id).xp);
            preparation.prepare();
            assertEquals(List.of(first, second.id), repository.steps.occurrenceSteps(original.id)
                    .stream().map(s -> s.id).collect(Collectors.toList()));
            assertEquals(previousXp + harvest.xp, repository.today.xp());
            assertTrue(repository.today.openComboObligations(owner, TaskSlot.MORNING).isEmpty());
        } finally {
            database.close();
            context.deleteDatabase(name);
        }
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

    @Test public void completedDeferredAndSkippedStepsProjectAcrossDaysAndAwardXpOnce() {
        var context = ApplicationProvider.<android.content.Context>getApplicationContext();
        String name = "mixed-resumption";
        database.close();
        context.deleteDatabase(name);
        database = Room.databaseBuilder(context, AppDatabase.class, name).allowMainThreadQueries().build();
        repository = new RoomRepositoryFixture(database);
        try {
            var app = composition();
            TaskId taskId = app.catalog.create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                    Recurrence.ONCE, 1, 0, List.of("Erledigt", "Verschoben", "Übersprungen")));
            app.today.materializeDue.execute();
            Occurrence occurrence = repository.today.openOccurrence(taskId);
            List<OccurrenceStep> steps = repository.steps.occurrenceSteps(occurrence.id);
            String done = steps.get(0).id;
            String deferred = steps.get(1).id;
            String skipped = steps.get(2).id;

            app.today.toggleStep.execute(done);
            assertTrue(app.today.moveItem.tomorrow(TodayPlacement.Kind.OCCURRENCE, occurrence.id, deferred));
            var sql = database.getOpenHelper().getWritableDatabase();
            sql.execSQL("CREATE TRIGGER reject_harvest BEFORE INSERT ON reward_bookings WHEN NEW.target='HEAD' "
                    + "BEGIN SELECT RAISE(ABORT, 'reject harvest'); END");
            try {
                app.today.harvest.endForToday(occurrence.id, date);
                fail("Expected the harvest booking to fail");
            } catch (android.database.sqlite.SQLiteConstraintException expected) {
                assertEquals(List.of(deferred), repository.placements.resumptions().stream()
                        .map(row -> row.stepId()).collect(Collectors.toList()));
                assertEquals(0, repository.today.xp());
            } finally {
                sql.execSQL("DROP TRIGGER reject_harvest");
            }
            var partial = app.today.harvest.endForToday(occurrence.id, date);
            assertTrue(partial.xp > 0);
            assertTrue(app.today.harvest.endForToday(occurrence.id, date).bookings.isEmpty());
            assertTrue(app.today.complete.execute(occurrence.id).bookings.isEmpty());
            assertEquals(partial.xp, repository.today.xp());
            assertEquals(Map.of(deferred, date.plusDays(1).toString(), skipped, LocalDate.MAX.toString()),
                    database.todayPlacements().resumptions().stream().collect(Collectors.toMap(row -> row.stepId, row -> row.resumeOn)));

            var appMapper = new DashboardUiMapper((id, args) -> id == R.string.task_tomorrow ? "Morgen" : "Text");
            var widgetMapper = new WidgetDashboardMapper((id, args) -> "Text");
            Dashboard dashboard = repository.dashboard().execute(date);
            assertNull(appMapper.map(dashboard, date).focus);
            assertNull(widgetMapper.map(dashboard, date).focus);
            var later = appMapper.mapOverview(dashboard, date).otherTasks.get(0);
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
            var focus = appMapper.map(dashboard, date).focus;
            var widget = widgetMapper.map(dashboard, date).focus;
            assertEquals(occurrence.id, focus.actionTarget.item.id);
            assertEquals(occurrence.id, widget.itemId);
            assertEquals(List.of(done, deferred), focus.steps.stream().map(step -> step.id).collect(Collectors.toList()));
            assertEquals(List.of(done, deferred), widget.steps.stream().map(step -> step.id).collect(Collectors.toList()));
            assertEquals("", focus.steps.get(1).amountLabel);
            assertTrue(focus.steps.get(0).done);
            assertTrue(widget.steps.get(0).done);
            assertFalse(focus.steps.get(1).done);
            assertFalse(widget.steps.get(1).done);
            assertEquals(partial.xp, repository.today.xp());

            assertTrue(app.today.completeRemainingSteps.execute(occurrence.id).xp > 0);
            assertTrue(app.today.completeRemainingSteps.execute(occurrence.id).bookings.isEmpty());
            assertFalse(repository.steps.findOccurrenceStep(skipped).done);
            var collected = app.today.harvest.collectReady(occurrence.id);
            assertTrue(collected.xp > 0);
            assertEquals(partial.xp + collected.xp, repository.today.xp());
            assertEquals(OccurrenceState.HARVESTED_WITH_MISSED_STEPS, repository.today.findOccurrence(occurrence.id).state);
            var bookings = repository.today.rewardBookings(occurrence.id);
            assertEquals(List.of(done, deferred), bookings.stream()
                    .filter(booking -> booking.kind == RewardBooking.Kind.STEP_EARNED)
                    .map(booking -> booking.occurrenceStepId).collect(Collectors.toList()));
            assertTrue(app.today.complete.execute(occurrence.id).bookings.isEmpty());
            assertTrue(app.today.harvest.collectReady(occurrence.id).bookings.isEmpty());
            assertEquals(bookings.size(), repository.today.rewardBookings(occurrence.id).size());
            assertEquals(partial.xp + collected.xp, repository.today.xp());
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
        TaskId task = new CreateTask(repository.catalog, repository.steps, repository.today,
                repository.transactions, clock, () -> "id-" + (++sequence)).execute(definition);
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
