package de.thonktank.autosecretary.presentation.editor

import android.content.Context
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.StepEditorValidator
import de.thonktank.autosecretary.editor.EditorStepChange
import de.thonktank.autosecretary.presentation.today.StepCreateDraft
import de.thonktank.autosecretary.presentation.today.StepDialogDraft
import de.thonktank.autosecretary.presentation.today.StepEditDraft
import de.thonktank.autosecretary.presentation.today.StepNoteDraft
import de.thonktank.autosecretary.presentation.today.TodayViewModel

/** Mount boundary for a single-step modal, independent of the task wizard. */
class StepEditorComposeHostView(context: Context) : AbstractComposeView(context) {
    private var draft by mutableStateOf<StepDialogDraft?>(null)
    private var palette by mutableStateOf(DayPalette.at(java.time.LocalTime.NOON, DayPalette.Mode.AUTO))
    private var model: TodayViewModel? = null

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindowOrReleasedFromPool)
    }

    fun bind(draft: StepDialogDraft?, palette: DayPalette, model: TodayViewModel) {
        this.model = model
        this.palette = palette
        this.draft = draft
    }

    @Composable
    override fun Content() {
        val value = draft ?: return
        val stepId = when (value) {
            is StepEditDraft -> value.step.id
            is StepCreateDraft -> value.step.id
            else -> null
        }
        StepEditorDialog(value, palette,
            onChangeStep = { if (stepId != null) model?.changeStepEdit(value.id, stepId, it) },
            onChangeNote = { model?.changeStepNote(it) },
            onSave = { model?.saveStepDialog() },
            onDismiss = { model?.cancelStepDialog() })
    }
}

@Composable
internal fun StepEditorDialog(
    draft: StepDialogDraft,
    palette: DayPalette,
    onChangeStep: (EditorStepChange) -> Unit,
    onChangeNote: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val busy = draft.busy()
    Dialog(
        onDismissRequest = { if (!busy) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            // Otherwise Compose's pre-API-30 wrap-content measurement uses the
            // full display height and can put the fixed actions behind the IME.
            decorFitsSystemWindows = false,
            dismissOnBackPress = !busy,
            dismissOnClickOutside = !busy,
        ),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            // API 26 needs an explicit initial IME mode; resize also keeps touch
            // scroll coordinates above the keyboard instead of behind its window.
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE or
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            onDispose { }
        }
        val focus = rememberSaveable(draft.id) { mutableStateOf<String?>(null) }
        val issues = when {
            draft is StepEditDraft && draft.validated -> StepEditorValidator.issues(draft.step, draft.showCadence())
            draft is StepCreateDraft && draft.validated -> StepEditorValidator.issues(draft.step, draft.showCadence())
            else -> emptySet()
        }
        CompositionLocalProvider(LocalEditorFocusedInputTag provides focus) {
            BoxWithConstraints(Modifier.fillMaxWidth(.94f).systemBarsPadding().imePadding()) {
                val layout = EditorLayout.from(maxWidth.value.toInt(), LocalDensity.current.fontScale)
                Column(Modifier.fillMaxWidth().heightIn(max = maxHeight * .92f)
                    .background(Color.argb(palette.leaf1), RoundedCornerShape(24.dp))
                    .padding(20.dp).testTag("step-editor:dialog").semantics { testTagsAsResourceId = true }) {
                    EditorText(stringResource(if (draft is StepCreateDraft) R.string.step_add
                        else R.string.action_edit_step), Color.argb(palette.ink), 24)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .testTag("step-editor:fields")) {
                        when (draft) {
                            is StepCreateDraft -> {
                                if (draft.receiptCheckRequired) {
                                    EditorText(stringResource(R.string.step_create_restoring), Color.argb(palette.muted), 14,
                                        Modifier.padding(top = 8.dp))
                                } else {
                                    EditorStepFields(draft.step, draft.showCadence(), palette, layout, issues,
                                        requestInitialFocus = true, multilineNote = true, showQuestion = false) {
                                        if (draft.editable()) onChangeStep(it)
                                    }
                                }
                            }
                            is StepEditDraft -> {
                                if (draft.prescriptionProtected) {
                                    EditorText(stringResource(R.string.step_edit_deferred), Color.argb(palette.muted), 14,
                                        Modifier.padding(top = 8.dp))
                                }
                                EditorStepFields(draft.step, draft.showCadence(), palette, layout, issues,
                                    requestInitialFocus = true, multilineNote = true, showQuestion = false) {
                                    if (draft.editable()) onChangeStep(it)
                                }
                                EditorText(stringResource(R.string.step_edit_future_hint), Color.argb(palette.muted), 14,
                                    Modifier.padding(top = 16.dp))
                            }
                            is StepNoteDraft -> EditorStepNoteField(draft.id, draft.text, palette,
                                multiline = true, requestInitialFocus = true) {
                                if (draft.editable()) onChangeNote(it)
                            }
                            else -> error("Unsupported step dialog draft")
                        }
                    }
                    if (draft.error.isNotEmpty()) {
                        EditorText(draft.error, Color.argb(palette.bad), 16,
                            Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                        EditorButton(stringResource(android.R.string.cancel), palette, onDismiss,
                            enabled = !busy, modifier = Modifier.testTag("step-editor:cancel"))
                        EditorButton(stringResource(when {
                            draft is StepCreateDraft && draft.receiptCheckRequired -> R.string.action_retry
                            draft is StepCreateDraft -> R.string.today_step_submit
                            else -> R.string.action_save
                        }), palette, onSave,
                            enabled = !busy, primary = true, modifier = Modifier.testTag("step-editor:save"))
                    }
                }
            }
        }
    }
}
