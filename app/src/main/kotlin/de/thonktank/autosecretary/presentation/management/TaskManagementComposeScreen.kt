package de.thonktank.autosecretary.presentation.management

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.domain.model.FlowRunSummary

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TaskManagementComposeScreen(
    state: TaskManagementUiState,
    palette: DayPalette,
    callbacks: TaskManagementComposeCallbacks,
    modifier: Modifier = Modifier,
    dragSourceKey: String? = null,
    forcedFilterSheet: Boolean = false,
    flowRuns: List<FlowRunSummary> = emptyList(),
    nowEpochMillis: Long = 0L,
    onOpenFlowRuns: () -> Unit = { },
    listState: LazyListState = rememberLazyListState(),
) {
    var filterSheetOpen by remember { mutableStateOf(false) }
    var openTaskMenu by remember { mutableStateOf<String?>(null) }
    var selectedSwapStep by remember { mutableStateOf<String?>(null) }
    var activeDragKey by remember { mutableStateOf<String?>(null) }
    var dragPointerY by remember { mutableFloatStateOf(Float.NaN) }
    var listBounds by remember { mutableStateOf(Rect.Zero) }
    val rowBounds = remember { mutableStateMapOf<String, Rect>() }
    val rows = remember(state) { TaskManagementRow.project(state) }
    val draggableRowKeys = remember(rows) {
        rows.asSequence()
            .filter { row ->
                row.kind == TaskManagementRow.Kind.SCHEDULE ||
                    row.kind == TaskManagementRow.Kind.STEP && !row.placement.archived
            }
            .mapTo(mutableSetOf()) { it.key }
    }
    val dispatcher = remember(state, callbacks) { TaskManagementComposeDispatcher(state, callbacks, rows) }
    val visibleDragKey = dragSourceKey ?: activeDragKey
    val activeDropKey = if (visibleDragKey != null && dragPointerY.isFinite()) {
        nearestDropTarget(dragPointerY, visibleDragKey, rowBounds)
    } else null
    val density = LocalDensity.current
    val edgeSizePx = with(density) { 64.dp.toPx() }
    val edgeSpeedPx = with(density) { 460.dp.toPx() }

    fun clearDrag() {
        activeDragKey = null
        dragPointerY = Float.NaN
    }

    val edgeVelocity = if (activeDragKey == null) 0f
        else edgeScrollVelocity(dragPointerY, listBounds, edgeSizePx, edgeSpeedPx)
    val edgeDirection = when {
        edgeVelocity < 0f -> -1
        edgeVelocity > 0f -> 1
        else -> 0
    }
    val currentVelocity by rememberUpdatedState(edgeVelocity)
    // Keep a single scroll mutation for the held drag at this edge. Restarting
    // a default-priority scroll for each pointer sample/frame can cancel progress.
    LaunchedEffect(activeDragKey, edgeDirection, listState) {
        if (activeDragKey == null || edgeDirection == 0) return@LaunchedEffect
        traceTaskManagementDrag("edge", "direction=$edgeDirection")
        try {
            listState.scroll(MutatePriority.PreventUserInput) {
                var previous = withFrameNanos { it }
                while (true) {
                    val now = withFrameNanos { it }
                    val elapsedSeconds = (now - previous)
                        .coerceIn(0L, 100_000_000L) / 1_000_000_000f
                    previous = now
                    scrollBy(currentVelocity * elapsedSeconds)
                }
            }
        } finally {
            traceTaskManagementDrag("edge", "direction=0")
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(color(palette.background).copy(alpha = .96f))
            .testTag("all-tasks:compose").semantics { testTagsAsResourceId = true },
    ) {
        Column(
            Modifier.fillMaxSize().padding(start = 16.dp, top = 14.dp, end = 16.dp),
        ) {
            TaskManagementSearch(
                query = state.query,
                palette = palette,
                onQuery = callbacks.onQuery,
                modifier = Modifier.fillMaxWidth().testTag("all-tasks:search"),
            )
            if (state.mode == TaskManagementUiState.Mode.LIST) {
                TaskManagementRunningFlows(flowRuns, palette, nowEpochMillis, onOpenFlowRuns)
            }
            TaskManagementComposeControls(
                state = state,
                palette = palette,
                callbacks = callbacks,
                onOpenFilters = {
                    filterSheetOpen = true
                    openTaskMenu = null
                },
            )
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("all-tasks:list")
                    .onGloballyPositioned { listBounds = it.boundsInRoot() }
                    .taskManagementDragContainer(
                        enabledKeys = draggableRowKeys,
                        visibleBounds = rowBounds,
                        onStart = { key, pointerY ->
                            activeDragKey = key
                            dragPointerY = pointerY
                            traceTaskManagementDrag("start", "source=$key")
                            filterSheetOpen = false
                            openTaskMenu = null
                        },
                        onMove = { dragPointerY = it },
                        onDrop = {
                            val source = activeDragKey
                            if (source != null) {
                                val target = nearestDropTarget(dragPointerY, source, rowBounds)
                                val handled = target?.let { dispatcher.drop(source, it) } ?: false
                                traceTaskManagementDrag(
                                    "drop",
                                    "source=$source target=$target handled=$handled",
                                )
                            }
                            clearDrag()
                        },
                        onCancel = {
                            traceTaskManagementDrag("cancel", "source=$activeDragKey")
                            clearDrag()
                        },
                    ),
                contentPadding = PaddingValues(top = 4.dp, bottom = 26.dp),
            ) {
                items(
                    items = rows,
                    key = { row -> row.key },
                    contentType = { row -> row.kind },
                ) { row ->
                    DisposableEffect(row.key) {
                        onDispose { rowBounds.remove(row.key) }
                    }
                    TaskManagementComposeRow(
                        row = row,
                        state = state,
                        palette = palette,
                        dispatcher = dispatcher,
                        callbacks = callbacks,
                        dropIndicator = activeDropKey == row.key,
                        selectedSwapStep = selectedSwapStep,
                        onSelectSwap = { selectedSwapStep = it },
                        onOpenTaskMenu = { openTaskMenu = it },
                        rowModifier = Modifier.onGloballyPositioned {
                            rowBounds[row.key] = it.boundsInRoot()
                        },
                    )
                }
            }
        }

        if (filterSheetOpen || forcedFilterSheet || openTaskMenu != null) {
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag("all-tasks:overlay")
                    .background(color(palette.ink).copy(alpha = .18f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        filterSheetOpen = false
                        openTaskMenu = null
                    },
            )
        }
        if (filterSheetOpen || forcedFilterSheet) {
            TaskManagementComposeFilterSheet(
                state = state,
                palette = palette,
                callbacks = callbacks,
                onClose = { filterSheetOpen = false },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        openTaskMenu?.let { taskId ->
            val task = state.tasks.firstOrNull { it.task.id.value == taskId }
            if (task != null) {
                TaskManagementComposeTaskMenu(
                    item = task,
                    palette = palette,
                    callbacks = callbacks,
                    onClose = { openTaskMenu = null },
                    modifier = Modifier.align(Alignment.TopEnd)
                        .padding(top = 168.dp, end = 16.dp),
                )
            }
        }
    }
}
