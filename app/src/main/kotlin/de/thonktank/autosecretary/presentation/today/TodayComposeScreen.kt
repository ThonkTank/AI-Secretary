package de.thonktank.autosecretary.presentation.today

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.NavigationDestination
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.RewardAnchorRegistry
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.presentation.management.TaskManagementAction
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.mobile.MobileText
import de.thonktank.autosecretary.presentation.mobile.mobileLeaf
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import de.thonktank.autosecretary.ui.today.CalendarLeafView
import de.thonktank.autosecretary.ui.today.CompletedTodayView
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import de.thonktank.autosecretary.ui.today.FocusCardUiModel
import de.thonktank.autosecretary.ui.today.TaskListControls
import de.thonktank.autosecretary.ui.today.compose.TaskCardPrototype
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.function.BiConsumer
import java.util.function.Consumer
import kotlinx.coroutines.flow.collect

private const val CONTROLS = "today:controls"
private const val EMPTY = "today:empty"
private const val HISTORY = "today:history"
private const val HIDDEN = "today:hidden"
private fun hiddenKey(row: TimelineTaskUiModel) = "hidden:${row.actionTarget.item.key()}"

/** One scroll container for the controls, open rows and history; only visible rows compose. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TodayComposeScreen(
    state: TodayScreenState,
    palette: DayPalette,
    catalog: TaskListCatalog,
    all: Boolean,
    actions: TodayActionSink,
    catalogActions: TaskManagementActionSink,
    listActions: BiConsumer<TaskListFilter, Boolean?>,
    navigate: Consumer<NavigationDestination>,
    rewardAnchors: RewardAnchorRegistry,
    catalogLoading: Boolean,
) {
    val dashboard = state.today()
    // Timer/repetition publications must not re-project the entire catalog.
    val rows = remember(dashboard, catalog, all) { TodayListRows.project(dashboard, catalog, all) }
    // Only the presentation's disclosure is local; restoration still uses TodayAction.
    var hiddenExpanded by rememberSaveable { mutableStateOf(false) }
    val hidden = if (all) emptyList() else dashboard.hiddenTasks
    val standaloneKey = remember(dashboard, rows) { TodayListRows.standaloneFocusKey(dashboard, rows) }
    val keys = remember(rows, hidden, hiddenExpanded, standaloneKey, dashboard.completedToday.isNotEmpty()) {
        buildList {
            add(CONTROLS)
            if (rows.isEmpty()) add(EMPTY) else addAll(rows.map { it.key })
            if (hidden.isNotEmpty()) {
                add(HIDDEN)
                if (hiddenExpanded) addAll(hidden.map(::hiddenKey))
            }
            standaloneKey?.let { add(it) }
            if (dashboard.completedToday.isNotEmpty()) add(HISTORY)
        }
    }
    val listState = rememberLazyListState()
    var anchorKey by rememberSaveable { mutableStateOf<String?>(null) }
    var anchorOffset by rememberSaveable { mutableIntStateOf(0) }
    var restored by remember { mutableStateOf(false) }
    // LazyListState keeps live stable keys. Across disposal/recreation, prefer the
    // saved key over its old index, after the authoritative rows are available.
    val waitingForRows = state.loading || (catalog.filter.active() && catalogLoading)
    LaunchedEffect(keys, waitingForRows) {
        if (!restored && !waitingForRows) {
            val index = anchorKey?.let(keys::indexOf) ?: -1
            if (index >= 0) listState.scrollToItem(index, anchorOffset)
            else if (anchorKey != null) listState.scrollToItem(0)
            restored = true
        }
    }
    LaunchedEffect(listState, restored) {
        if (!restored) return@LaunchedEffect
        snapshotFlow {
            val first = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                it.index == listState.firstVisibleItemIndex
            }
            (first?.key as? String) to listState.firstVisibleItemScrollOffset
        }.collect { (key, offset) ->
            if (key != null) { anchorKey = key; anchorOffset = offset }
        }
    }
    val view = LocalView.current
    // Transitional adapter: only the existing held-step gesture calls this.
    // No outer ScrollView or second independently scrolling list is introduced.
    val stepScrollHost = remember(view, listState) {
        object : EdgeAutoScroller.ScrollHost {
            override fun scrollBy(dy: Int) { listState.dispatchRawDelta(dy.toFloat()) }
            override fun postOnAnimation(frame: Runnable) { view.postOnAnimation(frame) }
            override fun removeCallbacks(frame: Runnable) { view.removeCallbacks(frame) }
        }
    }
    val focus = dashboard.focus
    val focusedKey = focus?.actionTarget?.item?.key()
    val detail = remember(focus, state.feature.focus, palette, state.focusStepLimit,
        state.repetitionInput, state.feature.reorder, state.timers) {
        focus?.let { FocusCardUiModel(it, state.feature.focus, palette, state.focusStepLimit,
            state.repetitionInput, state.feature.reorder, state.timers, true) }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("today:list")
            .semantics { testTagsAsResourceId = true },
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 14.dp),
    ) {
        item(key = CONTROLS, contentType = "controls") {
            // Keep the existing filter dialog/action contract until section 2B.
            AndroidView(factory = { TaskListControls(it, listActions) },
                modifier = Modifier.fillMaxWidth(),
                update = { controls ->
                    controls.bind(all, catalog.priorityOrder, catalog.filter, palette,
                        { target -> navigate.accept(if (target) NavigationDestination.ALL_TASKS
                            else NavigationDestination.TODAY) },
                        { navigate.accept(NavigationDestination.MANAGEMENT) })
                })
            Spacer(Modifier.fillMaxWidth().padding(bottom = 8.dp).height(1.dp)
                .background(colorResource(R.color.journal_canopy_edge).copy(alpha = .6f)))
        }
        if (rows.isEmpty()) item(key = EMPTY, contentType = "empty") {
            MobileText(stringResource(R.string.today_no_open_work), Color(palette.hint), 16,
                Modifier.fillMaxWidth().mobileLeaf(palette, level = 1).padding(12.dp))
        }
        itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, row -> row.contentType }) { index, row ->
            Box(Modifier.fillMaxWidth().testTag("today:row:${row.key}")) {
                when (row) {
                    is TodayListRow.Execution -> {
                        val selected = if (focusedKey == row.key) detail else null
                        val qualifier = executionQualifier(row, all)
                        TaskCardPrototype(row.task, selected, palette, actions,
                            scrollHost = stepScrollHost, rewardAnchors = rewardAnchors,
                            headerDetail = selected?.task ?: row.execution?.detail,
                            headerQualifier = qualifier, rowIndex = index)
                    }
                    is TodayListRow.Template -> TemplateRow(row, palette, catalogActions)
                    is TodayListRow.Calendar -> AndroidView(factory = { CalendarLeafView(it) },
                        modifier = Modifier.fillMaxWidth(), update = { it.bind(row.event, palette) })
                }
            }
            Spacer(Modifier.height(if (row is TodayListRow.Calendar) 6.dp else 9.dp))
        }
        if (hidden.isNotEmpty()) {
            item(key = HIDDEN, contentType = "hidden-group") {
                Row(Modifier.fillMaxWidth().padding(top = 7.dp).mobileLeaf(palette, level = 2)
                    .clickable(role = Role.Button) { hiddenExpanded = !hiddenExpanded }
                    .semantics { selected = hiddenExpanded }.testTag(HIDDEN)
                    .heightIn(min = 48.dp).padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    MobileText(stringResource(R.string.today_hidden_group, hidden.size),
                        Color(palette.ink2), 16, Modifier.weight(1f))
                    Image(painterResource(if (hiddenExpanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                        contentDescription = null, modifier = Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(Color(palette.hint)))
                }
            }
            if (hiddenExpanded) itemsIndexed(hidden, key = { _, row -> hiddenKey(row) },
                contentType = { _, _ -> "hidden-row" }) { _, row ->
                HiddenRow(row, palette, actions)
                Spacer(Modifier.height(9.dp))
            }
        }
        if (standaloneKey != null && detail != null) {
            item(key = standaloneKey, contentType = "focus") {
                Box(Modifier.fillMaxWidth().testTag("today:row:$standaloneKey")) {
                    TaskCardPrototype(null, detail, palette, actions,
                        scrollHost = stepScrollHost, rewardAnchors = rewardAnchors)
                }
                Spacer(Modifier.height(9.dp))
            }
        }
        if (dashboard.completedToday.isNotEmpty()) item(key = HISTORY, contentType = "history") {
            // History and Undo still use their original, tested view in this slice.
            AndroidView(factory = { CompletedTodayView(it, actions) },
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                update = { it.bind(dashboard.completedToday, palette) })
        }
    }
}

/** Hidden rows are restore-only, never selectable or eligible for a reward action. */
@Composable
private fun HiddenRow(row: TimelineTaskUiModel, palette: DayPalette, actions: TodayActionSink) {
    val description = stringResource(R.string.today_restore_task, row.title)
    Row(Modifier.fillMaxWidth().testTag("today:row:${hiddenKey(row)}")
        .mobileLeaf(palette, level = 1).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MobileText(row.title, Color(palette.ink), 18,
            Modifier.weight(1f).padding(vertical = 7.dp), serif = true)
        Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
            .clickable(role = Role.Button) { actions.emit(TodayAction.restoreTask(row.actionTarget)) }
            .semantics { contentDescription = description }.padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center) {
            MobileText(stringResource(R.string.today_restore), Color(palette.hint), 15)
        }
    }
}

@Composable
private fun executionQualifier(row: TodayListRow.Execution, all: Boolean): String {
    val execution = row.execution ?: return ""
    return listOfNotNull(
        if (execution.tomorrow) stringResource(R.string.task_tomorrow) else null,
        if (row.occurrences > 1) dateAndSlot(if (all) execution.scheduledOn else null, row.task.slot) else null,
    ).joinToString(" · ")
}

@Composable
private fun dateAndSlot(date: LocalDate?, slot: TaskSlot): String {
    val label = stringResource(when (slot) {
        TaskSlot.MORNING -> R.string.slot_morning
        TaskSlot.MIDDAY -> R.string.slot_midday
        TaskSlot.EVENING -> R.string.slot_evening
        TaskSlot.LATER -> R.string.slot_later
    })
    return if (date == null) label else date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT)) + " · " + label
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TemplateRow(row: TodayListRow.Template, palette: DayPalette, actions: TaskManagementActionSink) {
    val context = LocalContext.current
    val placement = row.placement
    val task = placement.task
    val status = if (placement.archived) stringResource(R.string.all_archived)
        else stringResource(R.string.task_next_due, dateAndSlot(task.nextDueOn, placement.slot))
    Column(Modifier.fillMaxWidth().mobileLeaf(palette, level = 1)
        .combinedClickable(role = Role.Button,
            onLongClick = { TaskListControls.choosePriority(context, task.id, actions) },
            onClick = { actions.emit(TaskManagementAction.editTask(task.id)) })
        .semantics { contentDescription = task.title + ", " + status }
        .heightIn(min = 48.dp).padding(horizontal = 15.dp, vertical = 7.dp)) {
        MobileText(task.title, Color(palette.ink), 18, serif = true)
        MobileText(status, Color(palette.hint), 12)
    }
}
