package de.thonktank.autosecretary.presentation.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.domain.usecase.LoadTaskHistory

@Composable
internal fun SheetHistory(history: LoadTaskHistory.History?, palette: DayPalette, compact: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    var single by rememberSaveable { mutableStateOf(false) }
    val period = if (single) history?.lastWeek() else history?.fourWeeks()
    val caption = stringResource(if (single) R.string.sheet_one_week else R.string.sheet_four_weeks)
    val muted = Color.argb(palette.muted)
    val ink = Color.argb(palette.ink)
    LeafSurface(palette, Modifier.fillMaxWidth(), level = 2, topEnd = 30, bottomStart = 28,
        padding = PaddingValues(horizontal = 16.dp, vertical = 7.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().testTag("task-editor:history")
                .clickable(role = Role.Button) { open = !open }.heightIn(min = 50.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val heading = stringResource(R.string.sheet_history)
                    EditorText(if (open) heading else "$heading · $caption", ink, 19)
                    if (period != null && period.days().planned() > 0) {
                        val days = stringResource(R.string.sheet_days_done, period.days().done(), period.days().planned())
                        val steps = stringResource(R.string.sheet_steps_done, period.steps().done(), period.steps().planned())
                        EditorText(if (period.steps().planned() > 0) "$days · $steps" else days, muted, 14, serif = false)
                    } else {
                        EditorText(stringResource(if (period == null) R.string.sheet_history_missing
                            else R.string.sheet_history_empty), muted, 14, serif = false)
                    }
                }
                SheetIcon(palette, if (open) SheetSymbol.UP else SheetSymbol.DOWN)
            }
            if (open && period != null) {
                ChipFlow(Modifier.padding(vertical = 8.dp)) {
                    EditorChip(R.string.sheet_one_week, single, palette) { single = true }
                    EditorChip(R.string.sheet_four_weeks, !single, palette) { single = false }
                }
                EditorText(stringResource(R.string.sheet_history_explain), muted, 14, serif = false)
                if (period.steps().planned() > 0) {
                    Section(R.string.sheet_steps, palette)
                    period.byStep().forEach { step ->
                        StatLine(step.label() ?: stringResource(R.string.sheet_history_removed), step.count(), palette)
                    }
                    Section(R.string.editor_weekdays_label, palette)
                    if (compact || period.weekdays().any { it.planned() >= 100 }) {
                        period.weekdays().forEachIndexed { day, count ->
                            StatLine(stringResource(dayLabels[day]), count, palette)
                        }
                    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        period.weekdays().forEachIndexed { day, count ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                EditorText(stringResource(dayLabels[day]), muted, 14, serif = false)
                                EditorText("${count.done()}/${count.planned()}", ink, 13, serif = false)
                                Progress(count, palette)
                            }
                        }
                    }
                }
                EditorButton(stringResource(R.string.sheet_collapse), palette, { open = false })
            }
        }
    }
}

@Composable
private fun Section(title: Int, palette: DayPalette) {
    Spacer(Modifier.height(14.dp))
    SheetRule(palette)
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        EditorText(stringResource(title), Color.argb(palette.ink), 19, Modifier.weight(1f))
        EditorText(stringResource(R.string.sheet_finished), Color.argb(palette.muted), 14, serif = false)
    }
}

@Composable
private fun StatLine(name: String, count: LoadTaskHistory.Count, palette: DayPalette) {
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        EditorText(name, Color.argb(palette.ink), 16, Modifier.weight(1f), serif = false)
        EditorText(stringResource(R.string.sheet_fraction, count.done(), count.planned()),
            Color.argb(palette.muted), 14, serif = false)
    }
    Progress(count, palette)
}

@Composable
private fun Progress(count: LoadTaskHistory.Count, palette: DayPalette) {
    val shape = RoundedCornerShape(2.dp)
    Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(4.dp)
        .background(Color.argb(palette.leaf2Edge), shape)) {
        if (count.done() > 0) Spacer(Modifier.fillMaxHeight().fillMaxWidth(count.done().toFloat() / count.planned())
            .background(Color.argb(palette.accent), shape))
    }
}
