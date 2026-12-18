package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import de.thonktank.autosecretary.domain.model.ComboDecayTrigger;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboPolicy;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.StepActivationKind;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.StepPrescription;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskStepDefinition;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.ApplyComboDecay;
import de.thonktank.autosecretary.domain.usecase.CreateTask;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.testing.InMemoryExecutionRepository;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

public final class ScheduleAwareComboDecayTest {
    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 24);

    @Test public void plannedOffDayDoesNotDecayAResolvedIntervalStep() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.repository.execution(fixture.clock).steps.toggleStep(step.id);

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.materialize.execute();
        fixture.decay.execute();

        assertEquals(2, fixture.repository.combo(step.comboOwnerId).points);
        assertEquals(ComboObligation.State.RESOLVED,
                fixture.repository.comboObligations().stream()
                        .filter(value -> value.ownerId.equals(step.comboOwnerId))
                        .findFirst().orElseThrow().state);
    }

    @Test public void carryForwardDoesNotCreateAnotherGenuineObligation() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.repository.putCombo(new ComboProgress(step.comboOwnerId,
                fixture.repository.findOccurrence(step.occurrenceId).taskId,
                ComboProgress.Kind.STEP, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.materialize.execute();
        fixture.decay.execute();

        assertEquals(1, fixture.repository.comboObligations().stream()
                .filter(value -> value.ownerId.equals(step.comboOwnerId)).count());
        assertEquals(9, fixture.repository.combo(step.comboOwnerId).points);
    }

    @Test public void missedOccurrenceModeBooksOnceInsteadOfEveryOverdueDay() {
        Fixture fixture = new Fixture(new ComboPolicy(2, 1,
                ComboDecayTrigger.MISSED_OCCURRENCE));
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.repository.putCombo(new ComboProgress(step.comboOwnerId,
                fixture.repository.findOccurrence(step.occurrenceId).taskId,
                ComboProgress.Kind.STEP, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.materialize.execute();
        fixture.decay.execute();
        fixture.clock.date = MONDAY.plusDays(2);
        fixture.materialize.execute();
        fixture.decay.execute();

        assertEquals(9, fixture.repository.combo(step.comboOwnerId).points);
    }

    @Test public void nextScheduledModeWaitsUntilTheNextGenuineDueDate() {
        Fixture fixture = new Fixture(new ComboPolicy(2, 1,
                ComboDecayTrigger.NEXT_SCHEDULED_OCCURRENCE));
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.repository.putCombo(new ComboProgress(step.comboOwnerId,
                fixture.repository.findOccurrence(step.occurrenceId).taskId,
                ComboProgress.Kind.STEP, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.materialize.execute();
        fixture.decay.execute();
        assertEquals(10, fixture.repository.combo(step.comboOwnerId).points);

        fixture.clock.date = MONDAY.plusDays(2);
        fixture.materialize.execute();
        fixture.decay.execute();
        assertEquals(9, fixture.repository.combo(step.comboOwnerId).points);
    }

    @Test public void decayLedgerEntryDoesNotMasqueradeAsACompletionReward() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        new CreateTask(fixture.repository.catalog, fixture.repository.steps, fixture.repository.today, fixture.repository.transactions, fixture.clock, fixture.ids).execute(
                TaskDefinition.basic("Einmalig", TaskSlot.MORNING, Recurrence.ONCE,
                        1, 0, Collections.emptyList()));
        fixture.materialize.execute();
        Occurrence first = fixture.repository.openOccurrences().get(0);
        fixture.repository.putCombo(new ComboProgress(ComboProgress.taskOwner(first.taskId),
                first.taskId, ComboProgress.Kind.TASK, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.materialize.execute();
        fixture.decay.execute();
        Occurrence carried = fixture.repository.openOccurrences().get(0);

        assertTrue(fixture.repository.execution(fixture.clock).occurrences.completeOccurrence(carried.id).xp > 0);
        assertEquals(11, fixture.repository.combo(ComboProgress.taskOwner(first.taskId)).points);
    }

    @Test public void accumulateKeepsEveryDueDateButDashboardAdvancesOneAtATime() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        new CreateTask(fixture.repository.catalog, fixture.repository.steps, fixture.repository.today, fixture.repository.transactions, fixture.clock, fixture.ids).execute(
                new TaskDefinition("Gym", null, TaskSlot.EVENING, Recurrence.DAILY,
                        1, 0, TimeOfDay.EVENING.bit, TaskBoundKind.FOREVER,
                        null, null, null, null, "", MissedOccurrenceMode.ACCUMULATE,
                        Collections.emptyList()));
        fixture.materialize.execute();
        fixture.clock.date = MONDAY.plusDays(2);
        fixture.materialize.execute();

        assertEquals(3, fixture.repository.openOccurrences().size());
        de.thonktank.autosecretary.domain.model.Dashboard first =
                fixture.repository.dashboard().execute(fixture.clock.today());
        assertEquals(1, first.tasks.size());
        assertEquals(MONDAY, first.tasks.get(0).occurrence.scheduledOn);
        assertEquals(2, first.tasks.get(0).backlogCount);

        fixture.repository.execution(fixture.clock).occurrences.completeOccurrence(first.tasks.get(0).occurrence.id);
        de.thonktank.autosecretary.domain.model.Dashboard next =
                fixture.repository.dashboard().execute(fixture.clock.today());
        assertEquals(MONDAY.plusDays(1), next.tasks.stream().filter(value -> !value.done)
                .findFirst().orElseThrow().occurrence.scheduledOn);
        assertEquals(1, next.tasks.stream().filter(value -> !value.done)
                .findFirst().orElseThrow().backlogCount);

        // Completing a later execution must leave the older outstanding date open.
        Occurrence latest = fixture.repository.openOccurrences().stream()
                .filter(value -> value.scheduledOn.equals(MONDAY.plusDays(2))).findFirst().orElseThrow();
        fixture.repository.execution(fixture.clock).occurrences.completeOccurrence(latest.id);
        var outstanding = fixture.repository.openComboObligations(ComboProgress.taskOwner(latest.taskId), latest.slot);
        assertEquals(1, outstanding.size());
        assertEquals(MONDAY.plusDays(1), outstanding.get(0).scheduledOn);
    }

    @Test public void collapsedBacklogKeepsFirstDueOrderAndAllDatedObligations() {
        Fixture fixture = backlog(MissedOccurrenceMode.COLLAPSE);
        assertEquals(2, fixture.repository.openOccurrences().size());
        assertSteps(fixture, MONDAY.plusDays(2), TaskSlot.MORNING, "repeat", "wed");
        assertSteps(fixture, MONDAY.plusDays(2), TaskSlot.EVENING, "repeat");
    }

    @Test public void accumulatedBacklogKeepsStepsAndObligationsOnTheirOwnDates() {
        Fixture fixture = backlog(MissedOccurrenceMode.ACCUMULATE);
        assertEquals(5, fixture.repository.openOccurrences().size());
        for (TaskSlot slot : List.of(TaskSlot.MORNING, TaskSlot.EVENING)) {
            assertSteps(fixture, MONDAY, slot, "repeat");
            assertSteps(fixture, MONDAY.plusDays(1), slot);
        }
        assertSteps(fixture, MONDAY.plusDays(2), TaskSlot.MORNING, "wed", "repeat");
    }

    private static Fixture backlog(MissedOccurrenceMode mode) {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        var repository = fixture.repository;
        var prescription = StepPrescription.forAmount(StepAmount.none());
        int monday = 1, wednesday = 1 << 2;
        var task = new CreateTask(repository.catalog, repository.steps, repository.today,
                repository.transactions, fixture.clock, fixture.ids).execute(
                new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                        TaskBoundKind.N_TIMES, null, null, 5, null, "", mode, List.of(
                        new TaskStepDefinition("wed", 0, "Mittwoch", wednesday, 0,
                                prescription, "", StepActivationKind.SCHEDULED),
                        new TaskStepDefinition("repeat", 1, "Mo und Mi", monday | wednesday, 0,
                                prescription, "", StepActivationKind.SCHEDULED))));
        fixture.clock.date = MONDAY.plusDays(2);
        assertTrue(fixture.materialize.execute());
        assertEquals(9, repository.comboObligations().size());
        String taskOwner = ComboProgress.taskOwner(task);
        String repeat = ComboProgress.stepOwner("repeat");
        for (TaskSlot slot : List.of(TaskSlot.MORNING, TaskSlot.EVENING)) {
            LocalDate mondayExecution = mode == MissedOccurrenceMode.COLLAPSE ? fixture.clock.date : MONDAY;
            LocalDate tuesdayExecution = mode == MissedOccurrenceMode.COLLAPSE ? fixture.clock.date : MONDAY.plusDays(1);
            assertOwners(repository, slot, MONDAY, mondayExecution, taskOwner, repeat);
            assertOwners(repository, slot, MONDAY.plusDays(1), tuesdayExecution, taskOwner);
        }
        assertOwners(repository, TaskSlot.MORNING, fixture.clock.date, fixture.clock.date,
                taskOwner, repeat, ComboProgress.stepOwner("wed"));
        return fixture;
    }

    private static void assertOwners(InMemoryExecutionRepository repository, TaskSlot slot,
                                     LocalDate due, LocalDate execution, String... owners) {
        var actual = repository.comboObligations().stream()
                .filter(row -> row.slot == slot && row.scheduledOn.equals(due))
                .filter(row -> {
                    Occurrence occurrence = repository.findOccurrence(row.occurrenceId);
                    return occurrence.slot == slot && occurrence.scheduledOn.equals(execution);
                }).map(row -> row.ownerId).sorted().toList();
        assertEquals(List.of(owners).stream().sorted().toList(), actual);
    }

    private static void assertSteps(Fixture fixture, LocalDate date, TaskSlot slot, String... ids) {
        Occurrence occurrence = fixture.repository.openOccurrences().stream()
                .filter(row -> row.slot == slot && row.scheduledOn.equals(date))
                .findFirst().orElseThrow();
        assertEquals(List.of(ids), fixture.repository.occurrenceSteps(occurrence.id).stream()
                .map(step -> step.sourceTemplateId).toList());
    }

    private static final class Fixture {
        final InMemoryExecutionRepository repository = new InMemoryExecutionRepository();
        final MutableClock clock = new MutableClock(MONDAY);
        final IncrementingIds ids = new IncrementingIds();
        final MaterializeDueOccurrences materialize =
                new MaterializeDueOccurrences(repository.catalog, repository.steps, repository.today, repository.placements, repository.flows, repository.transactions, clock, ids);
        final ApplyComboDecay decay;

        Fixture(ComboPolicy policy) {
            ComboPolicySource source = () -> policy;
            decay = new ApplyComboDecay(repository.today, repository.transactions, clock, source);
        }

        OccurrenceStep createIntervalTaskAndMaterialize() {
            new CreateTask(repository.catalog, repository.steps, repository.today, repository.transactions, clock, ids).execute(
                    TaskDefinition.basic("Peeling", TaskSlot.EVENING, Recurrence.INTERVAL,
                            2, 0, Collections.singletonList("Anwenden")));
            materialize.execute();
            Occurrence occurrence = repository.openOccurrences().get(0);
            return repository.occurrenceSteps(occurrence.id).get(0);
        }
    }

    private static final class MutableClock implements Clock {
        LocalDate date;
        MutableClock(LocalDate date) { this.date = date; }
        @Override public LocalDate today() { return date; }
        @Override public LocalTime time() { return LocalTime.NOON; }
    }

    private static final class IncrementingIds
            implements de.thonktank.autosecretary.domain.usecase.IdGenerator {
        int next;
        @Override public String nextId() { return "id-" + ++next; }
    }
}
