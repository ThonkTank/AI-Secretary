package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import org.junit.Test;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public final class DuePlanningTest {
    private static final LocalDate FIRST = LocalDate.of(2025, 1, 1);
    private static final TaskId TASK = TaskId.of("training");
    private static final TaskSlot AM = TaskSlot.MORNING, PM = TaskSlot.EVENING;

    @Test public void replaySkipsCollisionsAndStopsPartwayThroughTheLastDay() {
        var occupied = new Occurrence("old", TASK, FIRST, AM, OccurrenceState.COMPLETED, 1, FIRST);
        var plan = plan(MissedOccurrenceMode.ACCUMULATE, 4, FIRST.plusDays(20), List.of(occupied));
        assertNull(plan.nextDue);
        assertEquals(4, plan.count());
        for (int pass = 0; pass < 2; pass++) {
            var dates = new ArrayList<LocalDate>();
            var slots = new ArrayList<TaskSlot>();
            var sizes = new ArrayList<Integer>();
            plan.forEachDue(due -> {
                dates.add(due.scheduledOn);
                slots.add(due.slot);
                sizes.add(due.templates.size());
            });
            assertEquals(List.of(FIRST, FIRST.plusDays(1), FIRST.plusDays(1), FIRST.plusDays(2)), dates);
            assertEquals(List.of(PM, AM, PM, AM), slots);
            assertEquals(List.of(1, 0, 0, 1), sizes);
        }
    }

    @Test public void everyDatedObligationFollowsItsOwnerInBoundedBatches() {
        for (var mode : MissedOccurrenceMode.values()) {
            LocalDate day = FIRST.plusDays(999);
            var plan = plan(mode, 2001, day, List.of());
            assertEquals(day.plusDays(1), plan.nextDue);
            var ids = new AtomicInteger();
            var planner = new OccurrencePlanner(day, schedule(), new OpenWork(), Map.of(), Map.of(),
                    () -> "row-" + ids.incrementAndGet());
            var owners = new HashMap<String, Occurrence>();
            var obligations = new HashSet<String>();
            var rollover = new OccurrenceRollover(plan, day, new OpenWork(), List.of(), List.of(), Set.of());
            assertTrue(planner.plan(rollover, batch -> {
                assertTrue(batch.obligations.size() <= 514);
                for (var row : batch.created) assertNull(owners.put(row.id, row));
                for (var obligation : batch.obligations) {
                    var owner = owners.get(obligation.occurrenceId);
                    assertNotNull(owner);
                    assertEquals(obligation.slot, owner.slot);
                    assertEquals(mode == MissedOccurrenceMode.COLLAPSE ? day : obligation.scheduledOn,
                            owner.scheduledOn);
                    assertTrue(obligations.add(obligation.id));
                }
            }));
            assertEquals(mode == MissedOccurrenceMode.COLLAPSE ? 2 : 2000, owners.size());
            assertEquals(3000, obligations.size());
        }
    }

    private static TaskSchedule schedule() {
        return new TaskSchedule(List.of(new TaskScheduleEntry("am", TASK, AM, 1),
                new TaskScheduleEntry("pm", TASK, PM, 1)));
    }

    private static DueDatePlanner.Plan plan(MissedOccurrenceMode mode, int count,
                                            LocalDate day, List<Occurrence> occupied) {
        var step = new TaskStepTemplate("step", TASK, 0, "Training", 0, 2,
                StepPrescription.forAmount(StepAmount.none()), "", StepActivationKind.SCHEDULED);
        var definition = new TaskDefinition("Training", null, AM, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit | TimeOfDay.EVENING.bit, TaskBoundKind.N_TIMES,
                null, null, count, null, "", mode, List.of(step.definition()));
        var task = Task.create(TASK, definition, FIRST, 1);
        return DueDatePlanner.throughToday(List.of(task.calendar), schedule(), day,
                Map.of(TASK, occupied), ignored -> List.of(step)).get(0);
    }
}
