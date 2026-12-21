package de.thonktank.autosecretary.editor

import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.StepCadenceMode
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.TaskEditorValidator
import de.thonktank.autosecretary.ValidationIssue
import de.thonktank.autosecretary.domain.model.MissedOccurrenceMode
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TimeOfDay
import java.time.LocalDate
import java.util.Collections

/** Pure transitions for the complete editor, independent from Android views and callbacks. */
object TaskEditorStateReducer {
    enum class Effect { NONE, SAVE, DELETE, DISMISS }

    class Transition(
        @JvmField val state: EditorUiState,
        @JvmField val effect: Effect = Effect.NONE,
    )

    /** The owner supplies its current state; actions carry no rendered state or list indices. */
    @JvmStatic
    fun reduce(state: EditorUiState, action: TaskEditorAction, today: LocalDate): Transition {
        val intent = (action as? TaskEditorAction.Command)?.intent
        if (!state.open || state.saving) return Transition(state)
        if (state.loading) return Transition(state,
            if (intent == TaskEditorAction.Intent.BACK || intent == TaskEditorAction.Intent.REQUEST_CLOSE)
                Effect.DISMISS else Effect.NONE)

        val conflict = state.conflict
        if (conflict != null) {
            return when {
                action is TaskEditorAction.ConflictChoice && conflict.fields.contains(action.field) ->
                    Transition(state.withConflict(conflict.choose(action.field, action.mine)))
                intent == TaskEditorAction.Intent.BACK || intent == TaskEditorAction.Intent.CLOSE_CONFLICT ->
                    Transition(state.withConflict(null))
                intent == TaskEditorAction.Intent.SAVE && conflict.complete() -> try {
                    validatedSave(state.resolvedConflict(), today)
                } catch (error: IllegalArgumentException) {
                    Transition(state.withFeedback(state.feedback.issues, EditorUiState.Prompt.NONE, error.message))
                }
                else -> Transition(state)
            }
        }

        if (state.feedback.prompt != EditorUiState.Prompt.NONE) {
            return when {
                intent == TaskEditorAction.Intent.BACK || intent == TaskEditorAction.Intent.CANCEL_PROMPT ->
                    emitted(showPrompt(state, EditorUiState.Prompt.NONE), today)
                action is TaskEditorAction.Confirmation && action.expected == state.feedback.prompt -> Transition(state, when (state.feedback.prompt) {
                    EditorUiState.Prompt.DISCARD -> Effect.DISMISS
                    EditorUiState.Prompt.DELETE -> if (state.taskId != null) Effect.DELETE else Effect.NONE
                    else -> Effect.NONE
                })
                else -> Transition(state)
            }
        }

        if (state.navigation.addingSteps) {
            val id = state.navigation.expandedStepId
            if (intent == TaskEditorAction.Intent.BACK ||
                (action is TaskEditorAction.StepRemoved && action.stepId == id)) {
                val index = state.draft.steps.indexOfFirst { it.id == id }
                if (intent != TaskEditorAction.Intent.BACK || state.draft.steps.getOrNull(index)?.text.isNullOrBlank())
                    return emitted(removeStep(state, index), today)
            }
            if (intent == TaskEditorAction.Intent.APPLY_STEP_DETAIL || intent == TaskEditorAction.Intent.SAVE ||
                intent == TaskEditorAction.Intent.BACK || action is TaskEditorAction.StepExpanded ||
                action is TaskEditorAction.Navigate || action is TaskEditorAction.StepRemoved ||
                action is TaskEditorAction.StepMoved || action is TaskEditorAction.StepDay) {
                val checked = applyStepDetail(state, TaskEditorValidator().issues(state, today))
                if (checked.navigation.addingSteps) return emitted(checked, today)
                val added = splitBatch(checked, id)
                if (intent == TaskEditorAction.Intent.APPLY_STEP_DETAIL || intent == TaskEditorAction.Intent.BACK)
                    return emitted(added, today)
                return reduce(added, action, today)
            }
        }
        val draft = state.draft
        val next = when (action) {
            is TaskEditorAction.Title -> updateTitle(state, action.value)
            is TaskEditorAction.Note -> updateNote(state, action.value)
            is TaskEditorAction.Duration -> updateDuration(state, action.value)
            is TaskEditorAction.RecurrenceSelected -> updateRecurrence(state, action.value)
            is TaskEditorAction.WeekdayToggled -> if (draft.recurrence == Recurrence.WEEKDAYS)
                updateWeekdays(state, draft.weekdayMask xor action.bit) else state
            is TaskEditorAction.IntervalChanged -> if (draft.recurrence == Recurrence.INTERVAL)
                updateInterval(state, action.value) else state
            is TaskEditorAction.TimeToggled -> if (draft.recurrence != Recurrence.ONCE)
                toggleTime(state, action.value) else state.withDraft(draft.copy(slot = action.value.slot))
            is TaskEditorAction.DeadlineSelected -> if (draft.recurrence == Recurrence.ONCE)
                updateDeadline(state, action.value) else state
            is TaskEditorAction.BoundKindSelected -> if (draft.recurrence != Recurrence.ONCE && draft.boundKind != action.value)
                updateBoundKind(state, action.value, today) else state
            is TaskEditorAction.BoundDateChanged -> if (draft.boundKind == TaskBoundKind.UNTIL_DATE)
                updateBound(state, action.value, null, null) else state
            is TaskEditorAction.BoundWeeksChanged -> if (draft.boundKind == TaskBoundKind.FOR_WEEKS)
                updateBound(state, action.value?.let { today.plusWeeks(it.toLong()) }, action.value, null) else state
            is TaskEditorAction.BoundCountChanged -> if (draft.boundKind == TaskBoundKind.N_TIMES)
                updateBound(state, null, null, action.value) else state
            is TaskEditorAction.MissedOccurrencesChanged -> updateMissedOccurrenceMode(state, action.value)
            is TaskEditorAction.StepChanged -> {
                val index = draft.steps.indexOfFirst { it.id == action.stepId }
                if (index < 0) state else {
                    val previous = draft.steps[index]
                    val changed = action.change.apply(previous)
                    val updated = if (state.taskId != null && draft.recurrence == Recurrence.WEEKDAYS &&
                        draft.weekdayMask != 0 && changed.cadenceMode == StepCadenceMode.WEEKDAYS &&
                        changed.weekdayMask and draft.weekdayMask == 0) {
                        when {
                            previous.cadenceMode != StepCadenceMode.WEEKDAYS ->
                                changed.withWeekdayMask(Integer.lowestOneBit(draft.weekdayMask))
                            previous.weekdayMask and draft.weekdayMask != 0 -> previous
                            else -> changed
                        }
                    } else changed
                    if (updated == previous) state else updateStep(state, index, updated)
                }
            }
            is TaskEditorAction.StepDay -> editDay(state, action)
            is TaskEditorAction.StepMoved -> moveStepById(state, action)
            is TaskEditorAction.StepExpanded -> if (action.stepId == null || draft.steps.any { it.id == action.stepId })
                expandStep(state, action.stepId) else state
            is TaskEditorAction.StepRemoved -> removeStep(state, draft.steps.indexOfFirst { it.id == action.stepId })
            is TaskEditorAction.Navigate -> navigate(state, action.page, action.returnToSummary)
            is TaskEditorAction.ConflictChoice, is TaskEditorAction.Confirmation -> state
            is TaskEditorAction.Command -> when (action.intent) {
                TaskEditorAction.Intent.CUSTOM_DURATION -> updateDuration(state, draft.estimatedMinutes ?: 20)
                TaskEditorAction.Intent.ADD_STEP -> addStep(state)
                TaskEditorAction.Intent.BEGIN_BATCH -> if (state.taskId != null && !state.navigation.addingSteps)
                    addStep(state).startingBatch() else state
                TaskEditorAction.Intent.UNDO -> state // The session owns the undo stack.
                TaskEditorAction.Intent.ADVANCE -> advance(state, TaskEditorValidator().issues(state, today))
                TaskEditorAction.Intent.APPLY_STEP_DETAIL -> applyStepDetail(state, TaskEditorValidator().issues(state, today))
                TaskEditorAction.Intent.PREVIOUS -> previous(state)
                TaskEditorAction.Intent.BACK -> return back(state, today)
                TaskEditorAction.Intent.REQUEST_CLOSE -> return requestClose(state, today)
                TaskEditorAction.Intent.REQUEST_DELETE -> if (state.taskId != null)
                    showPrompt(state, EditorUiState.Prompt.DELETE) else state
                TaskEditorAction.Intent.SAVE -> return validatedSave(state, today)
                TaskEditorAction.Intent.CANCEL_PROMPT,
                TaskEditorAction.Intent.CLOSE_CONFLICT -> state
            }
            else -> throw IllegalArgumentException("Not an editor interaction: " + action.javaClass.name)
        }
        return if (next === state) Transition(state) else emitted(next, today)
    }

    private fun emitted(state: EditorUiState, today: LocalDate): Transition =
        Transition(liveValidation(state, TaskEditorValidator().issues(state, today)))

    private fun validatedSave(state: EditorUiState, today: LocalDate): Transition {
        val issues = TaskEditorValidator().issues(state, today)
        return if (issues.isEmpty()) Transition(state, Effect.SAVE)
            else emitted(routeValidationFailure(state, issues), today)
    }

    private fun requestClose(state: EditorUiState, today: LocalDate): Transition =
        if (state.dirty) emitted(showPrompt(state, EditorUiState.Prompt.DISCARD), today)
        else Transition(state, Effect.DISMISS)

    private fun showPrompt(state: EditorUiState, prompt: EditorUiState.Prompt): EditorUiState =
        feedback(state, state.feedback.issues, prompt, state.feedback.storageError)

    private fun back(state: EditorUiState, today: LocalDate): Transition = when {
        state.navigation.expandedStepId != null -> emitted(expandStep(state, null), today)
        state.navigation.returnToSummary -> emitted(navigate(state, EditorUiState.Page.SUMMARY, false), today)
        state.navigation.page == EditorUiState.Page.TITLE -> requestClose(state, today)
        state.navigation.page == EditorUiState.Page.SUMMARY && state.taskId != null -> requestClose(state, today)
        else -> emitted(previous(state), today)
    }

    private fun previous(state: EditorUiState): EditorUiState {
        val target = when (state.navigation.page) {
            EditorUiState.Page.TITLE, EditorUiState.Page.SCHEDULE -> EditorUiState.Page.TITLE
            EditorUiState.Page.STEPS -> EditorUiState.Page.SCHEDULE
            EditorUiState.Page.SUMMARY -> EditorUiState.Page.STEPS
        }
        return navigate(state, if (state.navigation.returnToSummary) EditorUiState.Page.SUMMARY else target, false)
    }

    private fun splitBatch(state: EditorUiState, id: String): EditorUiState {
        val draft = state.draft
        val index = draft.steps.indexOfFirst { it.id == id }
        val source = draft.steps.getOrNull(index) ?: return state
        var next = draft.nextDraftIdentity
        val additions = source.text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }
            .mapIndexed { i, name ->
                EditorStepState(if (i == 0) id else EditorStepState.blank(next++).id, name,
                    source.cadenceMode, source.weekdayMask, source.intervalDays,
                    source.prescription, source.note, source.activationKind)
            }.toList()
        val steps = draft.steps.toMutableList()
        steps.removeAt(index)
        steps.addAll(index, additions)
        return state.withDraft(draft.copy(steps = steps, nextDraftIdentity = next))
    }

    private fun editDay(state: EditorUiState, action: TaskEditorAction.StepDay): EditorUiState {
        val draft = state.draft
        val index = draft.steps.indexOfFirst { it.id == action.stepId }
        val step = draft.steps.getOrNull(index) ?: return state
        if (draft.recurrence == Recurrence.ONCE || step.cadenceMode == StepCadenceMode.INTERVAL) return state
        val allowed = if (draft.recurrence == Recurrence.WEEKDAYS) draft.weekdayMask else 0x7f
        val mask = if (step.cadenceMode == StepCadenceMode.ALWAYS) allowed else step.weekdayMask
        val target = 1 shl action.target.ordinal
        if (allowed and target == 0) return state
        val next = action.source?.let {
            val source = 1 shl it.ordinal
            if (mask and allowed and source == 0 || mask and target != 0) return state
            (mask xor source) or target
        } ?: (mask xor target)
        if (next and allowed == 0) return state
        return updateStep(state, index, if (next == 0x7f) step.withCadenceMode(StepCadenceMode.ALWAYS)
            else step.withWeekdayMask(next))
    }

    private fun moveStepById(state: EditorUiState, action: TaskEditorAction.StepMoved): EditorUiState {
        val from = state.draft.steps.indexOfFirst { it.id == action.stepId }
        val anchor = state.draft.steps.indexOfFirst { it.id == action.anchorId }
        if (from < 0 || anchor < 0 || from == anchor) return state
        val destination = anchor + (if (action.after) 1 else 0) - (if (from < anchor) 1 else 0)
        return moveStep(state, from, destination)
    }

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
