package de.thonktank.autosecretary.presentation.today

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.presentation.management.TaskManagementAction
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection
import de.thonktank.autosecretary.ui.leaf.ComposeGrainSurface
import de.thonktank.autosecretary.ui.today.CalendarLeafView
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import de.thonktank.autosecretary.ui.today.FocusCardUiModel
import de.thonktank.autosecretary.ui.today.TaskListControls
import de.thonktank.autosecretary.ui.today.compose.CardText
import de.thonktank.autosecretary.ui.today.compose.Newsreader
import de.thonktank.autosecretary.ui.today.compose.TaskCardPrototype
import java.util.Locale

private const val HEADER = "list:calendar-sheet"

/** Only appointments lack a stable projection key. Preserve duplicate appointments too. */
internal fun rowKeys(rows: List<TaskListProjection.Row>): List<String> {
    val occurrences = mutableMapOf<String, Int>()
    return rows.map { row ->
        row.key ?: run {
            val event = (row as TaskListProjection.Calendar).event
            val base = "event:" + (event.start ?: event.time) + ":" + event.title
            val index = occurrences.getOrDefault(base, 0)
            occurrences[base] = index + 1
            base + ":" + index
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun TodayComposeScreen(input: ListInput, actions: ListActions, rejectionGeneration: Int) {
    val state = input.state
    val day = state.today()
    val list = rememberLazyListState()
    val view = LocalView.current
    val density = LocalDensity.current.density
    val graphics = LocalGraphicsContext.current
    val priority = day.scope.priorityFor(input.order)
    val order = remember(input.projection) { TaskListDrop.Order(input.projection.rows, priority) }
    val drag = remember(view, list, day.scope, priority, density, graphics) {
        TodayTaskDrag(view, list, density, graphics)
    }
    SideEffect { drag.bind(order, actions.today, actions.catalog) }
    DisposableEffect(drag) { onDispose { drag.cancel() } }
    LaunchedEffect(drag, rejectionGeneration) { drag.reject() }
    val pending = drag.pending
    val rows = remember(order, pending) { order.ordered(pending) }
    val keys = remember(rows) { rowKeys(rows) }
    val hidden = if (day.scope == TaskListScope.TODAY) day.hiddenTasks else emptyList()
    val history = day.completedToday
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val loading = state.loading || input.catalogLoading
    val positions = remember(keys, hidden, history, showHidden, showHistory, loading) {
        buildList {
            addAll(keys)
            if (rows.isEmpty()) add("list:empty")
            if (hidden.isNotEmpty()) {
                add("list:hidden")
                if (showHidden) hidden.forEach { add("hidden:" + it.item.key()) }
            }
            if (history.isNotEmpty()) {
                add("list:history")
                if (showHistory) history.forEach { add("history:" + it.occurrenceId) }
            }
        }
    }
    RestorePosition(list, positions, loading)
    val scroll = remember(view, list) {
        object : EdgeAutoScroller.ScrollHost {
            override fun scrollBy(dy: Int) { list.dispatchRawDelta(dy.toFloat()) }
            override fun postOnAnimation(frame: Runnable) { view.postOnAnimation(frame) }
            override fun removeCallbacks(frame: Runnable) { view.removeCallbacks(frame) }
        }
    }
    val focus = day.focus
    val selected = focus?.actionTarget?.item?.key()
    val detail = remember(focus, state.feature.focus, input.palette, state.focusStepLimit,
        state.repetitionInput, state.feature.reorder, state.timers) {
        focus?.let { FocusCardUiModel(it, state.feature.focus, input.palette,
            state.focusStepLimit, state.repetitionInput, state.feature.reorder, state.timers, true) }
    }
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize().drawWithContent {
            drawContent()
            drag.drawLift(this)
        }.taskDragContainer(drag).testTag("today:list")
            .semantics { testTagsAsResourceId = true },
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 10.dp),
    ) {
        item(key = HEADER, contentType = HEADER) {
            Spacer(Modifier.height(10.dp))
            CalendarSheet(input, actions)
            Spacer(Modifier.height(5.dp))
        }
        if (rows.isEmpty()) {
            item(key = "list:empty") {
                ComposeGrainSurface(input.palette, false, Modifier.fillMaxWidth()) {
                    CardText("empty", stringResource(if (loading) R.string.task_list_loading else R.string.today_no_open_work), input.palette.hint,
                        16, input.palette, Modifier.padding(12.dp))
                }
            }
        }
        itemsIndexed(rows, key = { index, _ -> keys[index] }, contentType = { _, row -> row.javaClass }) { index, row ->
            val key = keys[index]
            val movable = order.eligible(key)
            Box(Modifier.fillMaxWidth().testTag("today:row:" + key)
                .zIndex(if (drag.liveLift(key)) 1f else 0f)
                .graphicsLayer {
                    translationY = drag.translation(key, index)
                    shadowElevation = if (drag.liveLift(key)) 8 * density else 0f
                }.then(if (movable) Modifier.taskDragRow(key, drag) else Modifier)) {
                when (row) {
                    is TaskListProjection.Execution -> {
                        val item = row.task
                        val context = LocalContext.current
                        val qualifier = listOfNotNull(
                            if (item.tomorrow) stringResource(R.string.task_tomorrow) else null,
                            if (row.multiple) TaskListControls.dateAndSlot(context,
                                item.scheduledOn.takeIf { day.scope == TaskListScope.ALL }, item.row.actionTarget.slot)
                            else null,
                        ).joinToString(" · ")
                        TaskCardPrototype(item.row, detail.takeIf { selected == row.key }, input.palette,
                            actions.today, scrollHost = scroll, rewardAnchors = actions.rewards,
                            qualifier = qualifier, alternate = index % 2 != 0,
                            headerHandle = if (movable) Modifier.taskDragHandle(key, drag) else Modifier)
                    }
                    is TaskListProjection.Template -> TemplateRow(row, input.palette, actions, drag, movable)
                    is TaskListProjection.Calendar -> AndroidView(factory = { CalendarLeafView(it) },
                        modifier = Modifier.fillMaxWidth(), update = { it.bind(row.event, input.palette) })
                }
            }
            Spacer(Modifier.height(3.dp))
        }
        if (hidden.isNotEmpty()) {
            item("list:hidden") {
                SectionHeader("list:hidden", stringResource(R.string.today_hidden_group, hidden.size),
                    showHidden, input.palette) { showHidden = !showHidden }
            }
            if (showHidden) itemsIndexed(hidden, key = { _, value -> "hidden:" + value.item.key() }) { _, value ->
                ArchiveRow(value.title, stringResource(R.string.today_restore),
                    stringResource(R.string.today_restore_task, value.title), input.palette) {
                    actions.today.emit(TodayAction.RestoreTask(value.item))
                }
            }
        }
        if (history.isNotEmpty()) {
            item("list:history") {
                SectionHeader("list:history", pluralStringResource(R.plurals.completed_today, history.size, history.size),
                    showHistory, input.palette) { showHistory = !showHistory }
            }
            if (showHistory) itemsIndexed(history, key = { _, value -> "history:" + value.occurrenceId }) { _, value ->
                val title = if (value.endedForToday) stringResource(R.string.today_ended_row, value.title) else value.title
                ArchiveRow(title + " · " + value.awardedXp + " XP",
                    if (value.undoAvailable) stringResource(R.string.action_undo) else null,
                    stringResource(R.string.content_undo_task, value.title, value.awardedXp), input.palette) {
                    actions.today.emit(TodayAction.UndoOccurrence(value.occurrenceId))
                }
            }
        }
    }
}

/** Save a content anchor as well as LazyListState's index, independently for each scope. */
@Composable
private fun RestorePosition(list: LazyListState, keys: List<String>, loading: Boolean) {
    var anchor by rememberSaveable { mutableStateOf<String?>(null) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var restored by remember { mutableStateOf(false) }
    LaunchedEffect(loading, keys) {
        if (!loading && !restored) {
            val saved = anchor
            if (saved != null) {
                val match = if (saved == HEADER) 0 else keys.indexOf(saved).let { if (it < 0) -1 else it + 1 }
                list.scrollToItem(if (match >= 0) match else index.coerceAtMost(keys.size), offset)
            }
            restored = true
        }
    }
    LaunchedEffect(list, restored) {
        if (!restored) return@LaunchedEffect
        snapshotFlow {
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == list.firstVisibleItemIndex }
            Triple(first?.key as? String, list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
        }.collect { (key, position, pixels) ->
            if (key != null) {
                anchor = key
                index = position
                offset = pixels
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun TemplateRow(row: TaskListProjection.Template, p: DayPalette, actions: ListActions,
                        drag: TodayTaskDrag, movable: Boolean) {
    val placement = row.definition
    val context = LocalContext.current
    val task = placement.task
    val status = if (placement.archived) stringResource(R.string.all_archived)
        .replaceFirstChar { it.titlecase(Locale.GERMANY) }
    else stringResource(R.string.task_next_due,
        TaskListControls.dateAndSlot(context, task.calendar.nextDueOn, placement.slot))
    val hold = { TaskListControls.choosePriority(context, task.id, actions.catalog) }
    val edit = { actions.catalog.emit(TaskManagementAction.editTask(task.id)) }
    val label = stringResource(R.string.task_edit)
    val interaction = if (movable) Modifier.taskDragHandle(row.key, drag, hold)
        .clickable(role = Role.Button, onClickLabel = label, onClick = edit)
        .semantics { onLongClick { hold(); true } }
    else Modifier.combinedClickable(role = Role.Button, onClickLabel = label, onLongClick = hold, onClick = edit)
    ComposeGrainSurface(p, false, Modifier.fillMaxWidth().then(interaction), insetPaper = true) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                CardText("title", task.title, p.ink, 19, p, font = Newsreader)
                CardText("status", status, p.hint, 13, p)
            }
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.template_edit),
                null, Modifier.size(20.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color(p.hint)))
        }
    }
}


@Composable
private fun SectionHeader(key: String, title: String, expanded: Boolean, p: DayPalette, toggle: () -> Unit) {
    ComposeGrainSurface(p, false, Modifier.fillMaxWidth().testTag(key)
        .clickable(role = Role.Button, onClick = toggle).semantics { selected = expanded }, insetPaper = true) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            CardText("section", title, p.ink2, 16, p, Modifier.weight(1f))
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(
                if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more), null,
                Modifier.size(24.dp), colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color(p.hint)))
        }
    }
}

@Composable
private fun ArchiveRow(title: String, label: String?, description: String, p: DayPalette, action: () -> Unit) {
    ComposeGrainSurface(p, false, Modifier.fillMaxWidth(), insetPaper = true) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            CardText("archive", title, p.done, 16, p, Modifier.weight(1f).padding(end = 6.dp))
            if (label != null) CardText("action", label, p.ink2, 15, p,
                Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = description,
                    onClick = action).padding(vertical = 14.dp))
        }
    }
}
