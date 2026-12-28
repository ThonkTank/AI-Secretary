package de.thonktank.autosecretary.presentation.today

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
import androidx.compose.ui.graphics.Color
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
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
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
internal fun TodayComposeScreen(input: ListInput, actions: ListActions) {
    val state = input.state
    val day = state.today()
    val rows = input.projection.rows
    val keys = remember(input.projection) { rowKeys(rows) }
    val list = rememberLazyListState()
    RestorePosition(list, keys, state.loading || input.catalogLoading)
    val view = LocalView.current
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
        modifier = Modifier.fillMaxSize().testTag("today:list")
            .semantics { testTagsAsResourceId = true },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        item(key = HEADER, contentType = HEADER) {
            CalendarSheet(input, actions)
            Spacer(Modifier.height(5.dp))
        }
        if (rows.isEmpty() && !state.loading && !input.catalogLoading) {
            item(key = "list:empty") {
                ComposeGrainSurface(input.palette, false, Modifier.fillMaxWidth()) {
                    CardText("empty", stringResource(R.string.today_no_open_work), input.palette.hint,
                        16, input.palette, Modifier.padding(12.dp))
                }
            }
        }
        itemsIndexed(rows, key = { index, _ -> keys[index] }, contentType = { _, row -> row.javaClass }) { index, row ->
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
                        actions.today, Modifier.testTag("today:row:" + row.key), scroll, actions.rewards,
                        qualifier = qualifier, alternate = index % 2 != 0)
                }
                is TaskListProjection.Template -> TemplateRow(row.definition, input.palette, actions)
                is TaskListProjection.Calendar -> AndroidView(factory = { CalendarLeafView(it) },
                    modifier = Modifier.fillMaxWidth(), update = { it.bind(row.event, input.palette) })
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
private fun TemplateRow(placement: TaskListCatalog.Placement, p: DayPalette, actions: ListActions) {
    val context = LocalContext.current
    val task = placement.task
    val status = if (placement.archived) stringResource(R.string.all_archived)
        .replaceFirstChar { it.titlecase(Locale.GERMANY) }
    else stringResource(R.string.task_next_due,
        TaskListControls.dateAndSlot(context, task.calendar.nextDueOn, placement.slot))
    ComposeGrainSurface(p, false, Modifier.fillMaxWidth().combinedClickable(
        role = Role.Button, onClickLabel = stringResource(R.string.task_edit),
        onLongClick = { TaskListControls.choosePriority(context, task.id, actions.catalog) },
        onClick = { actions.catalog.emit(TaskManagementAction.editTask(task.id)) })) {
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
