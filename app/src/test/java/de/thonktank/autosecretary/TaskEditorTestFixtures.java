package de.thonktank.autosecretary;

import java.util.ArrayList;
import java.util.List;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.TaskBoundKind;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TimeOfDay;

/** Concise task fixtures that retain existing step identities when their labels change. */
final class TaskEditorTestFixtures {
    private TaskEditorTestFixtures() { }

    static EditorUiState withLabels(EditorUiState state, String title, TaskSlot slot,
                                    Recurrence recurrence, int intervalDays, int weekdayMask,
                                    List<String> labels) {
        TaskEditorDraft draft = state.draft;
        List<EditorStepState> steps = new ArrayList<>();
        for (int index = 0; index < labels.size(); index++) {
            EditorStepState old = index < draft.steps.size() ? draft.steps.get(index)
                    : EditorStepState.blank(draft.nextDraftIdentity + index);
            steps.add(old.withText(labels.get(index)));
        }
        int times = recurrence == Recurrence.ONCE ? 0 : TimeOfDay.fromSlot(slot).bit;
        return state.withDraft(new TaskEditorDraft(title, slot, draft.estimatedMinutes,
                recurrence, intervalDays, weekdayMask, times, TaskBoundKind.FOREVER,
                null, null, null, null, draft.note, draft.missedOccurrenceMode, steps,
                draft.nextDraftIdentity + Math.max(0, labels.size() - draft.steps.size())));
    }
}
