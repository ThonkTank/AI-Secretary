@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package de.thonktank.autosecretary.ui.today.compose

import android.animation.ValueAnimator
import android.content.Context
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.FlowDurationDialog
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.RepetitionInputState
import de.thonktank.autosecretary.RewardAnchorKey
import de.thonktank.autosecretary.RewardAnchorRegistry
import de.thonktank.autosecretary.domain.model.RepetitionProgress
import de.thonktank.autosecretary.presentation.today.FocusStepRowMode
import de.thonktank.autosecretary.presentation.today.FocusStepRowUiModel
import de.thonktank.autosecretary.presentation.today.FocusStepUiModel
import de.thonktank.autosecretary.presentation.today.RepetitionProgressUiModel
import de.thonktank.autosecretary.presentation.today.StepExecutionUiAction
import de.thonktank.autosecretary.presentation.today.TaskActionTarget
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayActionSink
import de.thonktank.autosecretary.timer.TimerSession
import de.thonktank.autosecretary.ui.leaf.ComposeGrainScope
import de.thonktank.autosecretary.ui.today.PrototypeGraphicViews
import de.thonktank.autosecretary.ui.today.SetBarsView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/** Ordinary row controls are Compose; the existing reward and set graphics retain their renderer. */
@Composable
internal fun ComposeGrainScope.StepRowPrototype(
    row: FocusStepRowUiModel,
    owner: TaskActionTarget,
    palette: DayPalette,
    input: RepetitionInputState,
    timer: TimerSession?,
    restBlocks: Boolean,
    recoveryPending: Boolean,
    elapsedRealtime: Long,
    actions: TodayActionSink,
    reorder: StepReorderGesture,
    index: Int,
    count: Int,
    registry: RewardAnchorRegistry?,
    removals: PrototypeRemovalAnimations,
) {
    val context = LocalContext.current
    val step = row.step
    val progress = step.repetitionProgress
    val canExecute = row.action.kind != StepExecutionUiAction.Kind.NONE && !restBlocks
    val right = if (!canExecute) null else PrototypeSwipeAction(
        stringResource(when {
            progress?.kind == RepetitionProgressUiModel.Kind.SINGLE -> R.string.swipe_record_reps
            progress == null && row.action.kind == StepExecutionUiAction.Kind.ADVANCE_PLANNED_REPETITIONS -> R.string.action_complete
            row.action.kind == StepExecutionUiAction.Kind.SUBMIT_REPETITION ||
                row.action.kind == StepExecutionUiAction.Kind.ADVANCE_PLANNED_REPETITIONS -> R.string.swipe_record_set
            else -> R.string.action_complete
        })) {
        if (row.action.kind == StepExecutionUiAction.Kind.SUBMIT_REPETITION)
            actions.emit(TodayAction.SubmitNextRepetition(step.id))
        else emitStepAction(context, row.action, actions)
    }
    val left = PrototypeSwipeAction(stringResource(R.string.swipe_tomorrow)) {
        actions.emit(TodayAction.Tomorrow(owner.item, step.id))
    }
    val description = stringResource(R.string.a11y_today_step_row, step.title)
    val select = stringResource(R.string.a11y_today_step_select)
    val up = stringResource(R.string.a11y_step_up)
    val down = stringResource(R.string.a11y_step_down)
    val front = stringResource(R.string.a11y_today_step_front)
    val back = stringResource(R.string.a11y_today_step_back)
    val scale = remember(step.id) { Animatable(1f) }
    LaunchedEffect(timer?.id, timer?.state) {
        scale.snapTo(1f)
        if (timer != null && timer.state == TimerSession.State.FINISHED && !timer.completionObserved) {
            actions.emit(TodayAction.ObserveTimer(timer.id))
            if (ValueAnimator.areAnimatorsEnabled()) {
                scale.animateTo(1.025f, tween(160))
                scale.animateTo(1f, tween(220))
            }
        }
    }
    PrototypeSwipeSurface(owner.item.key() + ":" + step.id, palette, right, left,
        Modifier.fillMaxWidth().stepReorder(step.id, reorder)
            .testTag("prototype:step:${step.id}").semantics {
                contentDescription = description
                customActions = buildList {
                    if (right != null) add(CustomAccessibilityAction(right.label) { right.perform(); true })
                    add(CustomAccessibilityAction(left.label) { left.perform(); true })
                    if (row.mode == FocusStepRowMode.COMPACT)
                        add(CustomAccessibilityAction(select) { actions.emit(TodayAction.SelectStep(step.id)); true })
                    if (index > 0) {
                        add(CustomAccessibilityAction(up) { reorder.accessibleMove(step.id, index - 1) })
                        add(CustomAccessibilityAction(front) { reorder.accessibleMove(step.id, 0) })
                    }
                    if (index < count - 1) {
                        add(CustomAccessibilityAction(down) { reorder.accessibleMove(step.id, index + 1) })
                        add(CustomAccessibilityAction(back) { reorder.accessibleMove(step.id, count - 1) })
                    }
                }
            }, liftedBy = reorder.lift(step.id), reordering = reorder.movingId == step.id,
        removalAnimations = removals) { headerGesture ->
        Column(Modifier.fillMaxWidth().graphicsLayer { scaleX = scale.value; scaleY = scale.value }) {
            if (index > 0)
                Spacer(Modifier.fillMaxWidth().padding(start = 38.dp).height(1.dp)
                    .background(Color(palette.dot).copy(alpha = .45f)))
            Row(headerGesture.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                val rewardDescription = rewardDescription(row, input)
                Box(Modifier.size(48.dp)
                    .then(anchorModifier("step:${step.id}:reward", step.grainLevel,
                        if (step.reward.resultXp >= 100) 42f else 26f, 26f))
                    .clickable(enabled = canExecute, role = Role.Button) { emitStepAction(context, row.action, actions) }
                    .semantics { contentDescription = rewardDescription }
                    .testTag("prototype:step:${step.id}:reward")) {
                    AndroidView(factory = PrototypeGraphicViews::createDew,
                        modifier = Modifier.size(48.dp), onRelease = PrototypeGraphicViews::releaseDew,
                        update = { view ->
                            PrototypeGraphicViews.bindDew(view, false, false, palette, step.reward.resultXp,
                                row.expanded(), canExecute)
                            view.isClickable = false
                            view.isFocusable = false
                            view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            registry?.register(RewardAnchorKey(RewardAnchorKey.Kind.STEP, step.id), view)
                        })
                }
                CardText("step:${step.id}:title", step.title, palette.ink, 15, palette,
                    Modifier.weight(1f).padding(end = 8.dp).stepReorderHandle(step.id, reorder)
                        .testTag("prototype:step:${step.id}:title")
                        .then(if (row.mode == FocusStepRowMode.COMPACT) Modifier.clickable {
                            actions.emit(TodayAction.SelectStep(step.id))
                        } else Modifier), maxLines = 1)
                if (!row.expanded() && step.amountLabel.isNotEmpty())
                    CardText("step:${step.id}:amount", step.amountLabel, palette.muted, 15, palette,
                        font = Alegreya, maxLines = 1)
                if (step.noteTargetId != null) StepMenu(row, palette, actions, right, left)
            }
            if (step.note.isNotEmpty())
                CardText("step:${step.id}:note", step.note, palette.hint, 15, palette,
                    Modifier.fillMaxWidth().padding(start = 52.dp).layout { measurable, constraints ->
                        // FocusStepRowView gives notes a -4dp top margin, including in row height.
                        val placeable = measurable.measure(constraints)
                        val overlap = 4.dp.roundToPx()
                        layout(placeable.width, (placeable.height - overlap).coerceAtLeast(0)) {
                            placeable.placeRelative(0, -overlap)
                        }
                    }
                        .stepReorderHandle(step.id, reorder), font = Alegreya, maxLines = 2)
            if (row.action.kind == StepExecutionUiAction.Kind.SUBMIT_REPETITION && !restBlocks && progress != null)
                RepetitionControls(step, input, palette, actions)
            TimerControls(step, timer, recoveryPending, elapsedRealtime, palette, actions)
        }
    }
}

@Composable
private fun ComposeGrainScope.RepetitionControls(
    step: FocusStepUiModel,
    input: RepetitionInputState,
    palette: DayPalette,
    actions: TodayActionSink,
) {
    val progress = requireNotNull(step.repetitionProgress)
    val value = input.valueFor(step)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(start = if (maxWidth < 250.dp) 0.dp else 52.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            RepetitionButton(step.id, -1, value > 0, palette) { actions.emit(TodayAction.AdjustRepetition(step.id, -1)) }
            Box(Modifier.widthIn(min = 44.dp).height(44.dp), contentAlignment = Alignment.Center) {
                CardText("step:${step.id}:repetitions", value.toString(), palette.ink, 26, palette,
                    Modifier.testTag("prototype:step:${step.id}:value"), font = Newsreader)
            }
            RepetitionButton(step.id, 1, value < RepetitionProgress.MAX_INPUT, palette) {
                actions.emit(TodayAction.AdjustRepetition(step.id, 1))
            }
            if (progress.showsBars()) {
                val binding = BarsBinding(step.id, progress.slotCount, progress.repetitions,
                    input.editingIndexFor(step), palette)
                Box(Modifier.weight(1f).padding(start = 14.dp)
                    .then(boundsMaskModifier("step:${step.id}:sets"))
                    .horizontalScroll(rememberScrollState())) {
                    AndroidView(factory = { SetBarsView(it) },
                        modifier = Modifier.width((max(1, progress.slotCount) * 30 - 8).dp).height(44.dp)
                            .testTag("prototype:step:${step.id}:sets"),
                        update = { view ->
                            if (view.tag != binding) {
                                view.tag = binding
                                view.bind(step.id, progress.slotCount, progress.repetitions,
                                    input.editingIndexFor(step), palette) { actions.emit(TodayAction.EditRepetition(step.id, it)) }
                            }
                        })
                }
            }
        }
    }
}

private data class BarsBinding(val step: String, val slots: Int, val actual: List<Int>, val selected: Int,
    val palette: DayPalette)

@Composable
private fun ComposeGrainScope.RepetitionButton(
    stepId: String,
    delta: Int,
    enabled: Boolean,
    palette: DayPalette,
    change: () -> Unit,
) {
    val description = stringResource(if (delta < 0) R.string.content_repetition_less else R.string.content_repetition_more)
    val callback by rememberUpdatedState(change)
    val scope = rememberCoroutineScope()
    Box(Modifier.size(44.dp).alpha(if (enabled) 1f else .45f)
        .clickable(enabled = enabled, role = Role.Button) { callback() }
        .semantics { contentDescription = description }
        .testTag("prototype:step:$stepId:${if (delta < 0) "minus" else "plus"}")
        .pointerInput(stepId, delta, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                var repeated = false
                val repeating = scope.launch {
                    delay(300)
                    while (true) { repeated = true; callback(); delay(300) }
                }
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (event.changes.count { it.pressed } > 1 || pointer.isConsumed) break
                        pointer.consume()
                        if (!pointer.pressed) { if (!repeated) callback(); break }
                    }
                } finally { repeating.cancel() }
            }
        }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp).border(1.dp, Color(palette.dot), CircleShape), contentAlignment = Alignment.Center) {
            CardText("step:$stepId:adjust:$delta", if (delta < 0) "−" else "＋", palette.ink2, 18, palette,
                font = Alegreya)
        }
    }
}

@Composable
private fun ComposeGrainScope.TimerControls(
    step: FocusStepUiModel,
    timer: TimerSession?,
    recoveryPending: Boolean,
    elapsed: Long,
    palette: DayPalette,
    actions: TodayActionSink,
) {
    if (timer == null && step.durationSeconds <= 0) return
    val label = when {
        recoveryPending -> stringResource(R.string.timer_recovery_pending)
        timer == null -> formatSeconds(step.durationSeconds)
        timer.state == TimerSession.State.FINISHED -> stringResource(
            if (timer.kind == TimerSession.Kind.REST) R.string.rest_timer_finished else R.string.duration_timer_finished)
        else -> formatSeconds(ceil(timer.remainingAt(elapsed) / 1000.0).toInt())
    }
    Row(Modifier.fillMaxWidth().padding(start = 52.dp, top = 8.dp).height(44.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            CardText("step:${step.id}:timer", label, palette.ink, 18, palette,
                Modifier.testTag("prototype:step:${step.id}:timer"), font = AlegreyaBold, bold = true)
        }
        when {
            timer == null -> TimerLink("step:${step.id}:timer-start", stringResource(R.string.timer_start), palette,
                onClick = { actions.emit(TodayAction.StartDurationTimer(step.id, step.title, step.durationSeconds)) })
            timer.state != TimerSession.State.FINISHED -> {
                if (!recoveryPending) {
                    val running = timer.state == TimerSession.State.RUNNING
                    TimerLink("step:${step.id}:timer-toggle", stringResource(if (running) R.string.timer_pause else R.string.timer_resume),
                        palette, onClick = { actions.emit(if (running) TodayAction.PauseTimer(timer.id) else TodayAction.ResumeTimer(timer.id)) })
                    Spacer(Modifier.width(12.dp))
                }
                TimerLink("step:${step.id}:timer-reset", stringResource(if (timer.kind == TimerSession.Kind.REST)
                    R.string.timer_skip_rest else R.string.timer_reset), palette,
                    onClick = { actions.emit(TodayAction.ResetTimer(timer.id)) })
            }
            timer.kind == TimerSession.Kind.DURATION -> {
                Spacer(Modifier.width(12.dp))
                TimerLink("step:${step.id}:timer-reset", stringResource(R.string.timer_reset), palette,
                    onClick = { actions.emit(TodayAction.ResetTimer(timer.id)) })
            }
        }
    }
}

/** Compose counterpart of TextLinkView, including its independently colored underline. */
@Composable
private fun ComposeGrainScope.TimerLink(identity: String, label: String, palette: DayPalette, onClick: () -> Unit) {
    val mask = textMask(identity)
    var baseline by remember(identity) { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val underlineOffset = with(density) { 4.dp.toPx() }
    val underlineWidth = with(density) { 1.dp.toPx() }
    Box(Modifier.height(44.dp).widthIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick)
        .testTag("prototype:$identity"), contentAlignment = Alignment.Center) {
        BasicText(label, Modifier.then(mask.modifier).drawWithContent {
            drawContent()
            drawLine(Color(palette.dot), Offset(0f, baseline + underlineOffset),
                Offset(size.width, baseline + underlineOffset), underlineWidth)
        }, style = TextStyle(color = Color(palette.hint), fontSize = 17.sp, fontFamily = Alegreya,
            platformStyle = PlatformTextStyle(includeFontPadding = false)),
            onTextLayout = { baseline = it.firstBaseline; mask.onTextLayout(it) })
    }
}

private fun formatSeconds(total: Int): String = String.format(Locale.getDefault(), "%d:%02d", max(0, total) / 60, max(0, total) % 60)

@Composable
private fun ComposeGrainScope.StepMenu(
    row: FocusStepRowUiModel,
    palette: DayPalette,
    actions: TodayActionSink,
    right: PrototypeSwipeAction?,
    left: PrototypeSwipeAction,
) {
    val step = row.step
    var open by remember(step.id) { mutableStateOf(false) }
    var confirmingRemoval by remember(step.id) { mutableStateOf(false) }
    val description = stringResource(R.string.content_step_actions, step.title)
    Box(Modifier.size(48.dp)) {
        Box(Modifier.size(48.dp).clickable(role = Role.Button) { open = true }
            .semantics { contentDescription = description }.testTag("prototype:step:${step.id}:menu"),
            contentAlignment = Alignment.Center) {
            CardText("step:${step.id}:menu", "⋯", palette.muted, 21, palette)
        }
        if (open) Popup(alignment = Alignment.TopEnd, onDismissRequest = { open = false },
            properties = PopupProperties(focusable = true)) {
            Column(Modifier.widthIn(min = 200.dp, max = 300.dp).heightIn(max = 440.dp)
                .background(Color(palette.leaf1), RoundedCornerShape(8.dp))
                .border(1.dp, Color(palette.leaf1Edge), RoundedCornerShape(8.dp))
                .verticalScroll(rememberScrollState()).testTag("prototype:step-menu")) {
                fun choose(action: () -> Unit) { open = false; action() }
                if (right != null) MenuItem(right.label, palette) { choose(right.perform) }
                MenuItem(left.label, palette) { choose(left.perform) }
                MenuItem(stringResource(R.string.action_edit_step), palette) {
                    choose { actions.emit(TodayAction.EditStep(step.noteTargetId)) }
                }
                MenuItem(stringResource(R.string.action_remove_step), palette) {
                    choose { confirmingRemoval = true }
                }
                step.repetitionProgress?.let { progress ->
                    progress.repetitions.indices.forEach { index ->
                        MenuItem(stringResource(R.string.content_edit_set, index + 1), palette) {
                            choose { actions.emit(TodayAction.EditRepetition(step.id, index)) }
                        }
                    }
                    MenuItem(stringResource(R.string.action_finish_today), palette) {
                        choose { actions.emit(TodayAction.FinishStep(step.id)) }
                    }
                }
            }
        }
    }
    if (confirmingRemoval) Dialog(onDismissRequest = { confirmingRemoval = false }) {
        Column(Modifier.fillMaxWidth().background(Color(palette.leaf1), RoundedCornerShape(20.dp)).padding(20.dp)
            .testTag("prototype:remove-confirmation").semantics { testTagsAsResourceId = true }) {
            DialogText(stringResource(R.string.action_remove_step), palette.ink, 22)
            Spacer(Modifier.height(16.dp))
            DialogText(stringResource(R.string.today_remove_step_message, step.title), palette.ink, 16)
            FlowRow(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.End) {
                MenuItem(stringResource(R.string.today_cancel), palette, Modifier.widthIn(min = 80.dp)) { confirmingRemoval = false }
                MenuItem(stringResource(R.string.today_remove_step_confirm), palette, Modifier.widthIn(min = 80.dp)) {
                    confirmingRemoval = false
                    actions.emit(TodayAction.RemoveTodayStep(step.id))
                }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, palette: DayPalette, modifier: Modifier = Modifier.fillMaxWidth(), action: () -> Unit) {
    Box(modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = action).padding(horizontal = 16.dp, vertical = 12.dp)) {
        DialogText(label, palette.ink, 16)
    }
}

@Composable
private fun DialogText(value: String, color: Int, size: Int) {
    BasicText(value, style = TextStyle(color = Color(color), fontSize = size.sp, fontFamily = FontFamily.SansSerif,
        platformStyle = PlatformTextStyle(includeFontPadding = false)))
}

@Composable
private fun rewardDescription(row: FocusStepRowUiModel, input: RepetitionInputState): String {
    val step = row.step
    val progress = step.repetitionProgress
    return when (row.action.kind) {
        StepExecutionUiAction.Kind.SUBMIT_REPETITION -> {
            val current = input.valueFor(step)
            val index = input.editingIndexFor(step)
            if (progress?.kind == RepetitionProgressUiModel.Kind.SINGLE)
                stringResource(R.string.content_confirm_repetitions, current)
            else stringResource(if (index >= 0) R.string.content_update_set else R.string.content_confirm_set,
                if (index >= 0) index + 1 else progress!!.nextSlotNumber(), current)
        }
        StepExecutionUiAction.Kind.ADVANCE_PLANNED_REPETITIONS -> listOfNotNull(
            step.title,
            step.amountLabel.takeIf { it.isNotEmpty() },
            step.note.takeIf { it.isNotEmpty() },
            if (progress != null) stringResource(R.string.content_advance_planned_repetitions,
                progress.plannedRepetitions, step.reward.resultXp)
            else "${step.reward.resultXp} XP, " + stringResource(R.string.action_complete),
        ).joinToString(", ")
        else -> stringResource(R.string.content_complete_step, step.title, step.reward.resultXp)
    }
}

/** The projected action decides execution. UI never derives completion from row position. */
internal fun emitStepAction(context: Context, action: StepExecutionUiAction, actions: TodayActionSink) {
    when (action.kind) {
        StepExecutionUiAction.Kind.TOGGLE -> actions.emit(TodayAction.ToggleStep(action.stepId))
        StepExecutionUiAction.Kind.SUBMIT_REPETITION -> actions.emit(TodayAction.SubmitRepetition(action.stepId))
        StepExecutionUiAction.Kind.ADVANCE_PLANNED_REPETITIONS -> actions.emit(TodayAction.AdvanceStep(action.stepId))
        StepExecutionUiAction.Kind.TOGGLE_WITH_DELAY -> FlowDurationDialog.show(context,
            context.getString(R.string.flow_delay_prompt_title), action.proposedDelayMillis) {
            actions.emit(TodayAction.ToggleStep(action.stepId, it))
        }
        StepExecutionUiAction.Kind.NONE -> Unit
        else -> error("A normal-occurrence prototype cannot render a flow action: ${action.kind}")
    }
}
