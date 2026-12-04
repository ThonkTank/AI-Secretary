package de.thonktank.autosecretary

import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import de.thonktank.autosecretary.presentation.management.TaskManagementAction
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeFixture
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeHostView
import de.thonktank.autosecretary.presentation.management.TaskManagementPresentationState
import de.thonktank.autosecretary.presentation.management.TaskManagementSavedStateAdapter
import de.thonktank.autosecretary.presentation.management.TaskManagementUiState
import de.thonktank.autosecretary.presentation.tasklist.TaskListSavedControls
import java.time.LocalTime

/** Debug-only authoritative-state loop for phase-6a semantics and interaction verification. */
class TaskManagementComposeHarnessActivity : ComponentActivity(), TaskManagementActionSink {
    private companion object {
        const val STATE_PRESENTATION = "all_tasks_compose_presentation"
        const val STATE_LIST_CONTROLS = "task_list_controls"
    }
    private val adapter = TaskManagementSavedStateAdapter()
    private val catalog = TaskManagementComposeFixture.catalog()
    lateinit var taskManagement: TaskManagementComposeHostView
        private set
    var state: TaskManagementUiState = TaskManagementComposeFixture.state()
        private set
    var palette: DayPalette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT)
        private set
    var lastMove: String? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val management = savedInstanceState?.getBundle(STATE_PRESENTATION)?.let(adapter::decode)
            ?: TaskManagementPresentationState.defaults()
        val presentation = savedInstanceState?.getBundle(STATE_LIST_CONTROLS)?.let { controls ->
            management.withFilter(TaskListSavedControls.filter(controls))
                .withPriorityOrder(TaskListSavedControls.order(controls))
        } ?: management
        state = TaskManagementUiState.from(catalog, presentation)
        val root = FrameLayout(this)
        root.addView(ForestBackdropView(this).also { it.setPalette(palette) },
            FrameLayout.LayoutParams(-1, -1))
        taskManagement = TaskManagementComposeHostView(this).also { it.id = R.id.all_tasks_compose_host }
        root.addView(taskManagement, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        bind()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle(STATE_PRESENTATION, adapter.encode(state.presentation))
        outState.putBundle(STATE_LIST_CONTROLS, TaskListSavedControls.encode(state.filter, state.presentation.priorityOrder))
        super.onSaveInstanceState(outState)
    }

    fun render(value: TaskManagementUiState, palette: DayPalette = this.palette) {
        state = value
        this.palette = palette
        bind()
    }

    override fun emit(action: TaskManagementAction) {
        when (action) {
            is TaskManagementAction.QueryChanged -> update(state.withQuery(action.value))
            is TaskManagementAction.StatusChanged -> update(state.withStatus(action.value))
            is TaskManagementAction.SlotsChanged -> update(state.withSlots(action.value))
            is TaskManagementAction.RecurrencesChanged -> update(state.withRecurrences(action.value))
            is TaskManagementAction.WeekdayChanged -> update(state.withWeekday(action.value))
            is TaskManagementAction.ModeChanged -> update(state.withMode(action.value))
            is TaskManagementAction.ResetFilters -> update(state.resetVisibleFilters())
            is TaskManagementAction.CardToggled -> update(state.toggleExpanded(action.cardKey))
            is TaskManagementAction.EditTask -> lastMove = "edit-task:${action.taskId.value}"
            is TaskManagementAction.EditStep ->
                lastMove = "edit-step:${action.taskId.value}:${action.stepId.value}"
            is TaskManagementAction.AddStep -> lastMove = "add-step:${action.taskId.value}"
            is TaskManagementAction.DeleteRequested -> lastMove = "delete:${action.taskId.value}"
            is TaskManagementAction.ScheduleMoved -> lastMove = with(action.request) {
                "schedule:${entryId.value}:${targetSlot.name}:${beforeEntryId.orElse(null)?.value}"
            }
            is TaskManagementAction.StepMoved -> lastMove = with(action.request) {
                "step:${stepId.value}:${targetTaskId.value}:${beforeStepId.orElse(null)?.value}"
            }
            is TaskManagementAction.StepsSwapped -> lastMove = with(action.request) {
                "swap:${stepId.value}:${targetStepId.value}"
            }
            is TaskManagementAction.RequestAcknowledged,
            is TaskManagementAction.DeleteConfirmed -> Unit
            else -> Unit
        }
    }

    private fun update(value: TaskManagementUiState) {
        state = value
        bind()
    }

    private fun bind() = taskManagement.bind(state, palette, this)
}
