package de.thonktank.autosecretary;

import android.os.Bundle;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskDetails;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.model.TimeOfDay;
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode;

/** Immutable editor state facade with separated draft, navigation and feedback components. */
public final class EditorUiState {
    private static final int BUNDLE_VERSION = 4;
    public enum Prompt { NONE, DISCARD, DELETE }
    public enum Page { TITLE, SCHEDULE, STEPS, SUMMARY }

    public final boolean open;
    public final boolean loading;
    public final boolean saving;
    public final String taskId;
    public final TaskEditorDraft draft;
    public final TaskEditorNavigation navigation;
    public final TaskEditorFeedback feedback;
    public final TaskDraftSnapshot baseline;
    public final TaskEditorConflict conflict;
    public final boolean dirty;

    // Compatibility projections used by the public listener contract and existing callers.
    public final String title;
    public final TaskSlot slot;
    public final Integer estimatedMinutes;
    public final Recurrence recurrence;
    public final int intervalDays;
    public final int weekdayMask;
    public final int timeOfDayMask;
    public final TaskBoundKind boundKind;
    public final LocalDate boundUntilOn;
    public final Integer boundWeeks;
    public final Integer remainingCount;
    public final LocalDate deadlineOn;
    public final String note;
    public final MissedOccurrenceMode missedOccurrenceMode;
    public final List<EditorStepState> stepStates;
    public final int nextDraftIdentity;
    public final String expandedStepId;
    public final Page page;
    public final boolean returnToSummary;
    public final Set<ValidationIssue> issues;
    public final Set<Page> attemptedPages;
    public final Set<String> attemptedStepIds;
    public final Prompt prompt;
    public final String storageError;

    EditorUiState(boolean open, boolean loading, boolean saving, String taskId,
                  TaskEditorDraft draft, TaskEditorNavigation navigation,
                  TaskEditorFeedback feedback, TaskDraftSnapshot baseline) {
        this(open, loading, saving, taskId, draft, navigation, feedback, baseline, null);
    }

    private EditorUiState(boolean open, boolean loading, boolean saving, String taskId,
                          TaskEditorDraft draft, TaskEditorNavigation navigation,
                          TaskEditorFeedback feedback, TaskDraftSnapshot baseline, TaskEditorConflict conflict) {
        this.conflict = conflict;
        this.open = open; this.loading = loading; this.saving = saving; this.taskId = taskId;
        this.draft = draft; this.navigation = navigation; this.feedback = feedback;
        this.baseline = baseline == null ? draft.snapshot() : baseline;
        dirty = !this.baseline.equals(draft.snapshot());
        title = draft.title; slot = draft.slot; estimatedMinutes = draft.estimatedMinutes;
        recurrence = draft.recurrence; intervalDays = draft.intervalDays;
        weekdayMask = draft.weekdayMask; timeOfDayMask = draft.timeOfDayMask;
        boundKind = draft.boundKind; boundUntilOn = draft.boundUntilOn;
        boundWeeks = draft.boundWeeks; remainingCount = draft.remainingCount;
        deadlineOn = draft.deadlineOn; note = draft.note; stepStates = draft.steps;
        missedOccurrenceMode = draft.missedOccurrenceMode;
        nextDraftIdentity = draft.nextDraftIdentity;
        expandedStepId = navigation.expandedStepId; page = navigation.page;
        returnToSummary = navigation.returnToSummary;
        issues = feedback.issues; attemptedPages = feedback.attemptedPages;
        attemptedStepIds = feedback.attemptedStepIds; prompt = feedback.prompt;
        storageError = feedback.storageError;
    }

    public static EditorUiState closed() { return base(false, false, null); }
    public static EditorUiState create() { return create(TaskSlot.MORNING); }

    public static EditorUiState create(TaskSlot slot) {
        TaskEditorDraft draft = new TaskEditorDraft("", slot, null, Recurrence.DAILY, 2, 0,
                TimeOfDay.fromSlot(slot).bit, TaskBoundKind.FOREVER, null, null, null, null,
                "", MissedOccurrenceMode.COLLAPSE, Collections.emptyList(), 1);
        return new EditorUiState(true, false, false, null, draft,
                new TaskEditorNavigation(Page.TITLE, false, null),
                TaskEditorFeedback.empty(), null);
    }

    public static EditorUiState loading(String taskId) { return base(true, true, taskId); }

    private static EditorUiState base(boolean open, boolean loading, String taskId) {
        TaskEditorDraft draft = new TaskEditorDraft("", TaskSlot.MORNING, null,
                Recurrence.ONCE, 2, 0, 0, TaskBoundKind.FOREVER, null, null, null, null,
                "", Collections.emptyList(), 1);
        return new EditorUiState(open, loading, false, taskId, draft,
                new TaskEditorNavigation(taskId == null ? Page.TITLE : Page.SUMMARY,
                        false, null), TaskEditorFeedback.empty(), null);
    }

    public static EditorUiState edit(TaskDetails details) {
        List<EditorStepState> steps = new ArrayList<>();
        for (TaskStepTemplate value : details.stepTemplates) steps.add(EditorStepState.from(value));
        TaskEditorDraft draft = new TaskEditorDraft(details.title, details.slot,
                details.estimatedMinutes, details.recurrence, details.intervalDays,
                details.weekdayMask, details.timeOfDayMask, details.boundKind,
                details.boundUntilOn, details.boundWeeks, details.remainingCount,
                details.deadlineOn, details.note, details.missedOccurrenceMode, steps, 1);
        return new EditorUiState(true, false, false, details.id.value, draft,
                new TaskEditorNavigation(Page.SUMMARY, false, null),
                TaskEditorFeedback.empty(), null);
    }

    public EditorUiState withDraft(String title, TaskSlot slot, Recurrence recurrence,
                                   int intervalDays, int weekdayMask, List<String> labels) {
        List<EditorStepState> values = new ArrayList<>();
        for (int index = 0; index < labels.size(); index++) {
            EditorStepState old = index < stepStates.size() ? stepStates.get(index)
                    : EditorStepState.blank(nextDraftIdentity + index);
            values.add(old.withText(labels.get(index)));
        }
        int times = recurrence == Recurrence.ONCE ? 0 : TimeOfDay.fromSlot(slot).bit;
        return draft(title, slot, estimatedMinutes, recurrence, intervalDays, weekdayMask,
                times, TaskBoundKind.FOREVER, null, null, null, null, note, values,
                expandedStepId, nextDraftIdentity + Math.max(0, labels.size() - stepStates.size()));
    }

    public EditorUiState draft(String title, TaskSlot slot, Integer estimatedMinutes,
                               Recurrence recurrence, int intervalDays, int weekdayMask,
                               int timeOfDayMask, TaskBoundKind boundKind,
                               LocalDate boundUntilOn, Integer boundWeeks,
                               Integer remainingCount, LocalDate deadlineOn, String note,
                               List<EditorStepState> steps, String expandedStepId,
                               int nextDraftIdentity) {
        TaskEditorDraft value = draft.withValues(title, slot, estimatedMinutes, recurrence,
                intervalDays, weekdayMask, timeOfDayMask, boundKind, boundUntilOn, boundWeeks,
                remainingCount, deadlineOn, note, steps, nextDraftIdentity);
        return new EditorUiState(open, loading, saving, taskId, value,
                navigation.withExpandedStep(expandedStepId),
                new TaskEditorFeedback(Collections.emptySet(), attemptedPages, attemptedStepIds,
                        Prompt.NONE, ""), baseline);
    }

    public EditorUiState withFeedback(Set<ValidationIssue> issues, Prompt prompt,
                                      String storageError) {
        return new EditorUiState(open, loading, saving, taskId, draft, navigation,
                new TaskEditorFeedback(issues, attemptedPages, attemptedStepIds, prompt,
                        storageError), baseline, conflict);
    }

    public EditorUiState withValidationAttempt(Page attemptedPage, String attemptedStepId,
                                               Set<ValidationIssue> visibleIssues) {
        Set<Page> pages = new LinkedHashSet<>(attemptedPages);
        Set<String> steps = new LinkedHashSet<>(attemptedStepIds);
        if (attemptedStepId == null) pages.add(attemptedPage); else steps.add(attemptedStepId);
        return new EditorUiState(open, loading, saving, taskId, draft, navigation,
                new TaskEditorFeedback(visibleIssues, pages, steps, prompt, storageError), baseline);
    }

    public EditorUiState withAllValidationAttempted(Set<ValidationIssue> visibleIssues) {
        Set<Page> pages = new LinkedHashSet<>(attemptedPages);
        pages.add(Page.TITLE); pages.add(Page.SCHEDULE); pages.add(Page.STEPS);
        Set<String> steps = new LinkedHashSet<>(attemptedStepIds);
        for (EditorStepState step : stepStates) steps.add(step.id);
        return new EditorUiState(open, loading, saving, taskId, draft, navigation,
                new TaskEditorFeedback(visibleIssues, pages, steps, prompt, storageError), baseline);
    }

    public EditorUiState withSaving(boolean value) {
        return new EditorUiState(open, loading, value, taskId, draft, navigation, feedback, baseline);
    }

    public EditorUiState withMissedOccurrenceMode(MissedOccurrenceMode value) {
        return new EditorUiState(open, loading, saving, taskId,
                draft.withMissedOccurrenceMode(value), navigation, feedback, baseline);
    }

    public EditorUiState withPage(Page value, boolean returnValue) {
        return new EditorUiState(open, loading, saving, taskId, draft,
                navigation.withPage(value, returnValue), feedback, baseline);
    }

    public EditorUiState withExpandedStep(String id) {
        return new EditorUiState(open, loading, saving, taskId, draft,
                navigation.withExpandedStep(id), feedback, baseline);
    }

    public EditorUiState withConflict(TaskEditorConflict value) {
        return new EditorUiState(open, false, false, taskId, draft, navigation,
                TaskEditorFeedback.empty(), baseline, value);
    }

    EditorUiState resolvedConflict() {
        return new EditorUiState(open, false, false, taskId, TaskEditorDraft.from(conflict.resolve()),
                new TaskEditorNavigation(Page.SUMMARY, false, null), TaskEditorFeedback.empty(),
                conflict.current.snapshot());
    }

    public TaskDefinition definition() { return draft.definition(); }

    public Bundle toBundle() {
        Bundle bundle = new Bundle();
        bundle.putInt("format_version", BUNDLE_VERSION);
        bundle.putBoolean("open", open); bundle.putBoolean("loading", loading);
        bundle.putBoolean("saving", saving); bundle.putString("task_id", taskId);
        bundle.putBundle("draft", draft.toBundle());
        bundle.putBundle("navigation", navigation.toBundle());
        bundle.putBundle("feedback", feedback.toBundle());
        bundle.putBundle("baseline", baseline.toBundle());
        if (conflict != null) bundle.putBundle("conflict", conflict.toBundle());
        return bundle;
    }

    public static EditorUiState fromBundle(Bundle bundle) {
        if (bundle == null || !bundle.getBoolean("open", false)) return closed();
        if (bundle.getInt("format_version") != BUNDLE_VERSION || bundle.getBundle("draft") == null)
            return closed();
        TaskEditorDraft draft = TaskEditorDraft.fromBundle(bundle.getBundle("draft"));
        Page fallback = bundle.getString("task_id") == null ? Page.TITLE : Page.SUMMARY;
        return new EditorUiState(true, bundle.getBoolean("loading"),
                bundle.getBoolean("saving"), bundle.getString("task_id"), draft,
                TaskEditorNavigation.fromBundle(bundle.getBundle("navigation"), fallback),
                TaskEditorFeedback.fromBundle(bundle.getBundle("feedback")),
                TaskDraftSnapshot.fromBundle(bundle.getBundle("baseline"), draft),
                TaskEditorConflict.fromBundle(bundle.getBundle("conflict")));
    }
}
