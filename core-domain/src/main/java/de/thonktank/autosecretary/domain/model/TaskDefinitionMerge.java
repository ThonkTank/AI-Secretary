package de.thonktank.autosecretary.domain.model;

import de.thonktank.autosecretary.domain.model.TaskEditConflict.Field;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Three-way merge of the values a normal task editor can change. Steps retain their order and identities. */
public final class TaskDefinitionMerge {
    private TaskDefinitionMerge() { }

    public static TaskDefinition merge(TaskDefinition base, TaskDefinition draft, TaskDefinition live) {
        if (draft.boundKind != base.boundKind || !Objects.equals(draft.remainingCount, base.remainingCount))
            draft.requirePositiveNewLimit();
        EnumSet<Field> mine = EnumSet.noneOf(Field.class);
        EnumSet<Field> conflicts = EnumSet.noneOf(Field.class);
        // Planning may consume another occurrence while an unrelated edit is open.
        boolean preserveBalance = base.boundKind == TaskBoundKind.N_TIMES
                && draft.boundKind == base.boundKind && live.boundKind == base.boundKind
                && Objects.equals(draft.remainingCount, base.remainingCount);
        for (Field field : Field.values()) {
            Object original = value(field, base, preserveBalance);
            Object edited = value(field, draft, preserveBalance);
            Object current = value(field, live, preserveBalance);
            if (!Objects.equals(original, edited)) {
                mine.add(field);
                if (!Objects.equals(original, current) && !Objects.equals(edited, current))
                    conflicts.add(field);
            }
        }

        // Switching to ONCE clears step cadences. An explicit choice must cover both groups
        // if combining their independent edits would silently discard a cadence.
        EnumSet<Field> acceptingCurrent = mine.clone();
        acceptingCurrent.removeAll(conflicts);
        if (wouldDiscardStepCadence(mine, draft, live) || wouldDiscardStepCadence(acceptingCurrent, draft, live)) {
            conflicts.add(Field.SCHEDULE);
            conflicts.add(Field.STEPS);
        }
        if (conflicts.isEmpty()) return assemble(mine, draft, live, preserveBalance, false);
        mine.addAll(conflicts);
        TaskDefinition keepDraft = assemble(mine, draft, live, preserveBalance, conflicts.contains(Field.STEPS));
        mine.removeAll(conflicts);
        TaskDefinition keepCurrent = assemble(mine, draft, live, preserveBalance, false);
        throw new TaskEditConflict(live, keepDraft, keepCurrent, conflicts);
    }

    /** Rebuilds the user's per-field choice, also after restoring the conflict from an editor session. */
    public static TaskDefinition resolve(TaskDefinition keepDraft, TaskDefinition keepCurrent, Set<Field> chooseDraft) {
        if (wouldDiscardStepCadence(chooseDraft, keepDraft, keepCurrent))
            throw new IllegalArgumentException("Schrittwiederholungen benötigen einen wiederkehrenden Zeitplan.");
        return assemble(chooseDraft, keepDraft, keepCurrent, false, false);
    }

    private record Schedule(TaskSlot fallback, Recurrence recurrence, int intervalDays, int weekdays,
                            int times, TaskBoundKind bound, LocalDate until, Integer weeks,
                            Integer count, LocalDate deadline) { }

    private static Object value(Field field, TaskDefinition source, boolean ignoreCount) {
        return switch (field) {
            case TITLE -> source.title;
            case ESTIMATE -> source.estimatedMinutes;
            case NOTE -> source.note;
            case MISSED_OCCURRENCES -> source.missedOccurrenceMode;
            case STEPS -> source.steps;
            case SCHEDULE -> new Schedule(source.primarySlot(), source.recurrence, source.intervalDays,
                    source.weekdayMask, source.timeOfDayMask, source.boundKind, source.boundUntilOn,
                    source.boundWeeks, ignoreCount ? null : source.remainingCount, source.deadlineOn);
        };
    }

    private static boolean wouldDiscardStepCadence(Set<Field> mine, TaskDefinition draft, TaskDefinition live) {
        TaskDefinition schedule = mine.contains(Field.SCHEDULE) ? draft : live;
        if (schedule.recurrence != Recurrence.ONCE) return false;
        List<TaskStepDefinition> steps = mine.contains(Field.STEPS) ? draft.steps : live.steps;
        for (TaskStepDefinition step : steps)
            if (step.weekdayMask != 0 || step.intervalDays != 0) return true;
        return false;
    }

    private static TaskDefinition assemble(Set<Field> mine, TaskDefinition draft, TaskDefinition live,
                                           boolean preserveBalance, boolean restoreDeletedSteps) {
        TaskDefinition schedule = mine.contains(Field.SCHEDULE) ? draft : live;
        List<TaskStepDefinition> steps = mine.contains(Field.STEPS) ? draft.steps : live.steps;
        if (restoreDeletedSteps) {
            Set<String> liveIds = new HashSet<>();
            for (TaskStepDefinition step : live.steps) liveIds.add(step.id);
            List<TaskStepDefinition> restore = new ArrayList<>(steps.size());
            for (TaskStepDefinition step : steps)
                restore.add(step.id != null && !liveIds.contains(step.id)
                        ? step.withIdentity(null, step.position) : step);
            steps = restore;
        }
        return new TaskDefinition(mine.contains(Field.TITLE) ? draft.title : live.title,
                mine.contains(Field.ESTIMATE) ? draft.estimatedMinutes : live.estimatedMinutes,
                schedule.fallbackSlot, schedule.recurrence, schedule.intervalDays, schedule.weekdayMask,
                schedule.timeOfDayMask, schedule.boundKind, schedule.boundUntilOn, schedule.boundWeeks,
                preserveBalance ? live.remainingCount : schedule.remainingCount, schedule.deadlineOn,
                mine.contains(Field.NOTE) ? draft.note : live.note,
                mine.contains(Field.MISSED_OCCURRENCES) ? draft.missedOccurrenceMode : live.missedOccurrenceMode,
                steps);
    }
}
