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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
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
import de.thonktank.autosecretary.presentation.today.RewardTextFormatter
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.NormalTaskActions
import de.thonktank.autosecretary.presentation.today.TodayActionSink
import de.thonktank.autosecretary.presentation.today.TodayFeatureState
import de.thonktank.autosecretary.presentation.today.TodayItemTarget
import de.thonktank.autosecretary.presentation.today.XpVesselUiModel
import de.thonktank.autosecretary.ui.leaf.ComposeGrainScope
import de.thonktank.autosecretary.ui.leaf.ComposeGrainSurface
import de.thonktank.autosecretary.ui.leaf.LeafShape
import de.thonktank.autosecretary.ui.today.EdgeAutoScroller
import de.thonktank.autosecretary.ui.today.FocusCardUiModel
import de.thonktank.autosecretary.ui.today.PrototypeGraphicViews
import de.thonktank.autosecretary.ui.today.XpVesselView
import java.util.Locale
import kotlin.math.min

/** Shared card for normal executions and task targets. The caller owns all Today state and writes. */
@Composable
internal fun TaskCardPrototype(
    row: TimelineTaskUiModel?,
    detail: FocusCardUiModel?,
    palette: DayPalette,
    actions: TodayActionSink,
    removals: PrototypeRemovalAnimations,
    modifier: Modifier = Modifier,
    scrollHost: EdgeAutoScroller.ScrollHost? = null,
    rewardAnchors: RewardAnchorRegistry? = null,
    headerDetail: FocusTaskUiModel? = detail?.task,
    headerQualifier: String = "",
    rowIndex: Int = 0,
    headerHandle: Modifier = Modifier,
) {
    if (row == null) {
        if (detail != null) key(detail.task.actionTarget.item.key()) {
            ComposeGrainSurface(palette, true, modifier.fillMaxWidth(),
                shape = LeafShape(6f, 28f, 6f, 22f)) {
                Column(Modifier.fillMaxWidth()) {
                    StandaloneFocusHeader(detail.task, palette, actions, rewardAnchors)
                    ExpandedTaskContent(detail, palette, actions, scrollHost, rewardAnchors)
                }
            }
        }
        return
    }
    require(detail == null || detail.task.actionTarget.item.key() == row.actionTarget.item.key())
    val hasSwipes = NormalTaskActions.hasHeaderSwipes(row)
    val context = LocalContext.current
    val right = NormalTaskActions.right(row, headerDetail, detail != null)?.let { choice ->
        PrototypeSwipeAction(stringResource(choice.label())) {
            de.thonktank.autosecretary.ui.today.StepActionDispatch.perform(context, choice, actions)
        }
    }
    val left = NormalTaskActions.left(row)?.let { choice ->
        PrototypeSwipeAction(stringResource(choice.label())) {
            de.thonktank.autosecretary.ui.today.StepActionDispatch.perform(context, choice, actions)
        }
    }
    key(row.actionTarget.item.key()) {
        PrototypeSwipeSurface(row.actionTarget.item.key(), palette, right, left,
            modifier.fillMaxWidth().padding(
                start = if (detail == null) if (rowIndex % 2 == 0) 8.dp else 1.dp else 0.dp,
                end = if (detail == null) if (rowIndex % 2 == 0) 3.dp else 7.dp else 0.dp,
            ).testTag("prototype:task:${row.itemId}")
                .semantics { testTagsAsResourceId = true }, removalAnimations = if (hasSwipes) removals else null) { swipeHeader ->
            ComposeGrainSurface(palette, detail != null, Modifier.fillMaxWidth().graphicsLayer {
                rotationZ = if (detail == null) if (rowIndex % 2 == 0) .5f else -.6f else 0f
            }, shape = if (detail != null) LeafShape(6f, 28f, 6f, 22f)
                else if (rowIndex % 2 == 0) LeafShape(20f, 6f, 22f, 5f)
                else LeafShape(6f, 23f, 5f, 24f)) {
                Column(Modifier.fillMaxWidth()) {
                    TaskHeader(row, detail != null, headerDetail, headerQualifier, palette, actions, right, left,
                        if (hasSwipes) swipeHeader else Modifier, rewardAnchors, headerHandle)
                    if (detail != null)
                        ExpandedTaskContent(detail, palette, actions, scrollHost, rewardAnchors)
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
    detail: FocusTaskUiModel?,
    qualifier: String,
    palette: DayPalette,
    actions: TodayActionSink,
    right: PrototypeSwipeAction?,
    left: PrototypeSwipeAction?,
    swipe: Modifier,
    registry: RewardAnchorRegistry?,
    headerHandle: Modifier,
) {
    val narrow = LocalConfiguration.current.screenWidthDp < 365
    val done = row.steps.count { it.done }
    val hasSteps = row.steps.isNotEmpty()
    val ready = hasSteps && done == row.steps.size
    val status = listOfNotNull(
        if (row.overdue) stringResource(R.string.marker_overdue) else null,
        if (hasSteps) stringResource(R.string.today_progress, done, row.steps.size) else null,
        if ((detail?.backlogCount ?: 0) > 0)
            stringResource(R.string.today_backlog_count, detail!!.backlogCount) else null,
    ).joinToString(" · ")
    val showStatus = expanded || row.overdue || (detail?.backlogCount ?: 0) > 0
    val shortQualifier = !expanded && qualifier.isNotEmpty() && qualifier.length < 17
    val progress = listOfNotNull(
        qualifier.takeIf { it.isNotEmpty() && !shortQualifier },
        status.takeIf { showStatus && it.isNotEmpty() },
    ).joinToString(" · ")
    val headerDescription = listOfNotNull(
        stringResource(if (expanded) R.string.today_collapse_task else R.string.today_open_task, row.title),
        status.takeIf { it.isNotEmpty() }, qualifier.takeIf { it.isNotEmpty() },
    ).joinToString(", ")
    Row(swipe.fillMaxWidth().heightIn(min = if (expanded) 73.dp else 48.dp)
        .padding(start = if (expanded && narrow) 12.dp else if (expanded) 18.dp else 15.dp,
            end = if (expanded) 8.dp else 12.dp, top = if (expanded) 6.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).heightIn(min = 48.dp)
            .then(headerHandle)
            .clickable(role = Role.Button) { actions.emit(TodayAction.selectTask(row.actionTarget)) }
            .semantics {
                contentDescription = headerDescription
                customActions = listOfNotNull(right, left).map { choice ->
                    CustomAccessibilityAction(choice.label) { choice.perform(); true }
                }
            }.testTag("prototype:task-header").padding(top = 7.dp, bottom = 7.dp, end = 6.dp),
            verticalArrangement = Arrangement.Center) {
            CardText("task:title", row.title, palette.ink, if (expanded) if (narrow) 21 else 24 else 18,
                palette, font = FontFamily.Serif)
            if (progress.isNotEmpty())
                CardText("task:status", progress, if (row.overdue) palette.bad else palette.hint, 12, palette)
        }
        val flow = row.actionTarget.item.kind == TodayItemTarget.Kind.FLOW_TASK_SHEET
        if (flow && expanded) {
            PrototypeGraphicViews.FlowChains(detail?.chains ?: emptyList(), palette, actions, registry, Modifier.weight(1f))
        } else {
        val vessel = detail?.vessel?.withReady(ready) ?: remember(row.reward, row.steps.size) {
            XpVesselUiModel.of(row.reward, 0, row.steps.size, false, RewardTextFormatter(Locale.GERMANY))
        }
        val baseSummary = if (expanded) null else if (hasSteps)
            stringResource(R.string.journal_fraction, done, row.steps.size)
        else stringResource(R.string.journal_tau, row.reward.resultXp)
        val summary = if (shortQualifier && baseSummary != null) "$qualifier · $baseSummary" else baseSummary
        val canEnd = !row.terminalCondition && !ready &&
            row.actionTarget.item.kind == TodayItemTarget.Kind.OCCURRENCE
        val tap = {
            actions.emit(when {
                flow -> TodayAction.selectTask(row.actionTarget)
                row.terminalCondition -> TodayAction.requestClose(row.taskId, row.title)
                !hasSteps || ready -> TodayAction.collectReady(row.itemId)
                else -> TodayAction.endDayHint(row.itemId)
            })
        }
        val description = if (flow) stringResource(R.string.today_open_task, row.title)
        else if (!hasSteps) stringResource(R.string.content_complete_task, row.title, row.reward.resultXp)
        else row.title + ", " + if (vessel.ready)
            stringResource(R.string.vessel_ready_breakdown, vessel.reward.resultXp,
                vessel.reward.baseXp, vessel.multiplierLabel)
        else stringResource(R.string.vessel_progress_breakdown, vessel.done, vessel.total,
            vessel.reward.resultXp, vessel.reward.baseXp, vessel.multiplierLabel)
        val endLabel = stringResource(R.string.today_end_day)
        Box(Modifier.then(if (expanded) Modifier.size(48.dp) else Modifier.widthIn(min = 48.dp).height(48.dp))
            .then(anchorModifier("task:vessel", detail?.grainLevel ?: row.reward.comboStage))
            .combinedClickable(role = Role.Button, onClick = tap,
                onLongClickLabel = if (canEnd) endLabel else null,
                onLongClick = if (canEnd) ({ actions.emit(TodayAction.requestEndDay(row.actionTarget)) }) else null)
            .semantics { contentDescription = description }.testTag("prototype:vessel")) {
            AndroidView(factory = { XpVesselView(it) },
                modifier = if (expanded) Modifier.size(48.dp) else Modifier.widthIn(min = 48.dp).height(48.dp),
                onRelease = PrototypeGraphicViews::releaseVessel,
                update = { view ->
                    PrototypeGraphicViews.bindVessel(view, vessel, palette, summary, true)
                    view.isEnabled = true
                    view.isClickable = false
                    view.isLongClickable = false
                    view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    if (!flow) registry?.register(RewardAnchorKey(when {
                        row.terminalCondition -> RewardAnchorKey.Kind.TASK
                        hasSteps -> RewardAnchorKey.Kind.VESSEL
                        else -> RewardAnchorKey.Kind.OCCURRENCE
                    }, if (row.terminalCondition) row.taskId else row.itemId), view)
                })
        }
        }
        if (expanded) TaskMenu(row.actionTarget, palette, actions)
    }
}

/** Focus-only header: no fabricated timeline row, selection, or header gestures. */
@Composable
private fun ComposeGrainScope.StandaloneFocusHeader(
    task: FocusTaskUiModel,
    palette: DayPalette,
    actions: TodayActionSink,
    registry: RewardAnchorRegistry?,
) {
    val flow = task.actionTarget.item.kind == TodayItemTarget.Kind.FLOW_TASK_SHEET
    val hasVessel = task.steps.isNotEmpty() && !flow
    Row(Modifier.fillMaxWidth().heightIn(min = 73.dp).padding(start = 18.dp, end = 8.dp, top = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(vertical = 7.dp, horizontal = 4.dp)) {
            CardText("task:title", task.title(), palette.ink, 24, palette, font = FontFamily.Serif)
            if (task.placementLabel.isNotEmpty())
                CardText("task:placement", task.placementLabel, palette.hint, 14, palette)
            if (task.backlogCount > 0)
                CardText("task:backlog", stringResource(R.string.today_backlog_count, task.backlogCount),
                    palette.hint, 14, palette)
        }
        when {
            flow -> PrototypeGraphicViews.FlowChains(task.chains, palette, actions, registry, Modifier.weight(1f))
            hasVessel -> {
                val vessel = task.vessel
                val description = task.title() + ", " + if (task.harvestReady)
                    stringResource(R.string.vessel_ready_breakdown, vessel.reward.resultXp,
                        vessel.reward.baseXp, vessel.multiplierLabel)
                else stringResource(R.string.vessel_progress_breakdown, vessel.done, vessel.total,
                    vessel.reward.resultXp, vessel.reward.baseXp, vessel.multiplierLabel)
                Box(Modifier.size(68.dp).then(anchorModifier("task:vessel", task.grainLevel))
                    .clickable(enabled = task.harvestReady, role = Role.Button) {
                        actions.emit(TodayAction.harvest(task.itemId()))
                    }.semantics { contentDescription = description }.testTag("prototype:vessel")) {
                    AndroidView(factory = { XpVesselView(it) }, modifier = Modifier.size(68.dp),
                        onRelease = PrototypeGraphicViews::releaseVessel, update = { view ->
                            PrototypeGraphicViews.bindVessel(view, vessel, palette, null, false)
                            view.isClickable = false
                            view.isLongClickable = false
                            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            registry?.register(RewardAnchorKey(RewardAnchorKey.Kind.VESSEL, task.itemId()), view)
                        })
                }
            }
            else -> {
                val description = stringResource(R.string.content_complete_task, task.title(), task.reward.resultXp)
                Box(Modifier.size(48.dp).then(anchorModifier("task:dew", task.grainLevel,
                    if (task.reward.resultXp >= 100) 42f else 26f, 26f))
                    .clickable(role = Role.Button) {
                        actions.emit(if (task.terminalCondition())
                            TodayAction.requestClose(task.taskId(), task.title())
                        else TodayAction.completeOccurrence(task.itemId()))
                    }.semantics { contentDescription = description }.testTag("prototype:focus-dew")) {
                    AndroidView(factory = PrototypeGraphicViews::createDew, modifier = Modifier.size(48.dp),
                        onRelease = PrototypeGraphicViews::releaseDew, update = { view ->
                            PrototypeGraphicViews.bindDew(view, false, false, palette, task.reward.resultXp, false, true)
                            view.isClickable = false
                            view.isFocusable = false
                            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            registry?.register(RewardAnchorKey(if (task.terminalCondition()) RewardAnchorKey.Kind.TASK
                                else RewardAnchorKey.Kind.OCCURRENCE,
                                if (task.terminalCondition()) task.taskId() else task.itemId()), view)
                        })
                }
            }
        }
        TaskMenu(task.actionTarget, palette, actions)
    }
}

@Composable
private fun ComposeGrainScope.TaskMenu(
    target: de.thonktank.autosecretary.presentation.today.TaskActionTarget,
    palette: DayPalette,
    actions: TodayActionSink,
) {
    val label = stringResource(R.string.content_task_menu)
    Box(Modifier.size(48.dp).clickable(role = Role.Button) {
        actions.emit(TodayAction.openTaskMenu(target))
    }.semantics { contentDescription = label }.testTag("prototype:task-menu"),
        contentAlignment = Alignment.Center) {
        CardText("task:menu", "⋮", palette.ink2, 21, palette, font = AlegreyaBold)
    }
}

@Composable
private fun ComposeGrainScope.ExpandedTaskContent(
    detail: FocusCardUiModel,
    palette: DayPalette,
    actions: TodayActionSink,
    scrollHost: EdgeAutoScroller.ScrollHost?,
    registry: RewardAnchorRegistry?,
) {
    Spacer(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp)
        .background(Color(palette.leaf1Edge)))
    TaskSteps(detail, palette, actions, scrollHost, registry)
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
        if (detail.task.steps.isEmpty())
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
        if (detail.task.steps.isNotEmpty() || detail.task.allowDefer) {
            FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                if (detail.task.actionTarget.item.kind != TodayItemTarget.Kind.FLOW_TASK_SHEET &&
                    detail.task.steps.isNotEmpty() && detail.task.remainingSteps > 0 && detail.task.allowBulkComplete) {
                    PrototypeButton("task:complete-rest", stringResource(R.string.action_complete_rest), palette,
                        primary = true, rewardKey = RewardAnchorKey(RewardAnchorKey.Kind.REST, itemId),
                        registry = registry, onClick = { actions.emit(TodayAction.completeRemaining(itemId)) })
                }
                if (detail.task.allowDefer)
                    PrototypeButton("task:later", stringResource(R.string.journal_later), palette,
                        onClick = { actions.emit(TodayAction.defer(detail.task.actionTarget)) })
            }
        }
    }
    if (detail.task.occurrenceTarget()) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 9.dp), horizontalArrangement = Arrangement.End) {
            PrototypeButton("task:add-step", stringResource(R.string.today_add_step), palette,
                onClick = { actions.emit(TodayAction.createStep(itemId)) })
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
                modifier = Modifier.matchParentSize(), update = { registry.register(rewardKey, it) })
        Box(Modifier.then(if (primary) Modifier.background(Color(palette.accent), RoundedCornerShape(20.dp))
            else Modifier).padding(horizontal = if (primary) 15.dp else 8.dp, vertical = if (primary) 11.dp else 8.dp)) {
            CardText(identity, label, if (primary) palette.accentText else palette.ink2, 13, palette,
                bold = primary)
        }
    }
}
