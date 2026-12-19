package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Pure XP and due-date rules shared by commands and read-model projections. */
public final class RewardPolicy {
    public static final int BASE_XP = 10;
    public static final int LATE_XP_PER_DAY = 5;
    public static final int MAX_SINGLE_BASE_XP = 30;

    private RewardPolicy() { }

    public static int stepXp(ComboProgress combo) {
        return step(combo).resultXp;
    }

    /** An actual-results completion never supplies missing planned repetitions. */
    public static RecordedStep recordedStep(OccurrenceStep step, RewardLedger.StepBalance balance, int currentPlan) {
        Integer frozen = balance.plannedXp;
        int plan = frozen == null ? currentPlan : frozen;
        int total = recordedXp(step.prescription.amount, step.repetitionProgress, plan);
        return new RecordedStep(plan, frozen != null, total, Math.subtractExact(total, balance.xp));
    }

    public static int recordedXp(StepAmount amount, RepetitionProgress progress, int plannedXp) {
        if (progress == null) return plannedXp;
        long numerator = 0;
        for (SetResult actual : progress.results) numerator += actual.repetitions;
        long denominator = plannedTotal(amount);
        return numerator == 0 || denominator <= 0 ? 0
                : Math.toIntExact((plannedXp * numerator + denominator - 1) / denominator);
    }

    public static final class RecordedStep {
        public final int plannedXp;
        public final boolean frozen;
        public final int totalXp;
        public final int deltaXp;

        private RecordedStep(int plannedXp, boolean frozen, int totalXp, int deltaXp) {
            this.plannedXp = plannedXp;
            this.frozen = frozen;
            this.totalXp = totalXp;
            this.deltaXp = deltaXp;
        }
    }

    private static long plannedTotal(StepAmount amount) {
        if (amount instanceof StepAmount.SetsReps) {
            StepAmount.SetsReps value = (StepAmount.SetsReps) amount;
            return (long) value.sets * value.repetitions;
        }
        if (amount instanceof StepAmount.Repetitions)
            return ((StepAmount.Repetitions) amount).repetitions;
        return 0;
    }

    public static int routineXp(int collectedStepXp, ComboProgress combo) {
        return routine(collectedStepXp, combo).exactXp();
    }

    public static int singleTaskXp(long lateDays, ComboProgress combo) {
        return singleTask(lateDays, combo).resultXp;
    }

    public static RewardBreakdown step(ComboProgress combo) {
        return RewardBreakdown.from(BASE_XP, combo);
    }

    public static RewardBreakdown routine(int collectedStepXp, ComboProgress combo) {
        return RewardBreakdown.from(Math.max(0, collectedStepXp), combo);
    }

    public static RewardBreakdown singleTask(long lateDays, ComboProgress combo) {
        return RewardBreakdown.from(singleTaskBase(lateDays), combo);
    }

    public static int singleTaskBase(long lateDays) {
        long boundedDays = Math.max(0L, Math.min(4L, lateDays));
        return Math.min(MAX_SINGLE_BASE_XP,
                BASE_XP + Math.toIntExact(boundedDays) * LATE_XP_PER_DAY);
    }

    public static LocalDate effectiveDueDate(Task task, Occurrence occurrence) {
        if (task == null || occurrence == null) return null;
        return dueOn(task, occurrence.scheduledOn);
    }

    public static LocalDate dueOn(Task task, LocalDate scheduledOn) {
        return task.deadlineOn == null ? scheduledOn : task.deadlineOn;
    }

    public static long lateDays(Task task, Occurrence occurrence, LocalDate today) {
        LocalDate due = effectiveDueDate(task, occurrence);
        return due == null || today == null ? 0L
                : Math.max(0L, ChronoUnit.DAYS.between(due, today));
    }

}
