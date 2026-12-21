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

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = android.app.Application.class)
public final class ScheduleAwareComboDecayTest {
    @Rule public final ExecutionDatabase db = new ExecutionDatabase();

    private static final LocalDate MONDAY = LocalDate.of(2026, 8, 24);

    @Test public void plannedOffDayDoesNotDecayAResolvedIntervalStep() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.app.today.steps.toggleStep(step.id);

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.app.today.materializeDue.execute();
        fixture.app.today.applyComboDecay.execute();

        assertEquals(2, fixture.repository.rewards.combo(step.comboOwnerId).points);
        assertEquals(ComboObligation.State.RESOLVED,
                fixture.repository.resolvedComboObligations(step.comboOwnerId, TaskSlot.EVENING,
                        step.occurrenceId, MONDAY).stream()
                        .findFirst().orElseThrow().state);
    }

    @Test public void carryForwardDoesNotCreateAnotherGenuineObligation() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.repository.rewards.putCombo(new ComboProgress(step.comboOwnerId,
                fixture.repository.today.findOccurrence(step.occurrenceId).taskId,
                ComboProgress.Kind.STEP, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.app.today.materializeDue.execute();
        fixture.app.today.applyComboDecay.execute();

        assertEquals(1, obligationCount(step.comboOwnerId));
        assertEquals(9, fixture.repository.rewards.combo(step.comboOwnerId).points);
    }

    @Test public void missedOccurrenceModeBooksOnceInsteadOfEveryOverdueDay() {
        Fixture fixture = new Fixture(new ComboPolicy(2, 1,
                ComboDecayTrigger.MISSED_OCCURRENCE));
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.repository.rewards.putCombo(new ComboProgress(step.comboOwnerId,
                fixture.repository.today.findOccurrence(step.occurrenceId).taskId,
                ComboProgress.Kind.STEP, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.app.today.materializeDue.execute();
        fixture.app.today.applyComboDecay.execute();
        fixture.clock.date = MONDAY.plusDays(2);
        fixture.app.today.materializeDue.execute();
        fixture.app.today.applyComboDecay.execute();

        assertEquals(9, fixture.repository.rewards.combo(step.comboOwnerId).points);
    }

    @Test public void nextScheduledModeWaitsUntilTheNextGenuineDueDate() {
        Fixture fixture = new Fixture(new ComboPolicy(2, 1,
                ComboDecayTrigger.NEXT_SCHEDULED_OCCURRENCE));
        OccurrenceStep step = fixture.createIntervalTaskAndMaterialize();
        fixture.repository.rewards.putCombo(new ComboProgress(step.comboOwnerId,
                fixture.repository.today.findOccurrence(step.occurrenceId).taskId,
                ComboProgress.Kind.STEP, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.app.today.materializeDue.execute();
        fixture.app.today.applyComboDecay.execute();
        assertEquals(10, fixture.repository.rewards.combo(step.comboOwnerId).points);

        fixture.clock.date = MONDAY.plusDays(2);
        fixture.app.today.materializeDue.execute();
        fixture.app.today.applyComboDecay.execute();
        assertEquals(9, fixture.repository.rewards.combo(step.comboOwnerId).points);
    }

    @Test public void decayLedgerEntryDoesNotMasqueradeAsACompletionReward() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        fixture.app.catalog.definitions.create(
                TaskDefinition.basic("Einmalig", TaskSlot.MORNING, Recurrence.ONCE,
                        1, 0, Collections.emptyList()));
        fixture.app.today.materializeDue.execute();
        Occurrence first = fixture.repository.today.openOccurrences().get(0);
        fixture.repository.rewards.putCombo(new ComboProgress(ComboProgress.taskOwner(first.taskId),
                first.taskId, ComboProgress.Kind.TASK, 10, MONDAY));

        fixture.clock.date = MONDAY.plusDays(1);
        fixture.app.today.materializeDue.execute();
        fixture.app.today.applyComboDecay.execute();
        Occurrence carried = fixture.repository.today.openOccurrences().get(0);

        assertTrue(fixture.app.today.occurrences.completeOccurrence(carried.id).xp > 0);
        assertEquals(11, fixture.repository.rewards.combo(ComboProgress.taskOwner(first.taskId)).points);
    }

    @Test public void accumulateKeepsEveryDueDateButDashboardAdvancesOneAtATime() {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        fixture.app.catalog.definitions.create(
                new TaskDefinition("Gym", null, TaskSlot.EVENING, Recurrence.DAILY,
                        1, 0, TimeOfDay.EVENING.bit, TaskBoundKind.FOREVER,
                        null, null, null, null, "", MissedOccurrenceMode.ACCUMULATE,
                        Collections.emptyList()));
        fixture.app.today.materializeDue.execute();
        fixture.clock.date = MONDAY.plusDays(2);
        fixture.app.today.materializeDue.execute();

        assertEquals(3, fixture.repository.today.openOccurrences().size());
        de.thonktank.autosecretary.domain.model.Dashboard first =
                fixture.app.today.loadDashboard.execute(fixture.clock.today());
        assertEquals(1, first.tasks.size());
        assertEquals(MONDAY, first.tasks.get(0).occurrence.scheduledOn);
        assertEquals(2, first.tasks.get(0).backlogCount);

        fixture.app.today.occurrences.completeOccurrence(first.tasks.get(0).occurrence.id);
        de.thonktank.autosecretary.domain.model.Dashboard next =
                fixture.app.today.loadDashboard.execute(fixture.clock.today());
        assertEquals(MONDAY.plusDays(1), next.tasks.get(0).occurrence.scheduledOn);
        assertEquals(1, next.tasks.get(0).backlogCount);

        // Completing a later execution must leave the older outstanding date open.
        Occurrence latest = fixture.repository.today.openOccurrences().stream()
                .filter(value -> value.scheduledOn.equals(MONDAY.plusDays(2))).findFirst().orElseThrow();
        fixture.app.today.occurrences.completeOccurrence(latest.id);
        var outstanding = fixture.repository.openComboObligations(ComboProgress.taskOwner(latest.taskId), latest.slot);
        assertEquals(1, outstanding.size());
        assertEquals(MONDAY.plusDays(1), outstanding.get(0).scheduledOn);
    }

    @Test public void collapsedBacklogKeepsFirstDueOrderAndAllDatedObligations() {
        Fixture fixture = backlog(MissedOccurrenceMode.COLLAPSE);
        assertEquals(2, fixture.repository.today.openOccurrences().size());
        assertSteps(fixture, MONDAY.plusDays(2), TaskSlot.MORNING, "repeat", "wed");
        assertSteps(fixture, MONDAY.plusDays(2), TaskSlot.EVENING, "repeat");
    }

    @Test public void accumulatedBacklogKeepsStepsAndObligationsOnTheirOwnDates() {
        Fixture fixture = backlog(MissedOccurrenceMode.ACCUMULATE);
        assertEquals(5, fixture.repository.today.openOccurrences().size());
        for (TaskSlot slot : List.of(TaskSlot.MORNING, TaskSlot.EVENING)) {
            assertSteps(fixture, MONDAY, slot, "repeat");
            assertSteps(fixture, MONDAY.plusDays(1), slot);
        }
        assertSteps(fixture, MONDAY.plusDays(2), TaskSlot.MORNING, "wed", "repeat");
    }

    private Fixture backlog(MissedOccurrenceMode mode) {
        Fixture fixture = new Fixture(ComboPolicy.defaults());
        var repository = fixture.repository;
        var prescription = StepPrescription.forAmount(StepAmount.none());
        int monday = 1, wednesday = 1 << 2;
        var task = fixture.app.catalog.definitions.create(
                new TaskDefinition("Training", null, TaskSlot.MORNING, Recurrence.DAILY,
                        1, 0, TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit,
                        TaskBoundKind.N_TIMES, null, null, 5, null, "", mode, List.of(
                        new TaskStepDefinition("wed", 0, "Mittwoch", wednesday, 0,
                                prescription, "", StepActivationKind.SCHEDULED),
                        new TaskStepDefinition("repeat", 1, "Mo und Mi", monday | wednesday, 0,
                                prescription, "", StepActivationKind.SCHEDULED))));
        fixture.clock.date = MONDAY.plusDays(2);
        assertTrue(fixture.app.today.materializeDue.execute());
        assertEquals(9, obligationCount(null));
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

    // Count resolved rows too. A carry must never manufacture a second obligation.
    private int obligationCount(String owner) {
        try (var rows = db.database.query(
                "SELECT COUNT(*) FROM combo_obligations WHERE ? IS NULL OR ownerId = ?",
                new Object[]{owner, owner})) {
            assertTrue(rows.moveToFirst());
            return rows.getInt(0);
        }
    }

    private static void assertOwners(RoomRepositoryFixture repository, TaskSlot slot,
                                     LocalDate due, LocalDate execution, String... owners) {
        var actual = repository.rewards.openComboObligations().stream()
                .filter(row -> row.slot == slot && row.scheduledOn.equals(due))
                .filter(row -> {
                    Occurrence occurrence = repository.today.findOccurrence(row.occurrenceId);
                    return occurrence.slot == slot && occurrence.scheduledOn.equals(execution);
                }).map(row -> row.ownerId).sorted().toList();
        assertEquals(List.of(owners).stream().sorted().toList(), actual);
    }

    private static void assertSteps(Fixture fixture, LocalDate date, TaskSlot slot, String... ids) {
        Occurrence occurrence = fixture.repository.today.openOccurrences().stream()
                .filter(row -> row.slot == slot && row.scheduledOn.equals(date))
                .findFirst().orElseThrow();
        assertEquals(List.of(ids), fixture.repository.steps.occurrenceSteps(occurrence.id).stream()
                .map(step -> step.sourceTemplateId).toList());
    }

    private final class Fixture {
        final RoomRepositoryFixture repository = db.repository;
        final ApplicationUseCaseComposition app;
        final MutableClock clock = new MutableClock(MONDAY);

        Fixture(ComboPolicy policy) {
            app = db.app(clock, new IncrementingIds(), () -> policy);
        }

        OccurrenceStep createIntervalTaskAndMaterialize() {
            app.catalog.definitions.create(
                    TaskDefinition.basic("Peeling", TaskSlot.EVENING, Recurrence.INTERVAL,
                            2, 0, Collections.singletonList("Anwenden")));
            app.today.materializeDue.execute();
            Occurrence occurrence = repository.today.openOccurrences().get(0);
            return repository.steps.occurrenceSteps(occurrence.id).get(0);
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
