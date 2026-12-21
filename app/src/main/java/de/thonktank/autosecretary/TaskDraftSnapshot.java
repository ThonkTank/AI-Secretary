package de.thonktank.autosecretary;

import android.os.Bundle;

import java.util.Objects;

import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskTitle;

/** Semantic baseline over an immutable draft; draft identities are not user edits. */
public final class TaskDraftSnapshot {
    private final TaskEditorDraft draft;
    private final String title;
    private final boolean legacyDifferent;

    private TaskDraftSnapshot(TaskEditorDraft draft, boolean legacyDifferent) {
        this.draft = draft;
        title = TaskTitle.normalize(draft.title);
        this.legacyDifferent = legacyDifferent;
    }

    public static TaskDraftSnapshot from(TaskEditorDraft draft) {
        return new TaskDraftSnapshot(draft, false);
    }

    public TaskDefinition definition() { return draft.definition(); }

    boolean hasExhaustedCount() {
        return draft.boundKind == TaskBoundKind.N_TIMES && Integer.valueOf(0).equals(draft.remainingCount);
    }

    Bundle toBundle() {
        Bundle fields = draft.toBundle();
        // Keep the installed baseline format: normalized title and no draft ID allocation cursor.
        fields.putString("title", title);
        fields.putInt("next_id", 1);
        Bundle bundle = new Bundle();
        bundle.putBundle("draft", fields);
        bundle.putBoolean("legacy_different", legacyDifferent);
        return bundle;
    }

    static TaskDraftSnapshot fromBundle(Bundle bundle, TaskEditorDraft fallback) {
        if (bundle == null || bundle.getBundle("draft") == null) return from(fallback);
        return new TaskDraftSnapshot(TaskEditorDraft.fromBundle(bundle.getBundle("draft")),
                bundle.getBoolean("legacy_different"));
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof TaskDraftSnapshot)) return false;
        TaskDraftSnapshot value = (TaskDraftSnapshot) other;
        TaskEditorDraft left = draft;
        TaskEditorDraft right = value.draft;
        return legacyDifferent == value.legacyDifferent && title.equals(value.title)
                && left.intervalDays == right.intervalDays && left.weekdayMask == right.weekdayMask
                && left.timeOfDayMask == right.timeOfDayMask
                && left.slot == right.slot && Objects.equals(left.estimatedMinutes, right.estimatedMinutes)
                && left.recurrence == right.recurrence && left.boundKind == right.boundKind
                && Objects.equals(left.boundUntilOn, right.boundUntilOn)
                && Objects.equals(left.boundWeeks, right.boundWeeks)
                && Objects.equals(left.remainingCount, right.remainingCount)
                && Objects.equals(left.deadlineOn, right.deadlineOn) && left.note.equals(right.note)
                && left.missedOccurrenceMode == right.missedOccurrenceMode
                && left.steps.equals(right.steps);
    }

    @Override public int hashCode() {
        return Objects.hash(title, draft.slot, draft.estimatedMinutes, draft.recurrence, draft.intervalDays,
                draft.weekdayMask, draft.timeOfDayMask, draft.boundKind, draft.boundUntilOn, draft.boundWeeks,
                draft.remainingCount, draft.deadlineOn, draft.note, draft.missedOccurrenceMode,
                draft.steps, legacyDifferent);
    }
}
