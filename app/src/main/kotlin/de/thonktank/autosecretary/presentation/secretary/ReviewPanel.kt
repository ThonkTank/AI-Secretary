package de.thonktank.autosecretary.presentation.secretary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.agent.AssistantReview
import de.thonktank.autosecretary.agent.ReviewEdit
import de.thonktank.autosecretary.agent.ReviewRow
import de.thonktank.autosecretary.domain.model.AgentTaskOperation.Kind
import de.thonktank.autosecretary.domain.model.TaskEditConflict.Field
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider
import de.thonktank.autosecretary.presentation.TaskEditorTextFormatter
import de.thonktank.autosecretary.presentation.editor.TaskEditorComposeScreen
import java.time.LocalDate

@Composable
internal fun ReviewPanel(
    review: AssistantReview, palette: DayPalette, enabled: Boolean, modifier: Modifier,
    edit: (ReviewEdit) -> Unit, decide: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val formatter = remember(context) { TaskEditorTextFormatter(AndroidUiTextProvider(context)) }
    val today = LocalDate.now()
    val ink = Color(palette.ink)
    val rows = review.rows
    val selected = rows.filter { it.selected }
    val ready = remember(review, today) { rows.map { it.ready(today) } }
    val duplicates = rows.count { it.needsDecision }
    val complete = ready.count { it }
    val deletes = selected.count { it.kind == Kind.DELETE }
    val valid = selected.isNotEmpty() && rows.indices.all { !rows[it].selected || ready[it] }
    var editing by rememberSaveable(review.id, review.revision) { mutableIntStateOf(-1) }
    fun change(index: Int, action: ReviewEdit.Action) =
        edit(ReviewEdit(review.id, review.revision, index, action))

    Column(modifier.fillMaxWidth()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Text("${rows.size} Aufgaben · ${rows.sumOf { it.draft.steps.size }} Schritte", ink, 19, FontWeight.Bold)
                Text("$complete bereit · ${rows.size - complete - duplicates} zu klären · $duplicates mögliche Duplikate",
                    Color(palette.muted), 13, modifier = Modifier.padding(vertical = 5.dp))
                val open = selected.flatMap { it.questions }.distinct()
                if (open.isNotEmpty()) Text(open.take(3).joinToString(" "), ink, 14)
            }
            itemsIndexed(rows, key = { index, _ -> "${review.id}:$index" }) { index, row ->
                var expanded by rememberSaveable { mutableStateOf(rows.size == 1) }
                val status = when {
                    row.needsDecision -> "Mögliches Duplikat"
                    !ready[index] -> "Rückfrage"
                    row.kind == Kind.DELETE -> "Löschen"
                    else -> "Bereit"
                }
                val kind = when (row.kind) {
                    Kind.CREATE -> "Neu"
                    Kind.UPDATE -> "Ändern"
                    Kind.DELETE -> "Löschen"
                }
                val warning = !ready[index] || row.kind == Kind.DELETE
                Column(Modifier.fillMaxWidth().background(Color(palette.leaf2), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { expanded = !expanded }.padding(vertical = 8.dp)) {
                            Text("$kind: ${row.draft.title.ifBlank { "Titel fehlt" }}", ink, 16, FontWeight.SemiBold)
                            Text(status + if (expanded) "  ▴" else "  ▾", Color(if (warning) palette.bad else palette.muted), 13)
                        }
                        TextButton(if (row.selected) "✓ Gewählt" else "Auswählen", ink, enabled) {
                            change(index, ReviewEdit.Toggle)
                        }
                    }
                    if (expanded) {
                        for (question in row.questions) Text(question, Color(palette.bad), 14)
                        if (row.kind == Kind.CREATE &&
                            row.questions == listOf(de.thonktank.autosecretary.agent.FormValues.RHYTHM) &&
                            row.draft.recurrence == de.thonktank.autosecretary.domain.model.Recurrence.ONCE) {
                            ActionButton("Einmalig", palette, enabled) {
                                change(index, ReviewEdit.Correct(row.draft))
                            }
                        }
                        for (choice in row.choices) TextButton(choice, ink, enabled) {
                            change(index, ReviewEdit.Choose(choice))
                        }
                        if (!row.needsTarget) {
                            if (row.original != null && row.kind == Kind.UPDATE) {
                                Text("Bisher", ink, 13, FontWeight.Bold)
                                Fields(row.original, formatter, ink)
                                Text("Vorgeschlagen", ink, 13, FontWeight.Bold)
                            }
                            Fields(row.draft, formatter, ink)
                            if (row.needsDecision) TextButton("Als eigene Aufgabe behalten", ink, enabled) {
                                change(index, ReviewEdit.KeepBoth)
                            }
                            if (row.kind != Kind.DELETE) TextButton("Angaben prüfen und bearbeiten", ink, enabled) {
                                editing = index
                            }
                        }
                        Text("Aus deiner Nachricht", ink, 12, FontWeight.Bold)
                        Text(row.source, Color(palette.muted), 13, modifier = Modifier.padding(bottom = 8.dp))
                    }
                }
            }
        }
        Text("${selected.size} ausgewählt · $deletes Löschungen", if (deletes > 0) Color(palette.bad) else ink, 13,
            modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton("Verwerfen", Color(palette.bad), enabled) { decide(false) }
            ActionButton("Bestätigen", palette, enabled && valid) { decide(true) }
        }
    }
    if (editing in rows.indices) {
        val index = editing
        DraftDialog(rows[index], palette, today, { editing = -1 }) {
            change(index, ReviewEdit.Correct(it.draft))
            editing = -1
        }
    }
}

@Composable
private fun Fields(draft: de.thonktank.autosecretary.TaskEditorDraft, formatter: TaskEditorTextFormatter, ink: Color) {
    val details = listOf(Field.TITLE, Field.SCHEDULE, Field.ESTIMATE, Field.MISSED_OCCURRENCES,
        Field.NOTE, Field.STEPS).map { formatter.conflictValue(it, draft) }.filter { it != formatter.empty() }
    Text(details.joinToString("\n"), ink, 14, modifier = Modifier.padding(vertical = 6.dp))
}

@Composable
private fun DraftDialog(row: ReviewRow, palette: DayPalette, day: LocalDate,
                        dismiss: () -> Unit, accept: (EditorUiState) -> Unit) {
    var state by rememberSaveable(stateSaver = Saver(save = { it.toBundle() }, restore = { EditorUiState.fromBundle(it) })) {
        mutableStateOf(row.editor())
    }
    fun dispatch(action: TaskEditorAction) {
        val next = TaskEditorStateReducer.reduce(state, action, day)
        state = next.state
        when (next.effect) {
            TaskEditorStateReducer.Effect.SAVE -> accept(next.state)
            TaskEditorStateReducer.Effect.DISMISS -> dismiss()
            else -> Unit
        }
    }
    Dialog(onDismissRequest = { dispatch(TaskEditorAction.back()) },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        TaskEditorComposeScreen(state, palette, day, ::dispatch,
            Modifier.background(Color(palette.background)).imePadding(), previewOnly = true)
    }
}
