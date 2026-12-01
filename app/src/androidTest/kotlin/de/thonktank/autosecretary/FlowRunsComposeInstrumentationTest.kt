package de.thonktank.autosecretary

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.filters.SdkSuppress
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsComposeFixture
import de.thonktank.autosecretary.presentation.flowruns.FlowRunsSemantics
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@SdkSuppress(maxSdkVersion = 36)
class FlowRunsComposeInstrumentationTest {
    @get:Rule
    val compose = createAndroidComposeRule<FlowRunsComposeHarnessActivity>()

    @Test
    fun backCrossesTheHostBoundaryExactlyOnce() {
        clickAction(FlowRunsSemantics.BACK, "back")
    }

    @Test
    fun eachParallelWaitReportsItsOwnIdentityAndDeadlineExactlyOnce() {
        with(FlowRunsComposeFixture) {
            compose.onNodeWithText("Trockene Wäsche wegräumen · Bereit").assertExists()
            compose.onNodeWithText("Belegt · 2 × Wäscheständer").assertExists()
            compose.onNodeWithText("Schrank schließen", substring = true).assertDoesNotExist()
            compose.onNodeWithTag(FlowRunsSemantics.adjustWait(FIRST_WAIT))
                .assertContentDescriptionEquals("Wartezeit für Buntwäsche aufhängen ändern")
            compose.onNodeWithTag(FlowRunsSemantics.adjustWait(SECOND_WAIT))
                .assertContentDescriptionEquals("Wartezeit für Feinwäsche auslüften ändern")
            clickAction(FlowRunsSemantics.adjustWait(FIRST_WAIT), "adjust:$PARALLEL_RUN:$FIRST_WAIT:$FIRST_READY_AT")
            clickAction(FlowRunsSemantics.adjustWait(SECOND_WAIT), "adjust:$PARALLEL_RUN:$SECOND_WAIT:$SECOND_READY_AT")
        }
    }

    @Test
    fun loadingEmptyErrorAndChangingStatesStayExplicit() {
        compose.runOnUiThread { compose.activity.render(FlowRunsComposeFixture.loading()) }
        compose.onNodeWithTag(FlowRunsSemantics.LOADING).assertExists()

        compose.runOnUiThread { compose.activity.render(FlowRunsComposeFixture.empty()) }
        compose.onNodeWithTag(FlowRunsSemantics.EMPTY).assertExists()

        compose.runOnUiThread { compose.activity.render(FlowRunsComposeFixture.error()) }
        compose.onNodeWithTag(FlowRunsSemantics.ERROR).assertExists()
        clickAction(FlowRunsSemantics.ERROR_DISMISS, "dismiss-error:1")

        compose.runOnUiThread { compose.activity.render(FlowRunsComposeFixture.changing()) }
        compose.onNodeWithTag(FlowRunsSemantics.CHANGING).assertExists()
        for (waitId in listOf(FlowRunsComposeFixture.FIRST_WAIT, FlowRunsComposeFixture.SECOND_WAIT)) {
            val tag = FlowRunsSemantics.adjustWait(waitId)
            compose.onNodeWithTag(FlowRunsSemantics.SCREEN).performScrollToNode(hasTestTag(tag))
            compose.onNodeWithTag(tag).assertIsNotEnabled()
        }
    }

    private fun clickAction(tag: String, expectedAction: String) {
        compose.onNodeWithTag(FlowRunsSemantics.SCREEN).performScrollToNode(hasTestTag(tag))
        compose.onNodeWithTag(tag).performClick()
        compose.runOnIdle {
            assertEquals(expectedAction, compose.activity.lastAction)
            assertEquals(1, compose.activity.actionCount(expectedAction))
        }
    }
}
