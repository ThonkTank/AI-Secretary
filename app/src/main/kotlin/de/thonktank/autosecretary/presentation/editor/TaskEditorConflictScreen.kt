package de.thonktank.autosecretary.presentation.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.TaskEditorAction
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.domain.model.TaskEditConflict.Field
import de.thonktank.autosecretary.presentation.TaskEditorTextFormatter

@Composable
internal fun TaskEditorConflictScreen(
    state: EditorUiState,
    palette: DayPalette,
    formatter: TaskEditorTextFormatter,
    onAction: (TaskEditorAction) -> Unit,
    modifier: Modifier,
) {
    val conflict = state.conflict ?: return
    Column(
        modifier.fillMaxSize().background(Color(palette.leaf1))
            .semantics { testTagsAsResourceId = true }.verticalScroll(rememberScrollState())
            .padding(20.dp).testTag("task-editor:conflict"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Question(R.string.editor_conflict_title, palette)
        EditorText(stringResource(R.string.editor_conflict_explain), Color(palette.ink2), 17)
        for (field in conflict.fields) {
            val label = when (field) {
                Field.TITLE -> R.string.field_title_label
                Field.ESTIMATE -> R.string.field_duration_label
                Field.NOTE -> R.string.field_note_label
                Field.SCHEDULE -> R.string.editor_conflict_schedule
                Field.STEPS -> R.string.field_steps_label
                Field.MISSED_OCCURRENCES -> R.string.field_backlog_label
            }
            Label(label, palette)
            for (mine in listOf(false, true)) {
                EditorChip(
                    if (mine) R.string.editor_conflict_mine else R.string.editor_conflict_stored,
                    conflict.choices[field] == mine, palette,
                    Modifier.testTag("task-editor:conflict:${field.name}:$mine"),
                ) { onAction(TaskEditorAction.chooseConflict(field, mine)) }
                EditorText(formatter.conflictValue(field, if (mine) conflict.mine else conflict.stored),
                    Color(palette.ink), 16)
            }
        }
        if (state.feedback.storageError.isNotEmpty()) EditorText(state.feedback.storageError, Color(palette.bad), 16)
        EditorButton(stringResource(R.string.action_save), palette, { onAction(TaskEditorAction.save()) },
            modifier = Modifier.testTag("task-editor:conflict-save"),
            enabled = conflict.complete(), primary = true)
        EditorButton(stringResource(R.string.ask_discard_keep), palette,
            { onAction(TaskEditorAction.closeConflict()) })
    }
}
