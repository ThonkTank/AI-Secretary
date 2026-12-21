package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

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
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.domain.usecase.TodayExecution;
import de.thonktank.autosecretary.testing.InMemoryExecutionRepository;
import de.thonktank.autosecretary.testing.MidnightClock;
import de.thonktank.autosecretary.testing.StepTestFixtures;

import org.junit.Before;
import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pure domain/use-case coverage: no Android runtime and no Room database. */
public final class CompletionInMemoryTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 8, 18);
    private final MutableClock clock = new MutableClock(TODAY);
    private InMemoryExecutionRepository repository;
    private int id;

    private TodayExecution execution;

    @Before public void setUp() {
        repository = new InMemoryExecutionRepository();
        execution = repository.execution(clock);
    }

    @Test public void agendaKeepsExecutionAndConditionIdentitiesWithoutLoadingHistory() {
        var occurrence = dailyRoutine("Routine", "Schritt");
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, List.of(), true, "Fertig");
        var reader = repository.dashboard();
        var focus = reader.focus(TODAY);
        assertEquals(occurrence.id, focus.first.id);
        assertEquals("Schritt", focus.first.steps.get(0).title);
        assertEquals("Vorhaben", focus.afterTitle);
        execution.occurrences.completeOccurrence(occurrence.id);
        var remaining = reader.agenda(TODAY).items;
        assertEquals(1, remaining.size());
        assertTrue(remaining.get(0).terminal);
        assertEquals("TASK:" + remaining.get(0).taskId.value, remaining.get(0).key);
    }

    @Test public void conditionIdentityBookingAndHistoryShareTheCommandDay() {
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, List.of(), true, "Fertig");
        var task = repository.allTasks().get(0);
        var commands = repository.execution(new MidnightClock(TODAY));
        var receipt = commands.occurrences.closeCondition(task.id);
        var closed = repository.allOccurrences().get(0);
        assertEquals("condition:" + task.id.value + ":" + TODAY, closed.id);
        assertEquals(TODAY, closed.scheduledOn);
        assertEquals(TODAY, closed.completedOn);
        assertEquals(TODAY, receipt.bookings.get(0).bookedOn);
        assertEquals(TODAY, repository.findTask(task.id).lastCompletedOn);
        assertTrue(commands.occurrences.undoOccurrence(closed.id).bookings.isEmpty());
        assertTrue(repository.findTask(task.id).conditionDone);
    }

    @Test public void undoReopensTheObligationOnTheDayItValidated() {
        var occurrence = dailyRoutine("Routine", "Schritt");
        execution.occurrences.completeOccurrence(occurrence.id);
        var owner = ComboProgress.taskOwner(occurrence.taskId);
        assertEquals(1, repository.resolvedComboObligations(owner, occurrence.id, TODAY).size());
        var commands = repository.execution(new MidnightClock(TODAY));
        var reversal = commands.occurrences.undoOccurrence(occurrence.id);
        assertEquals(TODAY, reversal.bookings.get(0).bookedOn);
        assertTrue(repository.resolvedComboObligations(owner, occurrence.id, TODAY).isEmpty());
        assertEquals(OccurrenceState.OPEN, repository.findOccurrence(occurrence.id).state);
    }

    @Test public void zeroResultClosesOnTheDayOfTheStep() {
        var occurrence = dailyRoutine("Routine");
        repository.insertOccurrenceSteps(List.of(StepTestFixtures.occurrence("zero", occurrence.id,
                0, "Satz", false, StepAmount.setsReps(1, 10), "", List.of(), null, "owner")));
        var commands = repository.execution(new MidnightClock(TODAY));
        commands.steps.recordRepetitionResult("zero", 0);
        assertEquals(TODAY, repository.findOccurrence(occurrence.id).completedOn);
        assertEquals(TODAY, repository.findTask(occurrence.taskId).lastCompletedOn);
        assertEquals(0, repository.xp());
    }

    @Test public void sharedCommandsUseSelectedGainExceptForExplicitConditionClosure() {
        var selected = repository.execution(clock,
                () -> new ComboPolicy(5, 1, ComboDecayTrigger.DAILY_OVERDUE));
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, Collections.emptyList(), true,
                "Vertrag unterschrieben");
        Task condition = repository.allTasks().get(0);
        RewardReceipt closed = selected.occurrences.closeCondition(condition.id);
        assertEquals(ComboPolicy.DEFAULT_GAIN_POINTS, closed.comboPointDelta);

        Occurrence routine = dailyRoutine("Routine", "Schritt");
        var step = repository.occurrenceSteps(routine.id).get(0);
        assertEquals(5, selected.steps.toggleStep(step.id).comboPointDelta);
        assertEquals(5, selected.occurrences.harvestOccurrence(routine.id).comboPointDelta);
        assertEquals(-5, selected.occurrences.undoOccurrence(routine.id).comboPointDelta);
    }

    @Test public void batchCarriesSharedAccountForwardInStepOrderAndRetainsLegacyActuals() {
        var occurrence = dailyRoutine("Routine");
        var amount = StepAmount.setsReps(2, 10);
        repository.insertOccurrenceSteps(List.of(
                StepTestFixtures.occurrence("first", occurrence.id, 0, "A", false,
                        StepAmount.none(), "", List.of(), null, "shared"),
                StepTestFixtures.occurrence("second", occurrence.id, 1, "B", false,
                        amount, "", List.of(10), null, "shared"),
                StepTestFixtures.occurrence("legacy", occurrence.id, 2, "C", false,
                        amount, "", List.of(1200), null, "other")));

        var receipt = execution.occurrences.completeRemainingSteps(occurrence.id);

        assertEquals(List.of(10, 15, 605), receipt.bookings.stream().map(row -> row.xpDelta).toList());
        assertEquals(4, repository.combo("shared").points);
        assertEquals(List.of(1200, 10), repository.findOccurrenceStep("legacy").repetitionProgress.repetitions());
        assertTrue(execution.occurrences.completeRemainingSteps(occurrence.id).bookings.isEmpty());
        assertEquals(4, repository.combo("shared").points);
    }

    @Test public void completionUndoAndRecompletionUseExactImmutableBookingsAndSchedule() {
        Occurrence occurrence = dailyRoutine("Routine", "Eins", "Zwei");
        OccurrenceStep first = repository.occurrenceSteps(occurrence.id).get(0);
        repository.putCombo(new ComboProgress(first.comboOwnerId, occurrence.taskId,
                ComboProgress.Kind.STEP, 6, TODAY));
        repository.putCombo(new ComboProgress(ComboProgress.taskOwner(occurrence.taskId),
                occurrence.taskId, ComboProgress.Kind.TASK, 3, TODAY));

        RewardReceipt completed = execution.occurrences.completeOccurrence(occurrence.id);

        assertEquals(3, completed.bookings.size());
        assertEquals(1, completed.bookings.stream().map(value -> value.transactionId)
                .distinct().count());
        assertEquals(70, repository.xp());
        assertEquals(OccurrenceState.COMPLETED,
                repository.findOccurrence(occurrence.id).state);
        assertEquals(TODAY.plusDays(1), repository.findTask(occurrence.taskId).calendar.nextDueOn);
        assertEquals(3, repository.rewardBookings(occurrence.id).size());

        RewardReceipt undone = execution.occurrences.undoOccurrence(occurrence.id);

        assertEquals(RewardBooking.Kind.REVERSAL, undone.bookings.get(0).kind);
        assertEquals(completed.bookings.get(2).id, undone.bookings.get(0).reversesBookingId);
        assertEquals(-70, undone.xp);
        assertEquals(0, repository.xp());
        assertEquals(OccurrenceState.OPEN, repository.findOccurrence(occurrence.id).state);
        assertEquals(TODAY.plusDays(1), repository.findTask(occurrence.taskId).calendar.nextDueOn);
        assertTrue(repository.findOccurrenceStep(first.id).done);
        assertEquals(4, repository.rewardBookings(occurrence.id).size());
        assertEquals(0, execution.occurrences.undoOccurrence(occurrence.id).xp);

        RewardReceipt recompleted = execution.occurrences.completeOccurrence(occurrence.id);
        assertEquals(70, recompleted.xp);
        assertNotEquals(completed.transactionId, recompleted.transactionId);
        assertEquals(70, repository.xp());
        assertEquals(5, repository.rewardBookings(occurrence.id).size());
    }

    @Test public void stepUndoKeepsOtherRewardsAndCanBeAppliedOnlyOnce() {
        Occurrence occurrence = dailyRoutine("Training", "Mobilisieren");
        OccurrenceStep step = repository.occurrenceSteps(occurrence.id).get(0);
        RewardReceipt earned = execution.steps.toggleStep(step.id);
        assertEquals(10, earned.xp);
        assertTrue(repository.findOccurrenceStep(step.id).done);

        RewardReceipt reversed = execution.steps.toggleStep(step.id);
        assertEquals(-10, reversed.xp);
        assertEquals(earned.bookings.get(0).id, reversed.bookings.get(0).reversesBookingId);
        assertFalse(repository.findOccurrenceStep(step.id).done);
        assertEquals(2, repository.rewardBookings(occurrence.id).size());
        assertEquals(10, execution.steps.toggleStep(step.id).xp);
        assertEquals(10, repository.rewardBookings(occurrence.id).stream()
                .mapToInt(value -> value.xpDelta).sum());
    }

    @Test public void arbitraryTodayConditionUndoReopensTheConditionAndProjection() {
        create("Vorhaben", TaskSlot.LATER, Recurrence.ONCE, Collections.emptyList(), true,
                "Vertrag unterschrieben");
        Task task = repository.allTasks().get(0);

        RewardReceipt closed = execution.occurrences.closeCondition(task.id);
        Occurrence occurrence = repository.occurrences(task.id).get(0);
        assertEquals(10, closed.xp);
        assertTrue(repository.findTask(task.id).conditionDone);
        assertTrue(repository.findTask(task.id).archived);

        RewardReceipt undone = execution.occurrences.undoOccurrence(occurrence.id);
        Task reopened = repository.findTask(task.id);
        assertEquals(-10, undone.xp);
        assertFalse(reopened.conditionDone);
        assertFalse(reopened.archived);
        assertEquals(OccurrenceState.OPEN, repository.findOccurrence(occurrence.id).state);
    }

    @Test public void transactionRollbackRestoresEveryProjectionAndLedgerEntry() {
        Occurrence occurrence = dailyRoutine("Rollback", "Schritt");
        OccurrenceStep step = repository.occurrenceSteps(occurrence.id).get(0);

        assertThrows(IllegalStateException.class, () -> repository.transactions.inTransaction(() -> {
            execution.steps.toggleStep(step.id);
            repository.setXp(99);
            throw new IllegalStateException("rollback");
        }));

        assertFalse(repository.findOccurrenceStep(step.id).done);
        assertEquals(0, repository.xp());
        assertTrue(repository.rewardBookings(occurrence.id).isEmpty());
        assertTrue(repository.combos().isEmpty());
    }

    @Test public void rolloverCreatesTodaysInstanceWithUnfinishedAndFreshStepsOnce() {
        Occurrence yesterday = dailyRoutine("Tagesroutine", "Duschen", "Anziehen");
        OccurrenceStep finished = repository.occurrenceSteps(yesterday.id).get(0);
        execution.steps.toggleStep(finished.id);

        clock.set(TODAY.plusDays(1));
        new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, this::nextId).execute();

        assertEquals(OccurrenceState.MISSED, repository.findOccurrence(yesterday.id).state);
        List<Occurrence> open = repository.openOccurrences();
        assertEquals(1, open.size());
        assertEquals(TODAY.plusDays(1), open.get(0).scheduledOn);
        assertEquals(Arrays.asList("Anziehen", "Duschen"), texts(open.get(0).id));
        assertEquals(0, repository.rewardBookings(open.get(0).id).size());
        new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, this::nextId).execute();
        assertEquals(1, repository.openOccurrences().size());
        assertEquals(2, repository.occurrenceSteps(open.get(0).id).size());
    }

    @Test public void partialHarvestClosesOccurrenceAndCarriesOpenStepNextDay() {
        Occurrence yesterday = dailyRoutine("Teilernte", "Erster", "Zweiter");
        OccurrenceStep finished = repository.occurrenceSteps(yesterday.id).get(0);
        execution.steps.toggleStep(finished.id);

        assertEquals(10, execution.occurrences.harvestOccurrence(yesterday.id).xp);
        assertEquals(OccurrenceState.HARVESTED_WITH_MISSED_STEPS,
                repository.findOccurrence(yesterday.id).state);
        assertEquals(10, repository.xp());

        clock.set(TODAY.plusDays(1));
        new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, this::nextId).execute();
        assertEquals(1, repository.openOccurrences().size());
        assertEquals(Arrays.asList("Zweiter", "Erster"),
                texts(repository.openOccurrences().get(0).id));
        OccurrenceStep carried = repository.occurrenceSteps(
                repository.openOccurrences().get(0).id).get(0);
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
        TaskId taskId = repository.definitions(clock, this::nextId).create(definition);
        new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements,
                repository.flows, repository.transactions, clock, this::nextId).execute();
        Occurrence first = repository.openOccurrences().get(0);
        OccurrenceStep machine = repository.occurrenceSteps(first.id).get(0);
        execution.steps.toggleStep(machine.id);

        clock.set(TODAY.plusDays(1));
        new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements,
                repository.flows, repository.transactions, clock, this::nextId).execute();
        Occurrence current = repository.openOccurrences().get(0);
        List<OccurrenceStep> carried = repository.occurrenceSteps(current.id);
        OccurrenceStep roman = carried.stream()
                .filter(value -> "roman-template".equals(value.sourceTemplateId))
                .findFirst().orElseThrow();
        OccurrenceStep freshMachine = carried.stream()
                .filter(value -> "machine-template".equals(value.sourceTemplateId))
                .findFirst().orElseThrow();

        assertEquals("", roman.note);
        assertEquals(first.id, roman.originOccurrenceId);
        assertEquals("23 kg, Sitz 2", freshMachine.note);
        Dashboard dashboard = repository.dashboard().execute(clock.today());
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
        for (int taskIndex = 0; taskIndex < taskCount; taskIndex++) {
            TaskId taskId = TaskId.of("stress-task-" + taskIndex);
            TaskSlot slot = TaskSlot.values()[taskIndex % TaskSlot.values().length];
            Task task = Task.restore(taskId, "Aufgabe " + taskIndex, Recurrence.DAILY,
                    1, 0, false, "", false, false, TODAY, null, null, TODAY, taskIndex,
                    false, null, TaskBoundKind.FOREVER, null, null, null, null, "");
            repository.insertTask(task);
            repository.insertScheduleEntries(Collections.singletonList(
                    new de.thonktank.autosecretary.domain.model.TaskScheduleEntry(
                            "stress-schedule-" + taskIndex, taskId, slot, taskIndex + 1L)));
            for (int history = 0; history < historyPerTask; history++) {
                LocalDate date = TODAY.minusDays(history + 1L);
                repository.insertOccurrence(new Occurrence(taskId.value + "-history-" + history,
                        taskId, date, slot, OccurrenceState.COMPLETED, history, date));
            }
            Occurrence open = new Occurrence(taskId.value + "-open", taskId, TODAY, slot,
                    OccurrenceState.OPEN, taskIndex, null);
            repository.insertOccurrence(open);
            for (int step = 0; step < 12; step++)
                repository.insertOccurrenceSteps(Collections.singletonList(de.thonktank.autosecretary.testing.StepTestFixtures.occurrence(
                        open.id + "-step-" + step, open.id, step, "Schritt " + step, false)));
            repository.putCombo(new ComboProgress(ComboProgress.taskOwner(taskId), taskId,
                    ComboProgress.Kind.TASK, taskIndex % 8, TODAY));
        }

        Dashboard dashboard = repository.dashboard().execute(TODAY);

        assertEquals(taskCount, dashboard.tasks.size());
        assertEquals(taskCount, dashboard.combos.size());
        assertEquals(taskCount * (historyPerTask + 1), repository.allOccurrences().size());
        assertEquals(12, dashboard.tasks.get(0).steps.size());
    }

    @Test public void aCarryKeepsOnlyItsOwnOneOffOpenInASharedBatch() {
        var once = TaskDefinition.basic("Einmalig", TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of());
        var carried = TaskId.of("carried");
        var spent = TaskId.of("spent");
        var yesterday = TODAY.minusDays(1);
        for (var id : List.of(carried, spent)) {
            repository.insertTask(Task.create(id, once, yesterday, 1).afterPlanning(null, 1));
            repository.insertScheduleEntries(List.of(new TaskScheduleEntry(id.value, id, TaskSlot.MORNING, 1)));
        }
        repository.insertOccurrence(new Occurrence("old", carried, yesterday, OccurrenceState.OPEN, 1, null));
        var plan = new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements,
                repository.flows, repository.transactions, clock, this::nextId);
        assertTrue(plan.execute());
        assertFalse(repository.findTask(carried).archived);
        assertTrue(repository.findTask(spent).archived);
        assertEquals(OccurrenceState.MISSED, repository.findOccurrence("old").state);
        assertEquals(TODAY, repository.openOccurrence(carried).scheduledOn);
        assertFalse(plan.execute());
    }

    @Test public void endDayWithZeroXpReopensAndCarriesAnUnfinishedOneOffExactlyOnce() {
        create("Anrufen", TaskSlot.MORNING, Recurrence.ONCE, List.of(), false, "");
        var plan = new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements,
                repository.flows, repository.transactions, clock, this::nextId);
        plan.execute();
        Occurrence original = repository.openOccurrences().get(0);
        var harvest = execution.occurrences;
        harvest.endForToday(original.id, TODAY);
        assertTrue(repository.rewardBookings(original.id).isEmpty());
        assertFalse(repository.findTask(original.taskId).archived);
        execution.occurrences.undoOccurrence(original.id);
        assertEquals(OccurrenceState.OPEN, repository.findOccurrence(original.id).state);
        harvest.endForToday(original.id, TODAY);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        plan.execute();
        assertEquals(1, repository.openOccurrences().size());
        assertEquals(clock.today(), repository.openOccurrences().get(0).scheduledOn);
    }

    @Test public void endDayCreditsOnlyEarnedXpAndCarriesOnlyOpenSteps() {
        create("Routine", TaskSlot.MORNING, Recurrence.ONCE, List.of("Erledigt", "Offen"), false, "");
        var plan = new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements,
                repository.flows, repository.transactions, clock, this::nextId);
        plan.execute();
        Occurrence original = repository.openOccurrences().get(0);
        var first = repository.occurrenceSteps(original.id).get(0);
        int earned = execution.steps.toggleStep(first.id).xp;
        assertTrue(earned > 0);
        var harvest = execution.occurrences;
        harvest.endForToday(original.id, TODAY);
        harvest.endForToday(original.id, TODAY);
        assertEquals(earned, repository.xp());
        execution.occurrences.undoOccurrence(original.id);
        assertEquals(0, repository.xp());
        assertTrue(repository.findOccurrenceStep(first.id).done);
        harvest.endForToday(original.id, TODAY);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        plan.execute();
        assertEquals(1, repository.openOccurrences().size());
        assertEquals(List.of("Offen"), texts(repository.openOccurrences().get(0).id));
        assertEquals(earned, repository.xp());
    }

    @Test public void endDayCarriesAccumulatedRemainderOnceAcrossSuccessiveDays() {
        TaskDefinition basic = TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, List.of("Erledigt", "Offen"));
        TaskDefinition accumulating = new TaskDefinition(basic.title, null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", de.thonktank.autosecretary.domain.model.MissedOccurrenceMode.ACCUMULATE,
                basic.steps);
        TaskId task = repository.definitions(clock, this::nextId).create(accumulating);
        var plan = new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements,
                repository.flows, repository.transactions, clock, this::nextId);
        plan.execute();
        Occurrence oldest = repository.earliestOpenOccurrence(task);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        var first = repository.occurrenceSteps(oldest.id).get(0);
        int earned = execution.steps.toggleStep(first.id).xp;
        assertFalse(execution.settlePreviousPartialOccurrences.execute());
        assertEquals(0, repository.xp());
        execution.occurrences.endForToday(oldest.id, clock.today());
        assertEquals(1, repository.openOccurrences(task).size());
        for (int elapsed = 2; elapsed <= 3; elapsed++) {
            clock.set(TODAY.plusDays(elapsed));
            plan.execute();
            plan.execute();
            assertEquals(elapsed + 1, repository.openOccurrences(task).size());
            Occurrence carried = repository.earliestOpenOccurrence(task);
            assertEquals(TODAY, carried.scheduledOn);
            assertEquals("carry:" + oldest.id, carried.sourceKey);
            assertEquals(List.of("Offen"), texts(carried.id));
            assertEquals(earned, repository.xp());
        }
    }

    @Test public void oldDueDateDoesNotSettleTodaysPartialSetUntilTomorrow() {
        var queued = new TaskDefinition("Rückstand", null, TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER,
                null, null, null, null, "", de.thonktank.autosecretary.domain.model.MissedOccurrenceMode.ACCUMULATE,
                List.of(StepTestFixtures.definition(null, 0, "Sätze", 0, StepAmount.setsReps(3, 10), "")));
        TaskId task = repository.definitions(clock, this::nextId).create(queued);
        var plan = new MaterializeDueOccurrences(repository, repository.steps, repository.today,
                repository.placements, repository.flows, repository.transactions, clock, this::nextId);
        plan.execute();
        var oldest = repository.earliestOpenOccurrence(task);
        clock.set(TODAY.plusDays(1));
        plan.execute();
        var step = repository.occurrenceSteps(oldest.id).get(0);
        execution.steps.recordRepetitionResult(step.id, 5);
        var settlement = repository.execution(clock).settlePreviousPartialOccurrences;
        assertFalse(settlement.execute());
        assertFalse(repository.occurrenceSteps(oldest.id).get(0).done);
        assertEquals(0, repository.xp());
        clock.set(TODAY.plusDays(2));
        assertTrue(settlement.execute());
        assertEquals(List.of(5), repository.occurrenceSteps(oldest.id).get(0).repetitionProgress.repetitions());
        assertFalse(settlement.execute());
        assertEquals(2, repository.xp());
    }

    private Occurrence dailyRoutine(String title, String... steps) {
        create(title, TaskSlot.MORNING, Recurrence.DAILY, Arrays.asList(steps), false, "");
        new MaterializeDueOccurrences(repository, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, this::nextId).execute();
        return repository.openOccurrences().get(0);
    }

    private void create(String title, TaskSlot slot, Recurrence recurrence,
                        java.util.List<String> steps, boolean ongoing, String condition) {
        if (!ongoing) {
            repository.definitions(clock, this::nextId).create(
                    TaskDefinition.basic(title, slot, recurrence, 1, 0, steps));
            return;
        }
        TaskId id = TaskId.of(nextId());
        repository.insertTask(Task.restore(id, title, recurrence, 1, 0, true, condition,
                false, false, clock.today(), null, null, clock.today(), 1_024L, false, null,
                TaskBoundKind.FOREVER, null, null, null, null, ""));
        repository.insertScheduleEntries(Collections.singletonList(
                new TaskScheduleEntry(nextId(), id, slot, 1_024L)));
    }

    private String nextId() { return "memory-id-" + ++id; }

    private java.util.List<String> texts(String occurrenceId) {
        java.util.List<String> result = new java.util.ArrayList<>();
        for (OccurrenceStep step : repository.occurrenceSteps(occurrenceId)) result.add(step.text);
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
