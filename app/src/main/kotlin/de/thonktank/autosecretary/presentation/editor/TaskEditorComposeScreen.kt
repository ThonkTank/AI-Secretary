package de.thonktank.autosecretary.presentation.editor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.TaskEditorScreenState
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import de.thonktank.autosecretary.presentation.TaskEditorTextFormatter
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider
import java.time.LocalDate

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TaskEditorComposeScreen(
    state: EditorUiState,
    palette: DayPalette,
    today: LocalDate,
    onAction: (TaskEditorAction) -> Unit,
    modifier: Modifier = Modifier,
    contentTopInset: Dp = 0.dp,
    contentBottomInset: Dp = 0.dp,
    previewOnly: Boolean = false,
    sheet: TaskEditorScreenState? = null,
) {
    if (!state.open || state.loading) return
    val context = LocalContext.current
    val density = LocalDensity.current
    val windowInfo = LocalWindowInfo.current
    val windowWidthDp = with(density) { windowInfo.containerSize.width.toDp().value.toInt() }
    val layout = remember(windowWidthDp, density.fontScale) {
        EditorLayout.from(windowWidthDp, density.fontScale)
    }
    val formatter = remember(context) {
        TaskEditorTextFormatter(AndroidUiTextProvider(context))
    }
    if (state.conflict != null) {
        TaskEditorConflictScreen(state, palette, formatter, onAction,
            modifier.padding(top = contentTopInset, bottom = contentBottomInset))
        return
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .testTag("task-editor:compose").semantics { testTagsAsResourceId = true },
    ) {
        val hiddenByPrompt = if (state.feedback.prompt == EditorUiState.Prompt.NONE) Modifier
        else Modifier.clearAndSetSemantics { }
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = contentTopInset, bottom = contentBottomInset)
                .then(hiddenByPrompt),
        ) {
            if (state.taskId != null && !previewOnly) {
                androidx.compose.runtime.key(state.taskId, sheet?.inputGeneration) {
                    TaskSheet(state, sheet, palette, today, layout, formatter, onAction)
                }
            } else {
                EditorHeader(state, palette, layout, onAction)
                EditorPageViewport(
                    state = state,
                    palette = palette,
                    today = today,
                    layout = layout,
                    formatter = formatter,
                    onAction = onAction,
                    modifier = Modifier.weight(1f),
                )
                EditorFooter(state, palette, layout, onAction, previewOnly)
            }
        }
        if (state.feedback.prompt != EditorUiState.Prompt.NONE) {
            EditorPrompt(state, palette, layout, onAction)
        }
    }
}

@Composable
private fun EditorHeader(
    state: EditorUiState,
    palette: DayPalette,
    layout: EditorLayout,
    onAction: (TaskEditorAction) -> Unit,
) {
    val detail = state.navigation.expandedStepId != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .padding(start = layout.pageStart, end = layout.pageEnd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EditorButton(
            text = stringResource(
                when {
                    detail -> R.string.editor_back_steps
                    else -> R.string.editor_cancel
                },
            ),
            palette = palette,
            onClick = {
                when {
                    detail -> onAction(TaskEditorAction.expandStep(null))
                    else -> onAction(TaskEditorAction.requestClose())
                }
            },
            contentDescription = stringResource(
                when {
                    detail -> R.string.editor_back_steps
                    else -> R.string.editor_cancel
                },
            ),
        )
        Spacer(Modifier.weight(1f))
        EditorText(
            text = if (detail) {
                stringResource(R.string.step_marker, state.draft.steps.indexOfFirst { it.id == state.navigation.expandedStepId } + 1)
            } else {
                stringResource(if (state.taskId == null) R.string.editor_ctx_new else R.string.editor_ctx_edit)
            },
            color = Color.argb(palette.muted),
            size = 18,
            italic = true,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

@Composable
private fun EditorPageViewport(
    state: EditorUiState,
    palette: DayPalette,
    today: LocalDate,
    layout: EditorLayout,
    formatter: TaskEditorTextFormatter,
    onAction: (TaskEditorAction) -> Unit,
    modifier: Modifier,
) {
    val pageKey = state.navigation.page.name + ':' + (state.navigation.expandedStepId ?: "list")
    val direction = if (state.navigation.returnToSummary) -1 else 1
    AnimatedContent(
        targetState = pageKey,
        modifier = modifier.fillMaxWidth(),
        transitionSpec = {
            val duration = palette.motion.stateChangeDurationMs.toInt()
            val easing = CubicBezierEasing(.2f, .7f, .3f, 1f)
            val enter: EnterTransition = fadeIn(tween(duration, easing = easing)) +
                    slideInHorizontally(tween(duration, easing = easing)) { direction * it / 10 }
            val exit: ExitTransition = fadeOut(tween(duration, easing = easing)) +
                    slideOutHorizontally(tween(duration, easing = easing)) { -direction * it / 12 }
            enter togetherWith exit
        },
        label = "task-editor-page",
    ) { animatedPageKey ->
        val animatedPage = EditorUiState.Page.valueOf(animatedPageKey.substringBefore(':'))
        val animatedStepId = animatedPageKey.substringAfter(':').takeUnless { it == "list" }
        val displayedState = state
            .withPage(animatedPage, state.navigation.returnToSummary)
            .withExpandedStep(animatedStepId)
        var restoredScroll by rememberSaveable(animatedPageKey) { mutableIntStateOf(0) }
        val scroll = rememberScrollState(restoredScroll)
        LaunchedEffect(scroll) {
            snapshotFlow { scroll.value }.collect { restoredScroll = it }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .testTag("task-editor:scroll:$animatedPageKey")
                .padding(
                    start = layout.pageStart,
                    top = 8.dp,
                    end = layout.pageEnd,
                    bottom = 18.dp,
                ),
        ) {
            val summary = displayedState.navigation.page == EditorUiState.Page.SUMMARY &&
                    displayedState.navigation.expandedStepId == null
            val pageModifier = if (summary) {
                Modifier.fillMaxWidth()
            } else {
                Modifier.fillMaxWidth()
            }
            if (summary) {
                EditorPageContent(
                    displayedState,
                    palette,
                    today,
                    layout,
                    formatter,
                    onAction,
                    pageModifier,
                )
            } else {
                LeafSurface(
                    palette = palette,
                    modifier = pageModifier,
                    rotation = -.7f,
                    padding = androidx.compose.foundation.layout.PaddingValues(
                        start = layout.leafHorizontal,
                        top = layout.leafTop,
                        end = layout.leafHorizontal,
                        bottom = layout.leafBottom,
                    ),
                ) {
                    EditorPageContent(
                        displayedState,
                        palette,
                        today,
                        layout,
                        formatter,
                        onAction,
                        Modifier.fillMaxWidth(),
                    )
                }
            }
            if (state.feedback.storageError.isNotEmpty()) {
                EditorText(
                    state.feedback.storageError,
                    Color.argb(palette.bad),
                    14,
                    Modifier.padding(top = 12.dp),
                    serif = false,
                    bold = true,
                )
            }
        }
    }
}

@Composable
private fun EditorFooter(
    state: EditorUiState,
    palette: DayPalette,
    layout: EditorLayout,
    onAction: (TaskEditorAction) -> Unit,
    previewOnly: Boolean,
) {
    val detail = state.navigation.expandedStepId != null
    val primaryText = stringResource(
        when {
            state.saving -> R.string.update_busy
            detail -> R.string.step_apply
            state.navigation.page == EditorUiState.Page.SUMMARY -> R.string.action_save
            else -> R.string.editor_next
        },
    )
    val primary: @Composable () -> Unit = {
        EditorButton(
            text = if (previewOnly && !detail && state.navigation.page == EditorUiState.Page.SUMMARY)
                "Zur Vorschau" else primaryText,
            palette = palette,
            onClick = {
                when {
                    detail -> onAction(TaskEditorAction.applyStepDetail())
                    state.navigation.page == EditorUiState.Page.SUMMARY -> onAction(TaskEditorAction.save())
                    else -> onAction(TaskEditorAction.advance())
                }
            },
            enabled = !state.saving && !TaskEditorStateReducer.hasVisibleBlockingIssue(state, detail),
            primary = true,
            modifier = Modifier.height(52.dp).testTag("task-editor:primary"),
        )
    }
    val secondary: @Composable () -> Unit = {
        if (!detail && state.navigation.page != EditorUiState.Page.TITLE) {
            EditorButton(
                text = stringResource(
                    if (state.navigation.page == EditorUiState.Page.SUMMARY) R.string.action_discard
                    else R.string.editor_back,
                ),
                palette = palette,
                onClick = {
                    if (state.navigation.page == EditorUiState.Page.SUMMARY) onAction(TaskEditorAction.requestClose())
                    else onAction(TaskEditorAction.previous())
                },
            )
        }
    }
    val destructive: @Composable () -> Unit = {
        when {
            detail -> EditorButton(
                text = stringResource(R.string.step_remove),
                palette = palette,
                onClick = { state.navigation.expandedStepId?.let { onAction(TaskEditorAction.removeStep(it)) } },
                destructive = true,
            )
            !previewOnly && state.navigation.page == EditorUiState.Page.SUMMARY && state.taskId != null -> EditorButton(
                text = stringResource(R.string.action_delete),
                palette = palette,
                onClick = { onAction(TaskEditorAction.requestDelete()) },
                destructive = true,
            )
        }
    }
    if (layout.compact) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.footerHeight)
                .padding(horizontal = layout.pageStart, vertical = 4.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                primary()
                Spacer(Modifier.width(18.dp))
                secondary()
            }
            Row(
                Modifier.fillMaxWidth().height(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                destructive()
                Spacer(Modifier.weight(1f))
                EditorProgress(state, palette, detail)
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(layout.footerHeight)
                .padding(start = layout.pageStart, end = layout.pageEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            primary()
            Spacer(Modifier.width(18.dp))
            secondary()
            Spacer(Modifier.weight(1f))
            destructive()
            EditorProgress(state, palette, detail)
        }
    }
}

@Composable
private fun EditorProgress(state: EditorUiState, palette: DayPalette, detail: Boolean) {
    if (detail || state.navigation.page == EditorUiState.Page.SUMMARY) return
    val pages = listOf(
        EditorUiState.Page.TITLE,
        EditorUiState.Page.SCHEDULE,
        EditorUiState.Page.STEPS,
        EditorUiState.Page.SUMMARY,
    )
    val current = pages.indexOf(state.navigation.page)
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        pages.forEach { page ->
            Box(
                Modifier
                    .width(30.dp)
                    .height(4.dp)
                    .background(
                        if (pages.indexOf(page) <= current) Color.argb(palette.light)
                        else Color.argb(palette.dot).copy(alpha = .5f),
                        androidx.compose.foundation.shape.RoundedCornerShape(3.dp),
                    ),
            )
        }
    }
}

@Composable
private fun EditorPrompt(
    state: EditorUiState,
    palette: DayPalette,
    layout: EditorLayout,
    onAction: (TaskEditorAction) -> Unit,
) {
    val deleting = state.feedback.prompt == EditorUiState.Prompt.DELETE
    val promptPaneTitle = stringResource(
        if (deleting) R.string.ask_delete_kicker else R.string.ask_discard_kicker,
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.argb(palette.ink).copy(alpha = .53f))
            .padding(start = layout.pageStart, end = layout.pageEnd),
        contentAlignment = Alignment.TopCenter,
    ) {
        LeafSurface(
            palette = palette,
            modifier = Modifier
                .padding(top = if (layout.compact) 150.dp else 250.dp)
                .fillMaxWidth()
                .testTag("task-editor:prompt")
                .semantics { paneTitle = promptPaneTitle },
            padding = androidx.compose.foundation.layout.PaddingValues(28.dp, 26.dp),
        ) {
            Column {
                    EditorText(
                        stringResource(if (deleting) R.string.ask_delete_kicker else R.string.ask_discard_kicker),
                        Color.argb(if (deleting) palette.bad else palette.accent),
                        19,
                        italic = true,
                    )
                    EditorText(
                        if (deleting) stringResource(R.string.ask_delete_title, state.draft.title)
                        else stringResource(R.string.ask_discard_title),
                        Color.argb(palette.ink),
                        29,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    val body = if (deleting) {
                        if (state.draft.steps.isEmpty()) stringResource(R.string.ask_delete_body)
                        else stringResource(R.string.ask_delete_body_steps, state.draft.steps.size)
                    } else {
                        if (state.draft.steps.isEmpty()) stringResource(R.string.ask_discard_body)
                        else stringResource(R.string.ask_discard_body_steps, state.draft.steps.size)
                    }
                    EditorText(
                        body,
                        Color.argb(palette.ink2),
                        16,
                        Modifier.padding(top = 8.dp),
                        serif = false,
                    )
                    Row(Modifier.padding(top = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        EditorButton(
                            text = stringResource(
                                if (state.saving) R.string.update_busy
                                else if (deleting) R.string.ask_delete_confirm
                                else R.string.ask_discard_confirm,
                            ),
                            palette = palette,
                            onClick = { onAction(TaskEditorAction.confirmPrompt(state.feedback.prompt)) },
                            primary = true,
                            destructive = deleting,
                            enabled = !state.saving,
                            modifier = Modifier.height(52.dp).testTag("task-editor:prompt-confirm"),
                        )
                        Spacer(Modifier.width(16.dp))
                        EditorButton(
                            text = stringResource(if (deleting) R.string.ask_delete_keep else R.string.ask_discard_keep),
                            palette = palette,
                            onClick = { onAction(TaskEditorAction.cancelPrompt()) },
                        )
                    }
            }
        }
    }
}
