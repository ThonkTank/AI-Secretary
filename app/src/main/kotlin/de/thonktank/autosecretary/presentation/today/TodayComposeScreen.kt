package de.thonktank.autosecretary.presentation.today

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalGraphicsContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import de.thonktank.autosecretary.PresentationTrace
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
import de.thonktank.autosecretary.presentation.tasklist.TaskListDrop
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection
import de.thonktank.autosecretary.presentation.tasklist.TaskListStateOwner
import de.thonktank.autosecretary.ui.today.CalendarLeafView
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import de.thonktank.autosecretary.ui.today.FocusCardUiModel
import de.thonktank.autosecretary.ui.today.TaskListControls
import de.thonktank.autosecretary.ui.today.compose.TaskCardPrototype
import de.thonktank.autosecretary.ui.today.compose.PrototypeListPlacement
import de.thonktank.autosecretary.ui.today.compose.rememberPrototypeRemovalAnimations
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
private fun historyKey(row: CompletedTaskUiModel) = "history:${row.occurrenceId}"

/** Match the shared projection's identity contract rather than List.equals. */
private class TimelineIdentity(private val rows: List<TimelineItemUiModel>) {
    override fun equals(other: Any?) = other is TimelineIdentity && rows === other.rows
    override fun hashCode() = System.identityHashCode(rows)
}

/** One scroll container for the controls, open rows and history; only visible rows compose. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun TodayComposeScreen(
    state: TodayScreenState,
    palette: DayPalette,
    catalog: TaskListCatalog,
    priorityOrder: Boolean?,
    all: Boolean,
    actions: TodayActionSink,
    catalogActions: TaskManagementActionSink,
    listActions: BiConsumer<TaskListFilter, Boolean?>,
    navigate: Consumer<NavigationDestination>,
    rewardAnchors: RewardAnchorRegistry,
    catalogLoading: Boolean,
    rejectionGeneration: Int = 0,
) {
    val dashboard = state.today()
    val listState = rememberLazyListState()
    val view = LocalView.current
    val density = LocalDensity.current.density
    val graphics = LocalGraphicsContext.current
    val priority = TaskListStateOwner.priorityFor(all, priorityOrder)
    // Selection and timer publications retain the authoritative timeline identity.
    val projection = remember(TimelineIdentity(dashboard.timeline), catalog, all, priority) {
        TaskListProjection(dashboard, catalog, all, priority)
    }
    val order = remember(projection) { TaskListDrop.Order(projection.rows, priority) }
    val drag = remember(view, listState, all, priority, density, graphics) {
        TodayTaskDrag(view, listState, density, graphics)
    }
    SideEffect { drag.bind(order, actions, catalogActions) }
    DisposableEffect(drag) { onDispose { drag.cancel() } }
    LaunchedEffect(drag, rejectionGeneration) { drag.reject() }
    val pending = drag.pending
    // Only the authoritative projection decides whether a swipe has removed
    // its execution, not optimistic drag order or mounted LazyItems.
    val executionKeys = remember(order) {
        order.ordered(null).mapNotNull { it.entry()?.task?.actionTarget?.item?.key() }
    }
    val removals = rememberPrototypeRemovalAnimations(
        listOf(all, priority, catalog.filter, rejectionGeneration, state.loading,
            catalog.filter.active() && catalogLoading,
            state.requests.firstOrNull { it.kind == TodayRequest.Kind.ERROR }?.id),
        executionKeys,
    ) {
        if (listState.isScrollInProgress || drag.hasActivePlacement()) null
        else {
            val visible = listState.layoutInfo.visibleItemsInfo
            val anchor = visible.firstOrNull { it.index == listState.firstVisibleItemIndex }
            val key = anchor?.key as? String
            if (key == null || anchor == null) null
            else PrototypeListPlacement(key to anchor.offset,
                visible.mapNotNull { item -> (item.key as? String)?.let { it to item.offset } }.toMap())
        }
    }
    val rows = remember(order, pending) { TodayListRows.project(order.ordered(pending)) }
    // Only the presentation's disclosure is local; restoration still uses TodayAction.
    var hiddenExpanded by rememberSaveable { mutableStateOf(false) }
    val hidden = if (all) emptyList() else dashboard.hiddenTasks
    val completed = dashboard.completedToday
    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    val standaloneKey = remember(dashboard, rows) { TodayListRows.standaloneFocusKey(dashboard, rows) }
    val keys = remember(rows, hidden, hiddenExpanded, standaloneKey, completed, historyExpanded) {
        buildList {
            add(CONTROLS)
            if (rows.isEmpty()) add(EMPTY) else addAll(rows.map { it.key })
            if (hidden.isNotEmpty()) {
                add(HIDDEN)
                if (hiddenExpanded) addAll(hidden.map(::hiddenKey))
            }
            standaloneKey?.let { add(it) }
            if (completed.isNotEmpty()) {
                add(HISTORY)
                if (historyExpanded) addAll(completed.map(::historyKey))
            }
        }
    }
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
    // Transitional adapter for the existing held-step gesture.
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
        modifier = Modifier.fillMaxSize().drawWithContent {
            drawContent()
            drag.drawLift(this)
        }.taskDragContainer(drag).testTag("today:list")
            .semantics { testTagsAsResourceId = true },
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 14.dp),
    ) {
        item(key = CONTROLS, contentType = "controls") {
            TaskListToolbar(all, catalog, priorityOrder, palette, listActions, navigate)
            Spacer(Modifier.fillMaxWidth().padding(bottom = 8.dp).height(1.dp)
                .background(colorResource(R.color.journal_canopy_edge).copy(alpha = .6f)))
        }
        if (rows.isEmpty()) item(key = EMPTY, contentType = "empty") {
            MobileText(stringResource(R.string.today_no_open_work), Color(palette.hint), 16,
                Modifier.fillMaxWidth().mobileLeaf(palette, level = 1).padding(12.dp))
        }
        itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, row -> row.contentType }) { index, row ->
            // Use the existing opt-in presentation trace for actual composition/draw evidence,
            // not the size of the projected catalog or a second list owner.
            val viewportTrace = if (PresentationTrace.enabled()) {
                DisposableEffect(row.key) {
                    PresentationTrace.emit("compose-list-viewport", "mount", row.key)
                    onDispose { PresentationTrace.emit("compose-list-viewport", "unmount", row.key) }
                }
                val drawn = remember(row.key) { booleanArrayOf(false) }
                Modifier.drawWithContent {
                    drawContent()
                    if (!drawn[0]) {
                        drawn[0] = true
                        PresentationTrace.emit("compose-list-viewport", "draw", row.key)
                    }
                }
            } else Modifier
            Box(Modifier.fillMaxWidth().testTag("today:row:${row.key}").then(viewportTrace)
                .zIndex(if (drag.liveLift(row.key)) 1f else 0f)
                .graphicsLayer {
                    translationY = drag.translation(row.key, index)
                    shadowElevation = if (drag.liveLift(row.key)) 8 * density else 0f
                }.then(if (order.eligible(row.key)) Modifier.taskDragRow(row.key, drag) else Modifier)) {
                when (row) {
                    is TodayListRow.Execution -> {
                        val selected = if (focusedKey == row.key) detail else null
                        val qualifier = executionQualifier(row, all)
                        TaskCardPrototype(row.task, selected, palette, actions, removals,
                            scrollHost = stepScrollHost, rewardAnchors = rewardAnchors,
                            headerDetail = selected?.task ?: row.execution?.detail,
                            headerQualifier = qualifier, rowIndex = index,
                            headerHandle = if (order.eligible(row.key)) Modifier.taskDragHandle(row.key, drag)
                                else Modifier)
                    }
                    is TodayListRow.Template -> TemplateRow(row, palette, catalogActions, drag, order.eligible(row.key))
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
                    TaskCardPrototype(null, detail, palette, actions, removals,
                        scrollHost = stepScrollHost, rewardAnchors = rewardAnchors)
                }
                Spacer(Modifier.height(9.dp))
            }
        }
        if (completed.isNotEmpty()) {
            item(key = HISTORY, contentType = "history-group") {
                val description = stringResource(if (historyExpanded)
                    R.string.completed_today_collapse else R.string.completed_today_expand)
                Row(Modifier.fillMaxWidth().padding(top = 7.dp).height(48.dp)
                    .clickable(role = Role.Button) { historyExpanded = !historyExpanded }
                    .semantics {
                        selected = historyExpanded
                        contentDescription = description
                    }.testTag(HISTORY).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    MobileText(pluralStringResource(R.plurals.completed_today, completed.size, completed.size),
                        Color(palette.muted), 16, Modifier.weight(1f), serif = true, italic = true)
                    Image(painterResource(if (historyExpanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more),
                        contentDescription = null, modifier = Modifier.size(24.dp),
                        colorFilter = ColorFilter.tint(Color(palette.dot)))
                }
            }
            if (historyExpanded) itemsIndexed(completed, key = { _, row -> historyKey(row) },
                contentType = { _, _ -> "history-row" }) { _, row ->
                CompletedRow(row, palette, actions)
            }
        }
    }
}

/** List controls belong to the same lazy list; the filter form and scope rule stay shared. */
@Composable
private fun TaskListToolbar(
    all: Boolean,
    catalog: TaskListCatalog,
    priorityOrder: Boolean?,
    palette: DayPalette,
    actions: BiConsumer<TaskListFilter, Boolean?>,
    navigate: Consumer<NavigationDestination>,
) {
    val context = LocalContext.current
    val foreground = colorResource(R.color.journal_canopy_ink)
    val selectScope = Consumer<Boolean> { target ->
        navigate.accept(if (target) NavigationDestination.ALL_TASKS else NavigationDestination.TODAY)
    }
    val priority = TaskListStateOwner.priorityFor(all, priorityOrder)
    val filtered = catalog.filter.active() || priority != all
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        for (targetAll in listOf(false, true)) {
            val active = targetAll == all
            val shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)
            val tag = if (targetAll) "${context.packageName}:id/navigation_all_tasks" else "today:scope:today"
            // Expose the native checked-button contract, not Tab's selected-only action.
            // A tap selects the scope; the authoritative snapshot still owns the checked value.
            BasicText(
                text = stringResource(if (targetAll) R.string.task_list_all else R.string.task_list_today),
                modifier = Modifier.height(48.dp).widthIn(min = 58.dp)
                    .toggleable(value = active, role = Role.Button, onValueChange = {
                        TaskListControls.selectTab(all, targetAll, priorityOrder, catalog.filter, actions, selectScope)
                    }).testTag(tag)
                    .padding(top = 9.dp)
                    .then(if (active) Modifier.background(Color(palette.leaf1), shape)
                        .border(1.dp, Color(palette.leaf1Edge), shape) else Modifier)
                    .padding(horizontal = 12.dp).wrapContentSize(Alignment.Center),
                style = TextStyle(color = if (active) Color(palette.ink) else foreground,
                    fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal),
            )
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.height(48.dp).widthIn(min = 58.dp)
            .clickable(role = Role.Button) {
                TaskListControls.showFilter(context, all, priorityOrder, catalog.filter,
                    palette, actions, selectScope) { navigate.accept(NavigationDestination.MANAGEMENT) }
            }
            .testTag("${context.packageName}:id/task_list_filter").padding(vertical = 5.dp)
            .background(colorResource(R.color.journal_canopy_surface), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Image(painterResource(R.drawable.nav_options), contentDescription = null,
                    modifier = Modifier.size(18.dp), colorFilter = ColorFilter.tint(foreground))
                BasicText(stringResource(if (filtered) R.string.journal_filter_active else R.string.task_list_filter),
                    style = TextStyle(color = foreground, fontSize = 13.sp))
            }
        }
    }
}

/** Render only the projected historical occurrence; never derive Undo from a title or a balance. */
@Composable
private fun CompletedRow(row: CompletedTaskUiModel, palette: DayPalette, actions: TodayActionSink) {
    Row(Modifier.fillMaxWidth().testTag("today:row:${historyKey(row)}")
        .heightIn(min = 48.dp).padding(start = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        MobileText(if (row.endedForToday) stringResource(R.string.today_ended_row, row.title) else row.title,
            Color(palette.done), 16, Modifier.weight(1f), maxLines = if (row.endedForToday) 2 else 1)
        MobileText("${row.awardedXp} XP", Color(palette.muted), 14)
        if (row.undoAvailable) {
            val description = stringResource(R.string.content_undo_task, row.title, row.awardedXp)
            Box(Modifier.padding(start = 14.dp).height(48.dp).widthIn(min = 48.dp)
                .clickable(role = Role.Button) { actions.emit(TodayAction.undoOccurrence(row.occurrenceId)) }
                .semantics { contentDescription = description }
                .testTag("today:history:undo:${row.occurrenceId}"),
                contentAlignment = Alignment.Center) {
                MobileText(stringResource(R.string.action_undo), Color(palette.hint), 17,
                    Modifier.drawBehind {
                        val y = size.height - 1.dp.toPx()
                        drawLine(Color(palette.dot), Offset(0f, y), Offset(size.width, y),
                            strokeWidth = 1.dp.toPx())
                    })
            }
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
        if (row.multiple) dateAndSlot(if (all) execution.scheduledOn else null, row.task.slot) else null,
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
private fun TemplateRow(row: TodayListRow.Template, palette: DayPalette, actions: TaskManagementActionSink,
                        drag: TodayTaskDrag, draggable: Boolean) {
    val context = LocalContext.current
    val placement = row.placement
    val task = placement.task
    val status = if (placement.archived) stringResource(R.string.all_archived)
        else stringResource(R.string.task_next_due, dateAndSlot(task.nextDueOn, placement.slot))
    val hold = { TaskListControls.choosePriority(context, task.id, actions) }
    val edit = { actions.emit(TaskManagementAction.editTask(task.id)) }
    val interaction = if (draggable) Modifier.taskDragHandle(row.key, drag, hold)
        .clickable(role = Role.Button, onClick = edit)
        .semantics { onLongClick { hold(); true } }
    else Modifier.combinedClickable(role = Role.Button, onLongClick = hold, onClick = edit)
    Column(Modifier.fillMaxWidth().mobileLeaf(palette, level = 1)
        .then(interaction)
        // Title and status already form the complete label of this single action surface.
        .clearAndSetSemantics { contentDescription = task.title + ", " + status }
        .heightIn(min = 48.dp).padding(horizontal = 15.dp, vertical = 7.dp)) {
        MobileText(task.title, Color(palette.ink), 18, serif = true)
        MobileText(status, Color(palette.hint), 12)
    }
}
