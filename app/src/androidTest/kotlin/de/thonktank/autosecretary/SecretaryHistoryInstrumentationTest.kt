package de.thonktank.autosecretary

import android.view.View
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.ViewModelProvider
import de.thonktank.autosecretary.data.local.AgentMessageEntity
import de.thonktank.autosecretary.presentation.secretary.SecretaryViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test

class SecretaryHistoryInstrumentationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun loadingOlderMessagesKeepsTheVisibleMessageInPlace() {
        val db = AutoSecretaryApplication.from(compose.activity).container().database
        assertEquals(0, db.agent().latestMessages(1).size)
        try {
            db.runInTransaction {
                for (i in 1L..83) {
                    db.agent().insertMessage(AgentMessageEntity(
                        "assistant-viewport-$i", i, "assistant", "Verlaufsnachricht $i", i,
                    ))
                }
            }
            compose.runOnUiThread {
                compose.activity.findViewById<View>(R.id.navigation_assistant).performClick()
            }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Verlaufsnachricht 83").fetchSemanticsNodes().isNotEmpty()
            }
            val model = compose.runOnIdle {
                ViewModelProvider(compose.activity)[SecretaryViewModel::class.java]
            }
            val list = compose.onNodeWithTag("assistant:history")
            val load = compose.onNodeWithText("Ältere Nachrichten laden")

            list.performScrollToIndex(40)
            val firstAnchor = compose.onNodeWithText("Verlaufsnachricht 44")
            val beforeFirst = firstAnchor.fetchSemanticsNode().boundsInRoot.top
            load.performClick()
            compose.waitUntil(5_000) { model.state().value.messages.size == 80 }
            assertEquals(beforeFirst, firstAnchor.fetchSemanticsNode().boundsInRoot.top, 1f)

            list.performScrollToIndex(80)
            val secondAnchor = compose.onNodeWithText("Verlaufsnachricht 4")
            val beforeSecond = secondAnchor.fetchSemanticsNode().boundsInRoot.top
            load.performClick()
            compose.waitUntil(5_000) { model.state().value.messages.size == 83 }
            assertEquals(beforeSecond, secondAnchor.fetchSemanticsNode().boundsInRoot.top, 1f)
            assertFalse(model.state().value.hasOlderMessages)
            list.performScrollToIndex(82)
            compose.onNodeWithText("Verlaufsnachricht 1").assertExists()
            load.assertDoesNotExist()
        } finally {
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM agent_messages WHERE id LIKE 'assistant-viewport-%'",
            )
        }
    }
}
