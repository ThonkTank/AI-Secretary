package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import de.thonktank.autosecretary.data.local.StatsEntity;
import de.thonktank.autosecretary.domain.model.ComboDecayTrigger;
import de.thonktank.autosecretary.domain.model.ComboPolicy;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceState;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.RestTimerPolicy;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardReceipt;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepPrescription;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskScheduleEntry;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.testing.MidnightClock;
import de.thonktank.autosecretary.testing.StepTestFixtures;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = android.app.Application.class)
public final class CompletionRoomTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 18);
    private final MutableClock clock = new MutableClock(TODAY);
    @Rule public final ExecutionDatabase db = new ExecutionDatabase();
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private int id;

    @Before public void setUp() {
        repository = db.repository;
        app = db.app(clock, this::nextId);
    }

    @Test public void agendaKeepsExecutionAndConditionIdentitiesWithoutLoadingHistory() {
        var occurrence = dailyRoutine("Routine", "Schritt");
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, List.of(), true, "Fertig");
        var reader = app.today.loadDashboard;
        var focus = reader.focus(TODAY);
        assertEquals(occurrence.id, focus.first.id);
        assertEquals("Schritt", focus.first.steps.get(0).title);
        assertEquals("Vorhaben", focus.afterTitle);
        app.today.occurrences.completeOccurrence(occurrence.id);
        var remaining = reader.agenda(TODAY).items;
        assertEquals(1, remaining.size());
        assertTrue(remaining.get(0).terminal);
        assertEquals("TASK:" + remaining.get(0).taskId.value, remaining.get(0).key);
    }

    @Test public void conditionIdentityBookingAndHistoryShareTheCommandDay() {
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, List.of(), true, "Fertig");
        var task = repository.catalog.allTasks().get(0);
        var commands = db.app(new MidnightClock(TODAY), this::nextId).today;
        var receipt = commands.occurrences.closeCondition(task.id);
        var closed = repository.allOccurrences().get(0);
        assertEquals("condition:" + task.id.value + ":" + TODAY, closed.id);
        assertEquals(TODAY, closed.scheduledOn);
        assertEquals(TODAY, closed.completedOn);
        assertEquals(TODAY, receipt.bookings.get(0).bookedOn);
        assertEquals(TODAY, repository.catalog.findTask(task.id).lastCompletedOn);
        assertTrue(commands.occurrences.undoOccurrence(closed.id).bookings.isEmpty());
        assertTrue(repository.catalog.findTask(task.id).conditionDone);
    }

    @Test public void undoReopensTheObligationOnTheDayItValidated() {
        var occurrence = dailyRoutine("Routine", "Schritt");
        app.today.occurrences.completeOccurrence(occurrence.id);
        var owner = ComboProgress.taskOwner(occurrence.taskId);
        var resolved = repository.resolvedComboObligations(owner, occurrence.slot, occurrence.id, TODAY);
        assertEquals(1, resolved.size());
        var commands = db.app(new MidnightClock(TODAY), this::nextId).today;
        var reversal = commands.occurrences.undoOccurrence(occurrence.id);
        assertEquals(TODAY, reversal.bookings.get(0).bookedOn);
        assertTrue(repository.resolvedComboObligations(owner, occurrence.slot, occurrence.id, TODAY).isEmpty());
        assertEquals(List.of(resolved.get(0).id), repository.openComboObligations(owner, occurrence.slot)
                .stream().map(row -> row.id).toList());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
    }

    @Test public void zeroResultClosesOnTheDayOfTheStep() {
        var occurrence = dailyRoutine("Routine");
        repository.steps.insertOccurrenceSteps(List.of(StepTestFixtures.occurrence("zero", occurrence.id,
                0, "Satz", false, StepAmount.setsReps(1, 10), "", List.of(), null, "owner")));
        var commands = db.app(new MidnightClock(TODAY), this::nextId).today;
        commands.steps.recordRepetitionResult("zero", 0);
        assertEquals(TODAY, repository.today.findOccurrence(occurrence.id).completedOn);
        assertEquals(TODAY, repository.catalog.findTask(occurrence.taskId).lastCompletedOn);
        assertEquals(0, repository.rewards.xp());
    }

    @Test public void sharedCommandsUseSelectedGainExceptForExplicitConditionClosure() {
        var selected = db.app(clock, this::nextId,
                () -> new ComboPolicy(5, 1, ComboDecayTrigger.DAILY_OVERDUE)).today;
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, Collections.emptyList(), true,
                "Vertrag unterschrieben");
        Task condition = repository.catalog.allTasks().get(0);
        RewardReceipt closed = selected.occurrences.closeCondition(condition.id);
        assertEquals(ComboPolicy.DEFAULT_GAIN_POINTS, closed.comboPointDelta);

        Occurrence routine = dailyRoutine("Routine", "Schritt");
        var step = repository.steps.occurrenceSteps(routine.id).get(0);
        assertEquals(5, selected.steps.toggleStep(step.id).comboPointDelta);
        assertEquals(5, selected.occurrences.harvestOccurrence(routine.id).comboPointDelta);
        assertEquals(-5, selected.occurrences.undoOccurrence(routine.id).comboPointDelta);
    }

    @Test public void batchCarriesSharedAccountForwardInStepOrderAndRetainsLegacyActuals() {
        var occurrence = dailyRoutine("Routine");
        var amount = StepAmount.setsReps(2, 10);
        repository.steps.insertOccurrenceSteps(List.of(
                StepTestFixtures.occurrence("first", occurrence.id, 0, "A", false,
                        StepAmount.none(), "", List.of(), null, "shared"),
                StepTestFixtures.occurrence("second", occurrence.id, 1, "B", false,
                        amount, "", List.of(10), null, "shared"),
                StepTestFixtures.occurrence("legacy", occurrence.id, 2, "C", false,
                        amount, "", List.of(1200), null, "other")));

        var receipt = app.today.occurrences.completeRemainingSteps(occurrence.id);

        assertEquals(List.of(10, 15, 605), receipt.bookings.stream().map(row -> row.xpDelta).toList());
        assertEquals(4, repository.rewards.combo("shared").points);
        assertEquals(List.of(1200, 10), repository.steps.findOccurrenceStep("legacy").repetitionProgress.repetitions());
        assertTrue(app.today.occurrences.completeRemainingSteps(occurrence.id).bookings.isEmpty());
        assertEquals(4, repository.rewards.combo("shared").points);
    }

    @Test public void completionUndoAndRecompletionUseExactImmutableBookingsAndSchedule() {
        Occurrence occurrence = dailyRoutine("Routine", "Eins", "Zwei");
        OccurrenceStep first = repository.steps.occurrenceSteps(occurrence.id).get(0);
        repository.rewards.putCombo(new ComboProgress(first.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP, 6, TODAY));
        repository.rewards.putCombo(new ComboProgress(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.taskId, ComboProgress.Kind.TASK, 3, TODAY));

        RewardReceipt completed = app.today.occurrences.completeOccurrence(occurrence.id);

        assertEquals(3, completed.bookings.size());
        assertEquals(1, completed.bookings.stream().map(value -> value.transactionId)
                .distinct().count());
        assertEquals(70, repository.rewards.xp());
        assertEquals(OccurrenceState.COMPLETED,
                repository.today.findOccurrence(occurrence.id).state);
        assertEquals(TODAY.plusDays(1), repository.catalog.findTask(occurrence.taskId).calendar.nextDueOn);
        assertEquals(3, repository.rewards.rewardBookings(occurrence.id).size());

        RewardReceipt undone = app.today.occurrences.undoOccurrence(occurrence.id);

        assertEquals(RewardBooking.Kind.REVERSAL, undone.bookings.get(0).kind);
        assertEquals(completed.bookings.get(2).id, undone.bookings.get(0).reversesBookingId);
        assertEquals(-70, undone.xp);
        assertEquals(0, repository.rewards.xp());
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(TODAY.plusDays(1), repository.catalog.findTask(occurrence.taskId).calendar.nextDueOn);
        assertTrue(repository.steps.findOccurrenceStep(first.id).done);
        assertEquals(4, repository.rewards.rewardBookings(occurrence.id).size());
        assertEquals(0, app.today.occurrences.undoOccurrence(occurrence.id).xp);

        RewardReceipt recompleted = app.today.occurrences.completeOccurrence(occurrence.id);
        assertEquals(70, recompleted.xp);
        assertNotEquals(completed.transactionId, recompleted.transactionId);
        assertEquals(70, repository.rewards.xp());
        assertEquals(5, repository.rewards.rewardBookings(occurrence.id).size());
    }

    @Test public void recurringUndoAndRecompletionWriteOnlyChangedTaskProjection() {
        Occurrence occurrence = dailyRoutine("Routine", "Schritt");
        countTaskWrites();

        app.today.occurrences.completeOccurrence(occurrence.id);
        Task completed = repository.catalog.findTask(occurrence.taskId);
        assertEquals(1, taskWrites());
        assertEquals(TODAY, completed.lastScheduledOn);
        assertEquals(TODAY, completed.lastCompletedOn);
        assertTrue(completed.hasCompletedOccurrence);
        assertFalse(completed.archived);

        app.today.occurrences.undoOccurrence(occurrence.id);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(1, taskWrites());
        app.today.occurrences.completeOccurrence(occurrence.id);
        assertEquals(OccurrenceState.COMPLETED, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(1, taskWrites());

        app.today.occurrences.undoOccurrence(occurrence.id);
        clock.set(TODAY.plusDays(1));
        app.today.occurrences.completeOccurrence(occurrence.id);
        Task later = repository.catalog.findTask(occurrence.taskId);
        assertEquals(2, taskWrites());
        assertEquals(TODAY, later.lastScheduledOn);
        assertEquals(TODAY.plusDays(1), later.lastCompletedOn);
        assertEquals(completed.calendar.nextDueOn, later.calendar.nextDueOn);
    }

    @Test public void onceCompletionAndUndoStillWriteArchiveTransitions() {
        create("Einmalig", TaskSlot.MORNING, Recurrence.ONCE, List.of("Schritt"), false, "");
        app.today.materializeDue.execute();
        Occurrence occurrence = repository.today.openOccurrences().get(0);
        countTaskWrites();

        app.today.occurrences.completeOccurrence(occurrence.id);
        assertTrue(repository.catalog.findTask(occurrence.taskId).archived);
        assertEquals(1, taskWrites());
        app.today.occurrences.undoOccurrence(occurrence.id);
        assertFalse(repository.catalog.findTask(occurrence.taskId).archived);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(2, taskWrites());
    }

    @Test public void stepUndoKeepsOtherRewardsAndCanBeAppliedOnlyOnce() {
        Occurrence occurrence = dailyRoutine("Training", "Mobilisieren");
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);
        RewardReceipt earned = app.today.steps.toggleStep(step.id);
        assertEquals(10, earned.xp);
        assertTrue(repository.steps.findOccurrenceStep(step.id).done);

        RewardReceipt reversed = app.today.steps.toggleStep(step.id);
        assertEquals(-10, reversed.xp);
        assertEquals(earned.bookings.get(0).id, reversed.bookings.get(0).reversesBookingId);
        assertFalse(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(2, repository.rewards.rewardBookings(occurrence.id).size());
        assertEquals(10, app.today.steps.toggleStep(step.id).xp);
        assertEquals(10, repository.rewards.rewardBookings(occurrence.id).stream()
                .mapToInt(value -> value.xpDelta).sum());
    }

    @Test public void arbitraryTodayConditionUndoReopensTheConditionAndProjection() {
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, Collections.emptyList(), true,
                "Vertrag unterschrieben");
        Task task = repository.catalog.allTasks().get(0);
        countTaskWrites();

        RewardReceipt closed = app.today.occurrences.closeCondition(task.id);
        Occurrence occurrence = repository.occurrences(task.id).get(0);
        assertEquals(10, closed.xp);
        assertTrue(repository.catalog.findTask(task.id).conditionDone);
        assertTrue(repository.catalog.findTask(task.id).archived);
        assertEquals(2, taskWrites());

        RewardReceipt undone = app.today.occurrences.undoOccurrence(occurrence.id);
        Task reopened = repository.catalog.findTask(task.id);
        assertEquals(-10, undone.xp);
        assertFalse(reopened.conditionDone);
        assertFalse(reopened.archived);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(occurrence.id).state);
        assertEquals(3, taskWrites());
    }

    @Test public void transactionRollbackRestoresEveryProjectionAndLedgerEntry() {
        Occurrence occurrence = dailyRoutine("Rollback", "Schritt");
        OccurrenceStep step = repository.steps.occurrenceSteps(occurrence.id).get(0);

        var failure = assertThrows(IllegalStateException.class, () -> app.transactions.inTransaction(() -> {
            app.today.steps.toggleStep(step.id);
            assertTrue(repository.steps.findOccurrenceStep(step.id).done);
            assertFalse(repository.rewards.rewardBookings(occurrence.id).isEmpty());
            db.database.rewards().putStats(new StatsEntity(99));
            assertEquals(99, repository.rewards.xp());
            throw new IllegalStateException("rollback");
        }));
        assertEquals("rollback", failure.getMessage());

        assertFalse(repository.steps.findOccurrenceStep(step.id).done);
        assertEquals(0, repository.rewards.xp());
        assertTrue(repository.rewards.rewardBookings(occurrence.id).isEmpty());
        assertTrue(db.database.rewards().allCombos().isEmpty());
    }

    @Test public void rolloverCreatesTodaysInstanceWithUnfinishedAndFreshStepsOnce() {
        Occurrence yesterday = dailyRoutine("Tagesroutine", "Duschen", "Anziehen");
        OccurrenceStep finished = repository.steps.occurrenceSteps(yesterday.id).get(0);
        app.today.steps.toggleStep(finished.id);

        clock.set(TODAY.plusDays(1));
        app.today.materializeDue.execute();

        assertEquals(OccurrenceState.MISSED, repository.today.findOccurrence(yesterday.id).state);
        List<Occurrence> open = repository.today.openOccurrences();
        assertEquals(1, open.size());
        assertEquals(TODAY.plusDays(1), open.get(0).scheduledOn);
        assertEquals(Arrays.asList("Anziehen", "Duschen"), texts(open.get(0).id));
        assertEquals(0, repository.rewards.rewardBookings(open.get(0).id).size());
        app.today.materializeDue.execute();
        assertEquals(1, repository.today.openOccurrences().size());
        assertEquals(2, repository.steps.occurrenceSteps(open.get(0).id).size());
    }

    @Test public void partialHarvestClosesOccurrenceAndCarriesOpenStepNextDay() {
        Occurrence yesterday = dailyRoutine("Teilernte", "Erster", "Zweiter");
        OccurrenceStep finished = repository.steps.occurrenceSteps(yesterday.id).get(0);
        app.today.steps.toggleStep(finished.id);

        assertEquals(10, app.today.occurrences.harvestOccurrence(yesterday.id).xp);
        assertEquals(OccurrenceState.HARVESTED_WITH_MISSED_STEPS,
                repository.today.findOccurrence(yesterday.id).state);
        assertEquals(10, repository.rewards.xp());

        clock.set(TODAY.plusDays(1));
        app.today.materializeDue.execute();
        assertEquals(1, repository.today.openOccurrences().size());
        assertEquals(Arrays.asList("Zweiter", "Erster"),
                texts(repository.today.openOccurrences().get(0).id));
        OccurrenceStep carried = repository.steps.occurrenceSteps(
                repository.today.openOccurrences().get(0).id).get(0);
        assertEquals(yesterday.id, carried.originOccurrenceId);
        assertEquals(de.thonktank.autosecretary.domain.model.CarryForwardReason.UNFINISHED_STEP,
                carried.carryForwardReason);
    }

    @Test public void carryForwardKeepsUniqueTemplateMetadataThroughDashboardMapping() {
        StepPrescription bodyweight = new StepPrescription(StepAmount.setsReps(3, 12),
                RestTimerPolicy.inherit());
        List<TaskStepDefinition> definitions = Arrays.asList(
                de.thonktank.autosecretary.testing.StepTestFixtures.definition(
                        "machine-template", 0, "Brustpresse", 0, 0, StepAmount.none(),
                        "23 kg, Sitz 2", StepActivationKind.SCHEDULED),
                new TaskStepDefinition("roman-template", 1, "Römische Liege", 0, 0,
                        bodyweight, "", StepActivationKind.SCHEDULED));
        TaskDefinition definition = new TaskDefinition("Gym", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", definitions);
        TaskId taskId = app.catalog.definitions.create(definition);
        app.today.materializeDue.execute();
        Occurrence first = repository.today.openOccurrences().get(0);
        OccurrenceStep machine = repository.steps.occurrenceSteps(first.id).get(0);
        app.today.steps.toggleStep(machine.id);

        clock.set(TODAY.plusDays(1));
        app.today.materializeDue.execute();
        Occurrence current = repository.today.openOccurrences().get(0);
        List<OccurrenceStep> carried = repository.steps.occurrenceSteps(current.id);
        OccurrenceStep roman = carried.stream()
                .filter(value -> "roman-template".equals(value.sourceTemplateId))
                .findFirst().orElseThrow();
        OccurrenceStep freshMachine = carried.stream()
                .filter(value -> "machine-template".equals(value.sourceTemplateId))
                .findFirst().orElseThrow();

        assertEquals("", roman.note);
        assertEquals(first.id, roman.originOccurrenceId);
        assertEquals("23 kg, Sitz 2", freshMachine.note);
        Dashboard dashboard = app.today.loadDashboard.execute(clock.today());
        de.thonktank.autosecretary.domain.model.DashboardTask mapped = dashboard.tasks.stream()
                .filter(value -> value.task.id.equals(taskId)).findFirst().orElseThrow();
        assertEquals("", mapped.steps.stream()
                .filter(value -> "roman-template".equals(value.sourceTemplateId))
                .findFirst().orElseThrow().note);
        assertEquals("23 kg, Sitz 2", mapped.steps.stream()
                .filter(value -> "machine-template".equals(value.sourceTemplateId))
                .findFirst().orElseThrow().note);
    }

    @Test(timeout = 10_000L)
    public void dashboardRemainsDeterministicUnderManyTasksStepsCombosAndHistory() {
        final int taskCount = 240;
        final int historyPerTask = 20;
        db.database.runInTransaction(() -> seedHistory(taskCount, historyPerTask));

        Dashboard dashboard = app.today.loadDashboard.execute(TODAY);

        assertEquals(taskCount, dashboard.tasks.size());
        assertEquals(taskCount, dashboard.combos.size());
        assertEquals(taskCount * (historyPerTask + 1), repository.allOccurrences().size());
        assertEquals(12, dashboard.tasks.get(0).steps.size());
    }

    private void seedHistory(int taskCount, int historyPerTask) {
        var occurrences = new ArrayList<Occurrence>();
        var steps = new ArrayList<OccurrenceStep>();
        for (int taskIndex = 0; taskIndex < taskCount; taskIndex++) {
            TaskId taskId = TaskId.of("stress-task-" + taskIndex);
            TaskSlot slot = TaskSlot.values()[taskIndex % TaskSlot.values().length];
            Task task = Task.restore(taskId, "Aufgabe " + taskIndex, Recurrence.DAILY,
                    1, 0, false, "", false, false, TODAY, null, null, TODAY, taskIndex,
                    false, null, TaskBoundKind.FOREVER, null, null, null, null, "");
            repository.catalog.insertTask(task);
            repository.catalog.insertScheduleEntries(Collections.singletonList(
                    new TaskScheduleEntry(
                            "stress-schedule-" + taskIndex, taskId, slot, taskIndex + 1L)));
            for (int history = 0; history < historyPerTask; history++) {
                LocalDate date = TODAY.minusDays(history + 1L);
                occurrences.add(new Occurrence(taskId.value + "-history-" + history,
                        taskId, date, slot, OccurrenceState.COMPLETED, history, date));
            }
            Occurrence open = new Occurrence(taskId.value + "-open", taskId, TODAY, slot,
                    OccurrenceState.OPEN, taskIndex, null);
            occurrences.add(open);
            for (int step = 0; step < 12; step++)
                steps.add(StepTestFixtures.occurrence(
                        open.id + "-step-" + step, open.id, step, "Schritt " + step, false));
            repository.rewards.putCombo(new ComboProgress(ComboProgress.taskOwner(taskId), taskId,
                    ComboProgress.Kind.TASK, taskIndex % 8, TODAY));
        }

        repository.today.insertOccurrences(occurrences);
        repository.steps.insertOccurrenceSteps(steps);
    }

    @Test public void aCarryKeepsOnlyItsOwnOneOffOpenInASharedBatch() {
        var once = TaskDefinition.basic("Einmalig", TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of());
        var carried = TaskId.of("carried");
        var spent = TaskId.of("spent");
        var yesterday = TODAY.minusDays(1);
        for (var id : List.of(carried, spent)) {
            repository.catalog.insertTask(Task.create(id, once, yesterday, 1).afterPlanning(null, 1));
            repository.catalog.insertScheduleEntries(List.of(new TaskScheduleEntry(id.value, id, TaskSlot.MORNING, 1)));
        }
        repository.today.insertOccurrence(new Occurrence("old", carried, yesterday, OccurrenceState.OPEN, 1, null));
        var plan = app.today.materializeDue;
        assertTrue(plan.execute());
        assertFalse(repository.catalog.findTask(carried).archived);
        assertTrue(repository.catalog.findTask(spent).archived);
        assertEquals(OccurrenceState.MISSED, repository.today.findOccurrence("old").state);
        assertEquals(TODAY, repository.today.openOccurrence(carried).scheduledOn);
        assertFalse(plan.execute());
    }

    @Test public void endDayWithZeroXpReopensAndCarriesAnUnfinishedOneOffExactlyOnce() {
        create("Anrufen", TaskSlot.MORNING, Recurrence.ONCE, List.of(), false, "");
        var plan = app.today.materializeDue;
        plan.execute();
        Occurrence original = repository.today.openOccurrences().get(0);
        var harvest = app.today.occurrences;
        harvest.endForToday(original.id, TODAY);
        assertTrue(repository.rewards.rewardBookings(original.id).isEmpty());
        assertFalse(repository.catalog.findTask(original.taskId).archived);
        app.today.occurrences.undoOccurrence(original.id);
        assertEquals(OccurrenceState.OPEN, repository.today.findOccurrence(original.id).state);
        harvest.endForToday(original.id, TODAY);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        plan.execute();
        assertEquals(1, repository.today.openOccurrences().size());
        assertEquals(clock.today(), repository.today.openOccurrences().get(0).scheduledOn);
    }

    @Test public void endDayCreditsOnlyEarnedXpAndCarriesOnlyOpenSteps() {
        create("Routine", TaskSlot.MORNING, Recurrence.ONCE, List.of("Erledigt", "Offen"), false, "");
        var plan = app.today.materializeDue;
        plan.execute();
        Occurrence original = repository.today.openOccurrences().get(0);
        var first = repository.steps.occurrenceSteps(original.id).get(0);
        int earned = app.today.steps.toggleStep(first.id).xp;
        assertTrue(earned > 0);
        var harvest = app.today.occurrences;
        harvest.endForToday(original.id, TODAY);
        harvest.endForToday(original.id, TODAY);
        assertEquals(earned, repository.rewards.xp());
        app.today.occurrences.undoOccurrence(original.id);
        assertEquals(0, repository.rewards.xp());
        assertTrue(repository.steps.findOccurrenceStep(first.id).done);
        harvest.endForToday(original.id, TODAY);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        plan.execute();
        assertEquals(1, repository.today.openOccurrences().size());
        assertEquals(List.of("Offen"), texts(repository.today.openOccurrences().get(0).id));
        assertEquals(earned, repository.rewards.xp());
    }

    @Test public void endDayCarriesAccumulatedRemainderOnceAcrossSuccessiveDays() {
        TaskDefinition basic = TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Erledigt", "Offen"));
        TaskDefinition accumulating = new TaskDefinition(basic.title, null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", de.thonktank.autosecretary.domain.model.MissedOccurrenceMode.ACCUMULATE,
                basic.steps);
        TaskId task = app.catalog.definitions.create(accumulating);
        var plan = app.today.materializeDue;
        plan.execute();
        Occurrence oldest = repository.today.earliestOpenOccurrence(task);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        var first = repository.steps.occurrenceSteps(oldest.id).get(0);
        int earned = app.today.steps.toggleStep(first.id).xp;
        assertFalse(app.today.settlePreviousPartialOccurrences.execute());
        assertEquals(0, repository.rewards.xp());
        app.today.occurrences.endForToday(oldest.id, clock.today());
        assertEquals(1, openCount(task));
        for (int elapsed = 2; elapsed <= 3; elapsed++) {
            clock.set(TODAY.plusDays(elapsed));
            plan.execute();
            plan.execute();
            assertEquals(elapsed + 1, openCount(task));
            Occurrence carried = repository.today.earliestOpenOccurrence(task);
            assertEquals(TODAY, carried.scheduledOn);
            assertEquals("carry:" + oldest.id, carried.sourceKey);
            assertEquals(List.of("Offen"), texts(carried.id));
            assertEquals(earned, repository.rewards.xp());
        }
    }

    @Test public void oldDueDateDoesNotSettleTodaysPartialSetUntilTomorrow() {
        var queued = new TaskDefinition("Rückstand", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", de.thonktank.autosecretary.domain.model.MissedOccurrenceMode.ACCUMULATE,
                List.of(StepTestFixtures.definition(null, 0, "Sätze", 0, StepAmount.setsReps(3, 10), "")));
        TaskId task = app.catalog.definitions.create(queued);
        var plan = app.today.materializeDue;
        plan.execute();
        var oldest = repository.today.earliestOpenOccurrence(task);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        var step = repository.steps.occurrenceSteps(oldest.id).get(0);
        app.today.steps.recordRepetitionResult(step.id, 5);
        var settlement = app.today.settlePreviousPartialOccurrences;
        assertFalse(settlement.execute());
        assertFalse(repository.steps.occurrenceSteps(oldest.id).get(0).done);
        assertEquals(0, repository.rewards.xp());
        clock.set(TODAY.plusDays(2));
        assertTrue(settlement.execute());
        assertEquals(List.of(5), repository.steps.occurrenceSteps(oldest.id).get(0).repetitionProgress.repetitions());
        assertFalse(settlement.execute());
        assertEquals(2, repository.rewards.xp());
    }

    private void countTaskWrites() {
        var sql = db.database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TABLE completion_task_writes (taskId TEXT NOT NULL)");
        sql.execSQL("CREATE TRIGGER count_completion_task_writes AFTER UPDATE ON tasks "
                + "BEGIN INSERT INTO completion_task_writes VALUES (NEW.id); END");
    }

    private int taskWrites() {
        try (var rows = db.database.getOpenHelper().getReadableDatabase()
                .query("SELECT COUNT(*) FROM completion_task_writes")) {
            rows.moveToFirst();
            return rows.getInt(0);
        }
    }

    private long openCount(TaskId task) {
        return repository.today.openOccurrences().stream().filter(row -> row.taskId.equals(task)).count();
    }

    private Occurrence dailyRoutine(String title, String... steps) {
        create(title, TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList(steps), false, "");
        app.today.materializeDue.execute();
        return repository.today.openOccurrences().get(0);
    }

    private void create(String title, TaskSlot slot, Recurrence recurrence,
                        java.util.List<String> steps, boolean ongoing, String condition) {
        if (!ongoing) {
            app.catalog.definitions.create(
                    TaskDefinition.basic(title, slot, recurrence, 1, 0, steps));
            return;
        }
        TaskId id = TaskId.of(nextId());
        repository.catalog.insertTask(Task.restore(id, title, recurrence, 1, 0, true, condition,
                false, false, clock.today(), null, null, clock.today(), 1_024L, false, null,
                TaskBoundKind.FOREVER, null, null, null, null, ""));
        repository.catalog.insertScheduleEntries(Collections.singletonList(
                new TaskScheduleEntry(nextId(), id, slot, 1_024L)));
    }

    private String nextId() { return "memory-id-" + ++id; }

    private java.util.List<String> texts(String occurrenceId) {
        java.util.List<String> result = new java.util.ArrayList<>();
        for (OccurrenceStep step : repository.steps.occurrenceSteps(occurrenceId)) result.add(step.text);
        return result;
    }

    private static final class MutableClock implements Clock {
        private LocalDate date;
        MutableClock(LocalDate date) { this.date = date; }
        void set(LocalDate date) { this.date = date; }
        @Override public LocalDate today() { return date; }
        @Override public LocalTime time() { return LocalTime.NOON; }
    }
}
