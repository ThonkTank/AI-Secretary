package de.thonktank.autosecretary.editor

import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.ValidationIssue
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TimeOfDay
import java.time.LocalDate
import java.util.Collections

/** Pure transitions for the complete editor, independent from Android views and callbacks. */
object TaskEditorStateReducer {
    @JvmStatic
    fun updateMissedOccurrenceMode(state: EditorUiState, value: MissedOccurrenceMode?): EditorUiState =
        state.withMissedOccurrenceMode(value)

    @JvmStatic
    fun addStep(state: EditorUiState): EditorUiState {
        val draft = state.draft
        val steps = ArrayList(draft.steps)
        val added = EditorStepState.blank(draft.nextDraftIdentity)
        steps.add(added)
        return state.withDraft(
            draft.copy(steps = steps, nextDraftIdentity = draft.nextDraftIdentity + 1),
            added.id,
        )
    }

    @JvmStatic
    fun updateStep(state: EditorUiState, index: Int, step: EditorStepState): EditorUiState {
        if (index !in state.draft.steps.indices) return state
        val steps = ArrayList(state.draft.steps)
        steps[index] = step
        return state.withDraft(state.draft.copy(steps = steps))
    }

    @JvmStatic
    fun removeStep(state: EditorUiState, index: Int): EditorUiState {
        if (index !in state.draft.steps.indices) return state
        val steps = ArrayList(state.draft.steps)
        steps.removeAt(index)
        return state.withDraft(state.draft.copy(steps = steps), null)
    }

    @JvmStatic
    fun moveStep(state: EditorUiState, from: Int, to: Int): EditorUiState {
        if (from !in state.draft.steps.indices || to !in state.draft.steps.indices || from == to)
            return state
        val steps = ArrayList(state.draft.steps)
        val moved = steps.removeAt(from)
        steps.add(to, moved)
        return state.withDraft(state.draft.copy(steps = steps))
    }

    @JvmStatic
    fun expandStep(state: EditorUiState, id: String?): EditorUiState =
        state.withDraft(state.draft, id)

    @JvmStatic
    fun updateTitle(state: EditorUiState, value: String?): EditorUiState =
        state.withDraft(state.draft.copy(title = value))

    @JvmStatic
    fun updateNote(state: EditorUiState, value: String?): EditorUiState =
        state.withDraft(state.draft.copy(note = value))

    @JvmStatic
    fun updateWeekdays(state: EditorUiState, value: Int): EditorUiState =
        state.withDraft(state.draft.copy(weekdayMask = value))

    @JvmStatic
    fun updateDuration(state: EditorUiState, value: Int?): EditorUiState =
        state.withDraft(state.draft.copy(estimatedMinutes = value))

    @JvmStatic
    fun updateInterval(state: EditorUiState, value: Int): EditorUiState =
        state.withDraft(state.draft.copy(intervalDays = value))

    @JvmStatic
    fun updateRecurrence(state: EditorUiState, recurrence: Recurrence?): EditorUiState {
        val draft = state.draft
        val times = if (recurrence == Recurrence.ONCE) 0
            else if (draft.timeOfDayMask == 0) TimeOfDay.fromSlot(draft.slot).bit
            else draft.timeOfDayMask
        val weekdays = if (recurrence == Recurrence.WEEKDAYS)
            if (draft.weekdayMask == 0) 1 else draft.weekdayMask
            else 0
        val deadline = if (recurrence == Recurrence.ONCE && draft.boundKind == TaskBoundKind.UNTIL_DATE)
            draft.boundUntilOn
            else if (recurrence == Recurrence.ONCE) draft.deadlineOn
            else null
        return state.withDraft(draft.copy(
            recurrence = recurrence,
            intervalDays = if (recurrence == Recurrence.INTERVAL) maxOf(2, draft.intervalDays) else 1,
            weekdayMask = weekdays,
            timeOfDayMask = times,
            boundKind = TaskBoundKind.FOREVER,
            boundUntilOn = null,
            boundWeeks = null,
            remainingCount = null,
            deadlineOn = deadline,
        ))
    }

    @JvmStatic
    fun toggleTime(state: EditorUiState, value: TimeOfDay): EditorUiState {
        val times = state.draft.timeOfDayMask xor value.bit
        if (times == 0) return state
        val slot = TimeOfDay.earliestSlot(times, state.draft.slot)
        return state.withDraft(state.draft.copy(slot = slot, timeOfDayMask = times))
    }

    @JvmStatic
    fun updateDeadline(state: EditorUiState, value: LocalDate?): EditorUiState =
        state.withDraft(state.draft.copy(deadlineOn = value))

    @JvmStatic
    fun updateBoundKind(state: EditorUiState, kind: TaskBoundKind?, today: LocalDate?): EditorUiState =
        state.withDraft(state.draft.copy(
            boundKind = kind,
            boundUntilOn = when (kind) {
                TaskBoundKind.UNTIL_DATE -> today
                TaskBoundKind.FOR_WEEKS -> today!!.plusWeeks(1)
                else -> null
            },
            boundWeeks = if (kind == TaskBoundKind.FOR_WEEKS) 1 else null,
            remainingCount = if (kind == TaskBoundKind.N_TIMES) 1 else null,
            deadlineOn = null,
        ))

    @JvmStatic
    fun updateBound(state: EditorUiState, until: LocalDate?, weeks: Int?, count: Int?): EditorUiState =
        state.withDraft(state.draft.copy(
            boundUntilOn = until,
            boundWeeks = weeks,
            remainingCount = count,
            deadlineOn = null,
        ))

    @JvmStatic
    fun navigate(state: EditorUiState, page: EditorUiState.Page?, returnToSummary: Boolean): EditorUiState =
        state.withPage(page, returnToSummary).withExpandedStep(null)

    @JvmStatic
    fun feedback(
        state: EditorUiState,
        issues: Set<ValidationIssue>,
        prompt: EditorUiState.Prompt?,
        storageError: String?,
    ): EditorUiState = state.withFeedback(issues, prompt, storageError)

    @JvmStatic
    fun validationAttempt(
        state: EditorUiState,
        page: EditorUiState.Page?,
        stepId: String?,
        issues: Set<ValidationIssue>,
    ): EditorUiState = state.withValidationAttempt(page, stepId, issues)

    @JvmStatic
    fun liveValidation(state: EditorUiState, allIssues: Set<ValidationIssue>): EditorUiState {
        val current = state.feedback
        if (current.attemptedPages.isEmpty() && current.attemptedStepIds.isEmpty()) return state
        val visible = LinkedHashSet<ValidationIssue>()
        for (issue in allIssues) {
            if ((issue.stepId == null && current.attemptedPages.contains(issue.field.page)) ||
                (issue.stepId != null && (current.attemptedPages.contains(EditorUiState.Page.STEPS) ||
                    current.attemptedStepIds.contains(issue.stepId)))) visible.add(issue)
        }
        return feedback(state, visible, current.prompt, current.storageError)
    }

    @JvmStatic
    fun advance(state: EditorUiState, allIssues: Set<ValidationIssue>): EditorUiState {
        val navigation = state.navigation
        if (issuesForPage(allIssues, navigation.page, null).isNotEmpty())
            return validationAttempt(state, navigation.page, null, allIssues)
        val target = if (navigation.returnToSummary) EditorUiState.Page.SUMMARY else next(navigation.page)
        return navigate(state, target, false)
    }

    @JvmStatic
    fun applyStepDetail(state: EditorUiState, allIssues: Set<ValidationIssue>): EditorUiState {
        val stepId = state.navigation.expandedStepId
        if (issuesForPage(allIssues, EditorUiState.Page.STEPS, stepId).isNotEmpty())
            return validationAttempt(state, EditorUiState.Page.STEPS, stepId, allIssues)
        return expandStep(state, null)
    }

    @JvmStatic
    fun hasVisibleBlockingIssue(state: EditorUiState, detail: Boolean): Boolean =
        issuesForPage(state.feedback.issues, state.navigation.page,
            if (detail) state.navigation.expandedStepId else null).isNotEmpty()

    @JvmStatic
    fun routeValidationFailure(state: EditorUiState, issues: Set<ValidationIssue>): EditorUiState =
        routeValidationFailure(state, issues, firstIssuePage(issues), firstStepIssue(issues))

    @JvmStatic
    fun routeValidationFailure(
        state: EditorUiState,
        issues: Set<ValidationIssue>,
        page: EditorUiState.Page?,
        stepId: String?,
    ): EditorUiState = state.withAllValidationAttempted(issues).withPage(page, true).withExpandedStep(stepId)

    @JvmStatic
    fun allValidationAttempted(state: EditorUiState, issues: Set<ValidationIssue>): EditorUiState =
        state.withAllValidationAttempted(issues)

    @JvmStatic
    fun saving(state: EditorUiState, value: Boolean): EditorUiState = state.withSaving(value)

    private fun issuesForPage(
        all: Set<ValidationIssue>,
        page: EditorUiState.Page?,
        stepId: String?,
    ): Set<ValidationIssue> {
        val result = LinkedHashSet<ValidationIssue>()
        for (issue in all)
            if (issue.belongsTo(page) && (stepId == null || issue.belongsToStep(stepId))) result.add(issue)
        return Collections.unmodifiableSet(result)
    }

    private fun firstIssuePage(issues: Set<ValidationIssue>): EditorUiState.Page {
        for (issue in issues)
            if (issue.belongsTo(EditorUiState.Page.TITLE)) return EditorUiState.Page.TITLE
        for (issue in issues)
            if (issue.belongsTo(EditorUiState.Page.SCHEDULE)) return EditorUiState.Page.SCHEDULE
        return EditorUiState.Page.STEPS
    }

    private fun firstStepIssue(issues: Set<ValidationIssue>): String? {
        for (issue in issues) if (issue.stepId != null) return issue.stepId
        return null
    }

    private fun next(page: EditorUiState.Page?): EditorUiState.Page = when (page) {
        EditorUiState.Page.TITLE -> EditorUiState.Page.SCHEDULE
        EditorUiState.Page.SCHEDULE -> EditorUiState.Page.STEPS
        else -> EditorUiState.Page.SUMMARY
    }
}
