package de.thonktank.autosecretary.presentation.management

import android.content.Context
import android.util.AttributeSet
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.domain.model.ScheduleEntryId
import de.thonktank.autosecretary.domain.model.FlowRunSummary
import de.thonktank.autosecretary.domain.model.TaskId
import de.thonktank.autosecretary.domain.model.TaskStepId
import de.thonktank.autosecretary.domain.schedule.ScheduleMoveRequest
import de.thonktank.autosecretary.domain.steps.StepMoveRequest
import de.thonktank.autosecretary.domain.steps.StepSwapRequest
import java.time.LocalTime
import java.util.Optional

/**
 * The host owns no presentation state. Inputs become visible only after the existing
 * TaskManagementViewModel publishes them again and [bind] receives that authoritative value.
 */
class TaskManagementComposeHostView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AbstractComposeView(context, attrs) {
    private var screenState by mutableStateOf(TaskManagementUiState.empty())
    private var palette by mutableStateOf(DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO))
    private var actions: TaskManagementActionSink? = null
    private var transientEpoch by mutableIntStateOf(0)
    private var dragSourceKey by mutableStateOf<String?>(null)
    private var forcedFilterSheet by mutableStateOf(false)
    private var flowRuns by mutableStateOf<List<FlowRunSummary>>(emptyList())
    private var nowEpochMillis by mutableStateOf(0L)
    private var openFlowRuns: Runnable? = null
    private var viewportState: LazyListState? = null

    init {
        setViewCompositionStrategy(
            ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool,
        )
    }

    @JvmOverloads
    fun bind(
        state: TaskManagementUiState,
        palette: DayPalette,
        actions: TaskManagementActionSink,
        flowRuns: List<FlowRunSummary> = emptyList(),
        nowEpochMillis: Long = 0L,
        openFlowRuns: Runnable = Runnable { },
    ) {
        this.actions = actions
        this.screenState = state
        this.palette = palette
        this.flowRuns = flowRuns
        this.nowEpochMillis = nowEpochMillis
        this.openFlowRuns = openFlowRuns
    }

    fun setDragSourceForTest(key: String?) {
        dragSourceKey = key
    }

    fun openFilterSheetForTest(open: Boolean) {
        forcedFilterSheet = open
    }

    fun runningFlowCountForTest(): Int = flowRuns.size

    /** Main-thread, read-only snapshot of the real LazyColumn; never a synthetic drag. */
    data class ViewportSnapshot(val firstIndex: Int, val offset: Int, val scrolling: Boolean)

    fun viewportForTest(): ViewportSnapshot {
        val viewport = checkNotNull(viewportState) { "Task management list is not mounted" }
        return ViewportSnapshot(viewport.firstVisibleItemIndex,
            viewport.firstVisibleItemScrollOffset, viewport.isScrollInProgress)
    }

    fun openFlowRunsForTest() {
        openFlowRuns?.run()
    }

    fun dispatchDropForTest(sourceKey: String, targetKey: String): Boolean =
        TaskManagementComposeDispatcher(screenState, callbacks()).drop(sourceKey, targetKey)

    fun closeTransientState() {
        transientEpoch++
    }

    fun dispose() {
        actions = null
        openFlowRuns = null
        disposeComposition()
    }

    @Composable
    override fun Content() {
        key(transientEpoch) {
            val viewport = rememberLazyListState()
            DisposableEffect(viewport) {
                viewportState = viewport
                onDispose { if (viewportState === viewport) viewportState = null }
            }
            TaskManagementComposeScreen(
                state = screenState,
                palette = palette,
                callbacks = callbacks(),
                dragSourceKey = dragSourceKey,
                forcedFilterSheet = forcedFilterSheet,
                flowRuns = flowRuns,
                nowEpochMillis = nowEpochMillis,
                onOpenFlowRuns = { openFlowRuns?.run() },
                listState = viewport,
            )
        }
    }

    private fun callbacks() = TaskManagementComposeCallbacks(
        onQuery = { emit(TaskManagementAction.queryChanged(it)) },
        onStatus = { emit(TaskManagementAction.statusChanged(it)) },
        onSlots = { emit(TaskManagementAction.slotsChanged(it)) },
        onRecurrences = { emit(TaskManagementAction.recurrencesChanged(it)) },
        onWeekday = { emit(TaskManagementAction.weekdayChanged(it)) },
        onMode = { emit(TaskManagementAction.modeChanged(it)) },
        onResetFilters = { emit(TaskManagementAction.resetFilters()) },
        onToggleTask = { emit(TaskManagementAction.cardToggled(it)) },
        onEditTask = { emit(TaskManagementAction.editTask(TaskId.of(it))) },
        onEditStep = { taskId, stepId ->
            emit(TaskManagementAction.editStep(TaskId.of(taskId), TaskStepId.of(stepId)))
        },
        onAddStep = { emit(TaskManagementAction.addStep(TaskId.of(it))) },
        onDeleteTask = { taskId, title ->
            emit(TaskManagementAction.deleteRequested(TaskId.of(taskId), title))
        },
        onMoveSchedule = { entryId, slot, before ->
            emit(TaskManagementAction.scheduleMoved(ScheduleMoveRequest(
                ScheduleEntryId.of(entryId),
                slot,
                Optional.ofNullable(before).map(ScheduleEntryId::of),
            )))
        },
        onMoveStep = { stepId, taskId, before ->
            emit(TaskManagementAction.stepMoved(StepMoveRequest(
                TaskStepId.of(stepId),
                TaskId.of(taskId),
                Optional.ofNullable(before).map(TaskStepId::of),
            )))
        },
        onSwapSteps = { stepId, targetId ->
            emit(TaskManagementAction.stepsSwapped(StepSwapRequest(
                TaskStepId.of(stepId),
                TaskStepId.of(targetId),
            )))
        },
    )

    private fun emit(action: TaskManagementAction) {
        actions?.emit(action)
    }
}
