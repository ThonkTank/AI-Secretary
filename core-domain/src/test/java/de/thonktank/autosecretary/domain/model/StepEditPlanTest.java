package de.thonktank.autosecretary.domain.model;

import org.junit.Test;

import static org.junit.Assert.*;

public final class StepEditPlanTest {
    private static final StepAmount SETS = StepAmount.setsReps(3, 10);
    private static final RestTimerPolicy PAUSE = RestTimerPolicy.custom(45);

    @Test public void changingOnlySetsInitializesNewPausesButKeepsExistingExecutionOverrides() {
        var step = target(false);
        var plan = new StepEditPlan(step, step.definition(), draft(StepAmount.setsReps(4, 10), PAUSE));
        assertNull(plan.restFor(true));
        assertEquals(PAUSE, plan.restFor(false));
        assertEquals(StepAmount.setsReps(4, 10), plan.amount);
        assertEquals("Aktuelle Vorlage", plan.source.text);
        assertNull(plan.text);
    }

    @Test public void restOnlyChangeCannotEnablePauseOnAnOlderDurationExecution() {
        var step = target(false);
        var plan = new StepEditPlan(step, step.definition(), draft(SETS, RestTimerPolicy.inherit()));
        assertNull(plan.amount);
        assertEquals(RestTimerPolicy.inherit(), plan.restFor(true));
        assertEquals(RestTimerPolicy.off(), plan.restFor(false));
    }

    @Test public void protectedPrescriptionOnlyChangeLeavesAllExecutionFieldsAlone() {
        var step = target(true);
        var plan = new StepEditPlan(step, step.definition(), draft(StepAmount.repetitions(5), RestTimerPolicy.off()));
        assertTrue(plan.deferred);
        assertFalse(plan.changesExecution());
        assertNull(plan.restFor(true));
        assertEquals(StepAmount.repetitions(5), plan.source.prescription.amount);
        assertEquals(RestTimerPolicy.off(), plan.source.prescription.rest);
    }

    private static EditableStep target(boolean started) {
        var source = new TaskStepTemplate("template", TaskId.of("task"), 0, "Aktuelle Vorlage", 0, 0,
                new StepPrescription(SETS, PAUSE), "", StepActivationKind.SCHEDULED);
        return new EditableStep("execution", null, source, "Ausführung", "", false, started);
    }

    private static TaskStepDefinition draft(StepAmount amount, RestTimerPolicy rest) {
        return new TaskStepDefinition("template", 0, "Ausführung", 0, 0,
                new StepPrescription(amount, rest), "", StepActivationKind.SCHEDULED);
    }
}
