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
import de.thonktank.autosecretary.presentation.mobile.MobileActionButton
import de.thonktank.autosecretary.presentation.mobile.MobileActionStyle
import de.thonktank.autosecretary.presentation.mobile.MobileText
import de.thonktank.autosecretary.presentation.mobile.mobileColor
import de.thonktank.autosecretary.presentation.mobile.mobileLeaf

@Composable
internal fun FlowStatusPanel(text: String, palette: DayPalette, tag: String) {
    val shape = RoundedCornerShape(30.dp, 10.dp, 30.dp, 10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .mobileLeaf(palette, shape, level = 3)
            .padding(horizontal = 18.dp, vertical = 18.dp)
            .testTag(tag),
    ) {
        MobileText(text, mobileColor(palette.hint), 17)
    }
}

@Composable
internal fun FlowErrorPanel(
    text: String,
    errorId: Long,
    palette: DayPalette,
    onDismiss: (Long) -> Unit,
) {
    val shape = RoundedCornerShape(30.dp, 10.dp, 30.dp, 10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .mobileLeaf(palette, shape, level = 3, edgeColor = palette.bad)
            .padding(horizontal = 18.dp, vertical = 18.dp)
            .testTag(FlowRunsSemantics.ERROR),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MobileText(text, mobileColor(palette.bad), 17)
        MobileActionButton(
            label = stringResource(R.string.flow_error_dismiss),
            palette = palette,
            onClick = { onDismiss(errorId) },
            modifier = Modifier.testTag(FlowRunsSemantics.ERROR_DISMISS),
            style = MobileActionStyle.DESTRUCTIVE,
        )
    }
}
