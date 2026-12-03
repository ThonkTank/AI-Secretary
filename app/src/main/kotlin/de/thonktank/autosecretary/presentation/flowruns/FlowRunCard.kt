package de.thonktank.autosecretary.presentation.flowruns

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.R
import de.thonktank.autosecretary.domain.model.FlowGraphRun.State
import de.thonktank.autosecretary.domain.model.FlowRunSummary
import de.thonktank.autosecretary.presentation.mobile.MobileActionButton
import de.thonktank.autosecretary.presentation.mobile.MobileText
import de.thonktank.autosecretary.presentation.mobile.mobileColor
import de.thonktank.autosecretary.presentation.mobile.mobileLeaf
import de.thonktank.autosecretary.presentation.mobile.remainingDurationText

@Composable
internal fun FlowRunCard(
    run: FlowRunSummary,
    busy: Boolean,
    palette: DayPalette,
    nowEpochMillis: Long,
    callbacks: FlowRunsComposeCallbacks,
) {
    val shape = RoundedCornerShape(42.dp, 12.dp, 42.dp, 12.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .mobileLeaf(palette, shape, level = 2)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag(FlowRunsSemantics.card(run.id)),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column {
            MobileText(run.seedTitle, mobileColor(palette.ink), 23, serif = true)
            MobileText(run.taskTitle, mobileColor(palette.muted), 14)
        }
        for (step in run.steps) {
            if (step.state == State.DONE && !step.canAdjustWait) continue
            val status = when (step.state) {
                State.AVAILABLE -> stringResource(R.string.flow_status_ready_short)
                State.WAITING_TIME -> remainingDurationText(step.readyAtEpochMillis, nowEpochMillis)
                    .replace(' ', '\u00a0')
                State.WAITING_RESOURCE -> stringResource(R.string.flow_status_waiting_capacity_short)
                State.DONE -> stringResource(R.string.flow_wait_elapsed)
                State.BLOCKED -> continue
            }
            Column {
                MobileText("${step.title} · $status", mobileColor(palette.ink2), 16)
                if (step.canAdjustWait) {
                    val readyAt = step.readyAtEpochMillis ?: nowEpochMillis
                    val description = stringResource(R.string.flow_wait_adjust_for_step, step.title)
                    MobileActionButton(
                        stringResource(R.string.flow_wait_adjust), palette,
                        { callbacks.onAdjustWait(run.id, step.waitId, readyAt) },
                        modifier = Modifier.testTag(FlowRunsSemantics.adjustWait(step.waitId)),
                        enabled = !busy,
                        minHeight = 48.dp,
                        accessibilityLabel = description,
                    )
                }
            }
        }
        if (run.collectionAvailable) {
            MobileText(stringResource(R.string.flow_collection_in_task_sheet), mobileColor(palette.accent), 16)
        }
        val held = run.resources.filter { it.state.consumesCapacity() }
        if (held.isNotEmpty()) {
            val resources = held.map { stringResource(R.string.flow_occupied_resource, it.units, it.name) }
            MobileText(stringResource(R.string.flow_occupied_resources, resources.joinToString(" · ")),
                mobileColor(palette.muted), 14)
        }
    }
}
