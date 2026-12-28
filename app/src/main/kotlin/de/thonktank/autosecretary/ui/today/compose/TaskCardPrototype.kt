package de.thonktank.autosecretary.ui.today.compose

import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.RewardAnchorKey
import de.thonktank.autosecretary.RewardAnchorRegistry
import de.thonktank.autosecretary.presentation.today.FlowChainUiModel
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayActionSink
import de.thonktank.autosecretary.presentation.today.TodayFeatureState
import de.thonktank.autosecretary.ui.leaf.ComposeGrainScope
import de.thonktank.autosecretary.ui.leaf.ComposeGrainSurface
import de.thonktank.autosecretary.ui.leaf.LeafShape
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import de.thonktank.autosecretary.ui.today.FlowChains
import de.thonktank.autosecretary.ui.today.FocusCardUiModel
import de.thonktank.autosecretary.ui.today.PrototypeGraphicViews
import de.thonktank.autosecretary.ui.today.XpVesselView
import de.thonktank.autosecretary.ui.today.TaskHeaderActions
import kotlin.math.min

/** The list and the comparison harness use the same presentation and action targets. */
@Composable
fun TaskCardPrototype(
    row: TimelineTaskUiModel?,
    detail: FocusCardUiModel?,
    palette: DayPalette,
    actions: TodayActionSink,
    modifier: Modifier = Modifier,
    scrollHost: EdgeAutoScroller.ScrollHost? = null,
    rewardAnchors: RewardAnchorRegistry? = null,
    qualifier: String = "",
    alternate: Boolean = false,
    headerHandle: Modifier = Modifier,
) {
    val removals = rememberPrototypeRemovalAnimations("prototype:task",
        listOfNotNull(row?.actionTarget?.item?.key()))
    if (row == null) return
    require(detail == null || detail.task.actionTarget.item.key() == row.actionTarget.item.key())
    val gestures = TaskHeaderActions(LocalContext.current, row, detail != null, actions)
    val right = gestures.right?.let { PrototypeSwipeAction(stringResource(it.label())) { it.perform().run() } }
    val left = gestures.left?.let { PrototypeSwipeAction(stringResource(it.label())) { it.perform().run() } }
    key(row.actionTarget.item.key()) {
        PrototypeSwipeSurface(row.actionTarget.item.key(), palette, right, left,
            modifier.fillMaxWidth().testTag("prototype:task:${row.itemId}")
                .semantics { testTagsAsResourceId = true }, removalAnimations = removals) { swipeHeader ->
            ComposeGrainSurface(palette, false, Modifier.fillMaxWidth(), insetPaper = true,
                shape = if (alternate) LeafShape(6f, 22f, 6f, 19f) else LeafShape(20f, 6f, 22f, 5f)) {
                Column(Modifier.fillMaxWidth()) {
                    TaskHeader(row, detail != null, palette, actions, right, left, swipeHeader, rewardAnchors, qualifier, headerHandle)
                    if (detail != null) {
                        Spacer(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp)
                            .background(Color(palette.leaf1Edge)))
                        if (row.chains.isNotEmpty())
                            FlowChains(row.chains, palette, actions, rewardAnchors, nativeStrip())
                        TaskSteps(detail, palette, actions, scrollHost, rewardAnchors)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComposeGrainScope.TaskHeader(
    row: TimelineTaskUiModel,
    expanded: Boolean,
    palette: DayPalette,
    actions: TodayActionSink,
    right: PrototypeSwipeAction?,
    left: PrototypeSwipeAction?,
    swipe: Modifier,
    registry: RewardAnchorRegistry?,
    qualifier: String,
    headerHandle: Modifier,
) {
    val flow = row.actionTarget.item.isFlowTaskSheet
    val summary = when {
        !flow -> null
        row.chains.isNotEmpty() -> pluralStringResource(R.plurals.flow_run_summary,
            row.chains.size, row.chains.size, row.chains.count { it.mode == FlowChainUiModel.Mode.READY })
        row.canStartFlow -> stringResource(R.string.flow_can_start)
        else -> null
    }
    val status = listOfNotNull(
        qualifier.takeIf { it.isNotBlank() },
        if (row.overdue) stringResource(R.string.marker_overdue) else null,
        if (row.backlogCount > 0) stringResource(R.string.today_backlog_count, row.backlogCount) else null,
    ).joinToString(" · ")
    val progress = !flow && row.total > 0
    val description = listOfNotNull(
        stringResource(if (expanded) R.string.today_collapse_task else R.string.today_open_task, row.title),
        status.takeIf { it.isNotEmpty() }, summary,
        if (progress) stringResource(R.string.today_progress, row.done, row.total) else null,
    ).joinToString(", ")
    Row(swipe.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(headerHandle.weight(1f).heightIn(min = 48.dp)
            .clickable(role = Role.Button) { actions.emit(TodayAction.SelectTask(row.actionTarget.item)) }
            .semantics {
                contentDescription = description
                customActions = listOfNotNull(right, left).map { action ->
                    CustomAccessibilityAction(action.label) { action.perform(); true }
                }
            }.testTag("prototype:task-header").padding(start = 15.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val stacked = LocalDensity.current.fontScale > 1.3f
            Column(Modifier.weight(1f).padding(end = 4.dp)) {
                CardText("task:title", row.title, palette.ink, 19, palette, font = Newsreader)
                if (status.isNotEmpty())
                    CardText("task:status", status, if (row.overdue) palette.bad else palette.hint, 13, palette)
                if (stacked) Summary(row, summary, progress, palette)
            }
            if (!stacked) Summary(row, summary, progress, palette)
        }
        if (!flow) TaskVessel(row, palette, actions, registry)
        val label = stringResource(R.string.a11y_task_menu, row.title) +
            if (qualifier.isBlank()) "" else ", $qualifier"
        Box(Modifier.size(48.dp).clickable(role = Role.Button) {
            actions.emit(TodayAction.OpenTaskMenu(row.actionTarget))
        }.semantics { contentDescription = label }.testTag("prototype:task-menu"),
            contentAlignment = Alignment.Center) {
            CardText("task:menu", "⋮", palette.ink2, 21, palette, font = AlegreyaBold)
        }
    }
}

@Composable
private fun ComposeGrainScope.Summary(row: TimelineTaskUiModel, summary: String?,
                                      progress: Boolean, palette: DayPalette) {
    val label = summary ?: if (progress) stringResource(R.string.journal_fraction, row.done, row.total) else return
    CardText("task:summary", label, palette.ink2, 13, palette, Modifier.padding(horizontal = 4.dp),
        font = AlegreyaBold)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ComposeGrainScope.TaskVessel(row: TimelineTaskUiModel, palette: DayPalette,
                                         actions: TodayActionSink, registry: RewardAnchorRegistry?) {
    val vessel = row.vessel
    val description = if (row.total == 0) stringResource(R.string.content_complete_task, row.title, row.reward.resultXp)
        else row.title + ", " + if (vessel.ready)
            stringResource(R.string.vessel_ready_breakdown, vessel.reward.resultXp,
                vessel.reward.baseXp, vessel.multiplierLabel)
        else stringResource(R.string.vessel_progress_breakdown, vessel.done, vessel.total,
            vessel.reward.resultXp, vessel.reward.baseXp, vessel.multiplierLabel)
    val canEnd = row.canEndDay()
    val key = TaskHeaderActions.rewardAnchor(row)
    val size = (38f * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
    Box(Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp)
        .combinedClickable(role = Role.Button, onClick = { actions.emit(row.vesselTap()) },
            onLongClickLabel = if (canEnd) stringResource(R.string.today_end_day) else null,
            onLongClick = if (canEnd) ({ actions.emit(TodayAction.RequestEndDay(row.actionTarget)) }) else null)
        .semantics { contentDescription = description }.testTag("prototype:vessel"),
        contentAlignment = Alignment.Center) {
        AndroidView(factory = { XpVesselView(it) },
            modifier = Modifier.size(size).then(anchorModifier("task:vessel", row.grainLevel)),
            onRelease = { view ->
                registry?.unregister(key, view)
                PrototypeGraphicViews.releaseVessel(view)
            },
            update = { view ->
                PrototypeGraphicViews.bindVessel(view, vessel, palette)
                view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                registry?.register(key, view)
            })
    }
}

@Composable
private fun ComposeGrainScope.TaskSteps(
    detail: FocusCardUiModel,
    palette: DayPalette,
    actions: TodayActionSink,
    scrollHost: EdgeAutoScroller.ScrollHost?,
    registry: RewardAnchorRegistry?,
) {
    val itemId = detail.task.itemId()
    var expandedDone by rememberSaveable(itemId) { mutableStateOf(false) }
    var expandedAll by rememberSaveable(itemId) { mutableStateOf(false) }
    val rows = detail.steps.rows
    val reorder = rememberStepReorderGesture(itemId, rows.map { it.id() }, detail.reorder, actions, scrollHost)
    val removals = rememberPrototypeRemovalAnimations(itemId,
        rows.map { detail.task.actionTarget.item.key() + ":" + it.id() })
    val dragging = detail.reorder.phase != TodayFeatureState.Reorder.Phase.IDLE
    val shownCount = if (dragging || expandedAll || detail.stepLimit.automatic()) rows.size
        else min(rows.size, detail.stepLimit.maximumFollowingSteps + 1)
    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp).testTag("prototype:steps")) {
        if (detail.task.steps.isEmpty() && detail.task.chains.isEmpty())
            CardText("steps:empty", stringResource(R.string.today_step_empty), palette.hint, 16, palette,
                Modifier.heightIn(min = 48.dp).padding(vertical = 12.dp), font = Alegreya)
        rows.take(shownCount).forEachIndexed { index, row ->
            key(itemId, row.id()) {
                val timer = detail.timers.forStep(row.id())
                StepRowPrototype(row, detail.task.actionTarget, palette, detail.repetitionInput,
                    timer, detail.timers.restBlocks(row.id()), detail.timers.recoveryPending(timer),
                    if (timer == null) 0L else detail.timers.elapsedRealtime,
                    actions, reorder, index, rows.size, registry, removals)
            }
        }
        val hidden = rows.size - shownCount
        if (hidden > 0) {
            val more = pluralStringResource(R.plurals.focus_steps_more, hidden, hidden)
            PrototypeButton("steps:more", more, palette, Modifier.padding(start = 52.dp),
                onClick = { expandedAll = true })
        }
        if (detail.steps.doneCount > 0) {
            val doneLabel = stringResource(R.string.today_step_done_group, detail.steps.doneCount)
            PrototypeButton("steps:done", (if (expandedDone) "⌄  " else "›  ") + doneLabel,
                palette, Modifier.fillMaxWidth().semantics {
                    stateDescription = if (expandedDone) "Aufgeklappt" else "Zugeklappt"
                }, onClick = { expandedDone = !expandedDone })
            if (expandedDone) detail.task.steps.filter { it.isDone }.forEach { step ->
                key(itemId, step.id) {
                    CardText("done:${step.id}", "✓   " + step.title, palette.done, 16, palette,
                        Modifier.heightIn(min = 32.dp).padding(vertical = 6.dp), font = Alegreya)
                }
            }
        }
        if (detail.task.actionTarget.item.isOccurrence || detail.task.allowDefer || detail.task.allowBulkComplete) {
            FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.Center) {
                if (detail.task.steps.isNotEmpty() && detail.task.remainingSteps > 0 && detail.task.allowBulkComplete) {
                    PrototypeButton("task:complete-rest", stringResource(R.string.action_complete_rest), palette,
                        primary = true, rewardKey = RewardAnchorKey(RewardAnchorKey.Kind.REST, itemId),
                        registry = registry, onClick = { actions.emit(TodayAction.CompleteRemaining(itemId)) })
                }
                if (detail.task.allowDefer)
                    PrototypeButton("task:later", stringResource(R.string.journal_later), palette,
                        onClick = { actions.emit(TodayAction.Defer(detail.task.actionTarget.item)) })
                if (detail.task.actionTarget.item.isOccurrence)
                    PrototypeButton("task:add-step", stringResource(R.string.today_add_step), palette,
                        onClick = { actions.emit(TodayAction.CreateStep(itemId)) })
            }
        }
    }
}

internal val Alegreya = FontFamily(Font(R.font.alegreya_sans))
internal val AlegreyaBold = FontFamily(Font(R.font.alegreya_sans_bold, FontWeight.Bold))
internal val Newsreader = FontFamily(Font(R.font.newsreader))

@Composable
internal fun ComposeGrainScope.CardText(
    identity: Any,
    text: String,
    color: Int,
    size: Int,
    palette: DayPalette,
    modifier: Modifier = Modifier,
    font: FontFamily = FontFamily.SansSerif,
    maxLines: Int = Int.MAX_VALUE,
    bold: Boolean = false,
    italic: Boolean = false,
) {
    val mask = textMask(identity)
    val density = LocalDensity.current
    val halo = with(density) { min(size.sp.toPx() / 4f, 3.dp.toPx()) }
    BasicText(text, modifier.then(mask.modifier),
        style = TextStyle(color = Color(color), fontSize = size.sp, fontFamily = font,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            shadow = Shadow(Color(palette.leaf1), Offset.Zero, halo)),
        maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = mask.onTextLayout)
}

@Composable
internal fun ComposeGrainScope.PrototypeButton(
    identity: String,
    label: String,
    palette: DayPalette,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    rewardKey: RewardAnchorKey? = null,
    registry: RewardAnchorRegistry? = null,
    onClick: () -> Unit,
) {
    Box(modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
        .clickable(role = Role.Button, onClick = onClick).testTag("prototype:$identity")
        .padding(vertical = if (primary) 5.dp else 0.dp), contentAlignment = Alignment.Center) {
        if (registry != null && rewardKey != null)
            AndroidView(factory = { View(it).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO } },
                modifier = Modifier.matchParentSize(), onRelease = { registry.unregister(rewardKey, it) },
                update = { registry.register(rewardKey, it) })
        Box(Modifier.then(if (primary) Modifier.background(Color(palette.accent), RoundedCornerShape(20.dp))
            else Modifier).padding(horizontal = if (primary) 15.dp else 8.dp, vertical = if (primary) 11.dp else 8.dp)) {
            CardText(identity, label, if (primary) palette.accentText else palette.ink2, 13, palette,
                bold = primary)
        }
    }
}
