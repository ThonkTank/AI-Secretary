package de.thonktank.autosecretary.presentation.editor

import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.FlowEditorForm
import de.thonktank.autosecretary.FlowEditorState
import de.thonktank.autosecretary.FlowEditorViewModel
import de.thonktank.autosecretary.FlowWaitUnit

/** Dedicated flow surface; normal task-editor pages are deliberately not reused or changed. */
@Composable
fun FlowTileEditorScreen(
    state: FlowEditorState,
    palette: DayPalette,
    editor: FlowEditorViewModel,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusedInput = rememberSaveable { mutableStateOf<String?>(null) }
    CompositionLocalProvider(LocalEditorFocusedInputTag provides focusedInput) {
        FlowTileEditorContent(state, palette, editor, onSave, onCancel, modifier)
    }
}

@Composable
private fun FlowTileEditorContent(state: FlowEditorState, palette: DayPalette,
    editor: FlowEditorViewModel, onSave: () -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    val scroll = rememberScrollState()
    var viewport by remember { mutableStateOf(Rect.Zero) }
    // Measure a separate, non-scrolling layout. The Column's coordinates describe
    // its tall content, not the screen edge at which a held tile must start scrolling.
    Box(modifier.fillMaxSize().background(Color.argb(palette.background)).imePadding()
        .semantics { testTagsAsResourceId = true }
        .onGloballyPositioned { viewport = it.boundsInRoot() }) {
      Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp).testTag("flow-editor")) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            EditorButton("Abbrechen", palette, onCancel, enabled = state.canDiscard,
                modifier = Modifier.testTag("flow-editor:cancel-draft"))
            EditorText("${state.page}/2", Color.argb(palette.muted), 16, serif = false,
                modifier = Modifier.padding(top = 14.dp))
            EditorButton("↶", palette, editor::undo,
                enabled = state.canUndo && !state.loading && !state.saving && !state.savePending && !state.loadFailed,
                contentDescription = "Rückgängig")
        }
        state.error?.let { EditorText(it, Color.argb(palette.bad), 16, serif = false,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        when {
            state.loading -> EditorText("Ablauf wird geladen …", Color.argb(palette.muted), 17, serif = false)
            state.loadFailed -> EditorButton("Erneut laden", palette, editor::retryLoad)
            state.saving -> EditorText("Wird gespeichert …", Color.argb(palette.muted), 17, serif = false)
            state.savePending -> EditorButton("Erneut speichern", palette, editor::retrySave)
            state.form != null && state.form !is FlowEditorForm.Step -> FlowEditorFormSurface(state.form, state, palette, editor)
            state.page == 1 -> {
                EditorInput(state.draft.name, editor::rename, palette, hint = "Ablaufname",
                    textSize = 30, serif = true, tag = "flow-editor:title",
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Ablaufname" })
                Spacer(Modifier.height(16.dp))
                FlowTileBoard(state, palette, editor, scroll, viewport)
                EditorButton("+ Schritt", palette, { editor.openStep(null) }, modifier = Modifier.fillMaxWidth())
                EditorButton("Weiter", palette, editor::next, primary = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            }
            else -> {
                EditorText("Kapazitäten", Color.argb(palette.ink), 30)
                state.draft.capacities.resources.forEach { resource ->
                    LeafSurface(palette, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Column {
                            EditorButton("${resource.name} · ${resource.capacity}", palette, { editor.openResource(resource.key) })
                            state.draft.capacities.leases.filter { it.resourceKey == resource.key }.forEach { lease ->
                                EditorButton("${lease.units} × ${state.draft.step(lease.acquireStepId).text} – ${state.draft.step(lease.releaseStepId).text}",
                                    palette, { editor.openLease(lease.key) })
                            }
                        }
                    }
                }
                EditorButton("+ Kapazität", palette, { editor.openResource(null) })
                EditorButton("+ Zuordnung", palette, { editor.openLease() },
                    enabled = state.draft.capacities.resources.isNotEmpty())
                EditorButton("Zurück", palette, editor::back)
                EditorButton("Fertig", palette, { if (editor.prepareSave()) onSave() },
                    primary = true, modifier = Modifier.fillMaxWidth())
            }
        }
      }
      (state.form as? FlowEditorForm.Step)?.let { form ->
          Dialog(onDismissRequest = editor::closeForm,
              properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
              val window = (LocalView.current.parent as? DialogWindowProvider)?.window
              DisposableEffect(window) {
                  window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                  onDispose { }
              }
              Column(Modifier.widthIn(max = 380.dp).fillMaxWidth().systemBarsPadding().imePadding()
                  .padding(horizontal = 16.dp, vertical = 12.dp)
                  .semantics { testTagsAsResourceId = true }) {
                  FlowEditorFormSurface(form, state, palette, editor)
              }
          }
      }
    }
}

@Composable
private fun FlowEditorFormSurface(form: FlowEditorForm, state: FlowEditorState, palette: DayPalette,
                                  editor: FlowEditorViewModel) {
    var arranging by rememberSaveable(form::class, form.id) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val arrangingStep = arranging && form is FlowEditorForm.Step
    val title = if (arrangingStep) "Anordnung" else when (form) {
        is FlowEditorForm.Step -> if (form.id == null) "Neuer Schritt" else "Schritt bearbeiten"
        is FlowEditorForm.Resource -> "Kapazität"
        is FlowEditorForm.Lease -> "Zuordnung"
    }
    LeafSurface(palette, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag("flow-editor:form")) {
        Column(Modifier.fillMaxWidth()) {
            EditorText(title, Color.argb(palette.ink), 28)
            val fieldArea = if (form is FlowEditorForm.Step) Modifier.weight(1f, fill = false)
                .verticalScroll(key(arranging) { rememberScrollState() }).testTag("flow-editor:fields") else Modifier
            Column(fieldArea) {
                if (arranging && form is FlowEditorForm.Step) {
                    FlowStepArrangement(form, state.draft, palette, editor) { arranging = false }
                } else {
                    FlowFormFields(form, state, palette, editor) {
                        focus.clearFocus()
                        arranging = true
                    }
                }
            }
            if (!arrangingStep) {
                Spacer(Modifier.height(12.dp))
                if (LocalDensity.current.fontScale >= 1.3f) {
                    EditorButton("Abbrechen", palette, editor::closeForm,
                        modifier = Modifier.fillMaxWidth().testTag("flow-editor:cancel-form"))
                    EditorButton("Speichern", palette, editor::submitForm, primary = true, modifier = Modifier.fillMaxWidth())
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    EditorButton("Abbrechen", palette, editor::closeForm,
                        modifier = Modifier.testTag("flow-editor:cancel-form"))
                    EditorButton("Speichern", palette, editor::submitForm, primary = true)
                }
            }
        }
    }
}

@Composable
private fun FlowFormFields(form: FlowEditorForm, state: FlowEditorState, palette: DayPalette,
                           editor: FlowEditorViewModel, openArrangement: () -> Unit) {
    if (form is FlowEditorForm.Step) state.error?.let {
        EditorText(it, Color.argb(palette.bad), 16, serif = false,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    when (form) {
        is FlowEditorForm.Step -> {
            FlowField("Name", "name", form.nameText, palette, editor::changeStepName)
            EditorText("Wartezeit danach", Color.argb(palette.ink2), 17,
                modifier = Modifier.padding(top = 14.dp), serif = false)
            val large = LocalDensity.current.fontScale >= 1.3f
            if (large) {
                FlowWaitAmount(form, palette, editor, Modifier.fillMaxWidth())
                FlowWaitUnitSelector(form, palette, editor, Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowWaitAmount(form, palette, editor, Modifier.weight(1f))
                FlowWaitUnitSelector(form, palette, editor, Modifier.weight(1f))
            }
            FlowCheck("Beim Start nachfragen", form.waitInput.askOnStart,
                palette, editor::changeAskOnStart)
            form.daysText?.let {
                FlowField("Start alle … Tage", "days", it, palette, editor::changeStepDays, true)
            }
            if (form.id != null && state.draft.steps.size > 1) {
                EditorButton("Anordnung", palette, openArrangement,
                    modifier = Modifier.fillMaxWidth().testTag("flow-editor:arrange"))
                form.position?.label?.let { EditorText(it, Color.argb(palette.accent), 16, serif = false) }
            }
        }
        is FlowEditorForm.Resource -> {
            FlowField("Name", "name", form.nameText, palette, editor::changeResourceName)
            FlowField("Gesamtmenge", "total", form.totalText, palette, editor::changeResourceTotal, true)
        }
        is FlowEditorForm.Lease -> {
            FlowChoice("Kapazität", "resource", state.draft.capacities.resources.map { it.key to it.name },
                form, palette, form.resourceId, editor::changeLeaseResource)
            FlowField("Benötigte Menge", "quantity", form.quantityText, palette, editor::changeLeaseQuantity, true)
            val steps = state.draft.steps.map { it.id to it.text }
            FlowChoice("Reservieren bei", "from", steps, form, palette,
                form.fromStepId, editor::changeLeaseFrom)
            FlowChoice("Freigeben nach", "to", steps, form, palette,
                form.toStepId, editor::changeLeaseTo)
            FlowCheck("Nach der Wartezeit freigeben", form.releaseAfterWait, palette,
                editor::changeReleaseAfterWait)
        }
    }
}

@Composable private fun FlowWaitAmount(form: FlowEditorForm.Step, palette: DayPalette, editor: FlowEditorViewModel, modifier: Modifier) {
    EditorInput(form.waitInput.amountText, editor::changeWaitAmount, palette,
        number = true, modifier = modifier.semantics { contentDescription = "Wartezeit danach" }, tag = "flow-editor:duration")
}

@Composable private fun FlowWaitUnitSelector(form: FlowEditorForm.Step, palette: DayPalette, editor: FlowEditorViewModel, modifier: Modifier) {
    val options = FlowWaitUnit.entries.map { unit -> unit to when (unit) {
        FlowWaitUnit.MINUTES -> "Minuten"
        FlowWaitUnit.HOURS -> "Stunden"
        FlowWaitUnit.DAYS -> "Tage"
    } }
    FlowChoice("Einheit", "unit", options, form, palette,
        form.waitInput.unit, editor::changeWaitUnit, modifier)
}

@Composable private fun FlowField(label: String, tag: String, value: String, palette: DayPalette,
                                  onValueChange: (String) -> Unit, number: Boolean = false) {
    EditorText(label, Color.argb(palette.ink2), 17, modifier = Modifier.padding(top = 14.dp), serif = false)
    EditorInput(value, onValueChange, palette, number = number,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }, tag = "flow-editor:$tag")
}

@Composable private fun FlowCheck(label: String, checked: Boolean, palette: DayPalette,
                                  onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox,
        onValueChange = onChange).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        EditorText(if (checked) "☑" else "☐", Color.argb(palette.accent), 20,
            modifier = Modifier.clearAndSetSemantics { }, serif = false)
        EditorText(label, Color.argb(palette.ink2), 17, serif = false)
    }
}

@Composable private fun <T> FlowChoice(label: String, tag: String, options: List<Pair<T, String>>,
                                   form: FlowEditorForm, palette: DayPalette, selected: T?, onChange: (T) -> Unit,
                                   modifier: Modifier = Modifier) {
    var expanded by remember(form::class, form.id, tag) { mutableStateOf(false) }
    Column(modifier) {
        EditorButton(options.find { it.first == selected }?.second ?: label, palette,
            { expanded = !expanded }, contentDescription = label,
            modifier = Modifier.fillMaxWidth().testTag("flow-editor:$tag"))
        if (expanded) options.forEach { (value, text) ->
            EditorButton(text, palette, { onChange(value); expanded = false }, modifier = Modifier.fillMaxWidth())
        }
    }
}
