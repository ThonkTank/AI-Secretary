package de.thonktank.autosecretary.presentation.management

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.domain.model.FlowRunSummary
import de.thonktank.autosecretary.domain.model.FlowGraphRun
import de.thonktank.autosecretary.presentation.mobile.remainingDurationText

@Composable
internal fun TaskManagementRunningFlows(
    runs: List<FlowRunSummary>,
    palette: DayPalette,
    nowEpochMillis: Long,
    onOpen: () -> Unit,
) {
    if (runs.isEmpty()) return
    val resources = LocalResources.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .leaf(palette, level = 2, shape = leafShape(22.dp, 10.dp, 22.dp, 10.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onOpen,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp)
            .testTag("all-tasks:running-flows"),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TaskManagementText(
                resources.getQuantityString(R.plurals.flow_runs_heading, runs.size, runs.size),
                color(palette.ink),
                16,
                Modifier.weight(1f),
                serif = true,
            )
            TaskManagementText("›", color(palette.accent), 22, bold = true)
        }
        runs.take(2).forEach { run ->
            TaskManagementText(
                "${run.seedTitle} · ${flowStatus(run, resources, nowEpochMillis)}",
                color(palette.ink2),
                14,
                Modifier.fillMaxWidth().padding(top = 4.dp),
                maxLines = 1,
            )
        }
        if (runs.size > 2) {
            TaskManagementText(
                resources.getQuantityString(
                    R.plurals.flow_runs_more,
                    runs.size - 2,
                    runs.size - 2,
                ),
                color(palette.muted),
                13,
                Modifier.padding(top = 3.dp),
            )
        }
    }
}

private fun flowStatus(
    run: FlowRunSummary,
    resources: android.content.res.Resources,
    nowEpochMillis: Long,
): String {
    val readySteps = run.steps.filter { it.state == FlowGraphRun.State.AVAILABLE }
    val readyAt = run.readyAtEpochMillis
    return when {
        run.collectionAvailable -> resources.getString(R.string.flow_collection_in_task_sheet_short)
        readySteps.isNotEmpty() -> readySteps.joinToString(", ") { it.title }
        readyAt != null -> resources.getString(
            R.string.flow_status_waiting_time_short,
            remainingDurationText(readyAt, nowEpochMillis),
        )
        else -> resources.getString(R.string.flow_status_waiting_capacity_short)
    }
}
