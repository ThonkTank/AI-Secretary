package de.thonktank.autosecretary

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import de.thonktank.autosecretary.domain.model.*
import de.thonktank.autosecretary.presentation.secretary.SecretaryComposeHostView
import de.thonktank.autosecretary.presentation.secretary.SecretaryScreenState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-xhdpi")
class SecretaryHostActionsRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun onlyCurrentBindingCanDecideAndOnlyAcceptedSendClearsDraft() {
        val visibility = "robolectric.areWindowsMarkedVisible"
        val previous = System.getProperty(visibility)
        System.setProperty(visibility, "true")
        try {
            Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
                val calls = mutableListOf<String>()
                var accept = false
                val listener = object : SecretaryComposeHostView.Listener {
                    override fun onSend(message: String): Boolean {
                        calls.add(message)
                        return accept
                    }
                    override fun onConfirm(proposalId: String) { calls.add("confirm") }
                    override fun onReject(proposalId: String) { calls.add("reject") }
                    override fun onOpenTask(key: String) { calls.add("open") }
                    override fun onLoadOlderMessages() = error("Unexpected paging")
                    override fun onRetry(messageId: String) = error("Unexpected retry")
                }
                val palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.AUTO)
                val task = TaskDefinition.basic("Laufen", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, listOf("Los"))
                val proposal = AgentTaskChangeSet("p", "Plan", listOf(AgentTaskOperation.create(task)))
                lateinit var view: SecretaryComposeHostView
                fun show(busy: Boolean = false) {
                    view.bind(SecretaryScreenState(emptyList(), proposal, busy, ""), palette, listener, "task", "Laufen")
                }
                compose.runOnUiThread {
                    val activity = controller.setup().get()
                    view = SecretaryComposeHostView(activity)
                    activity.setContentView(view)
                    show()
                }
                val input = compose.onNodeWithContentDescription("Nachricht")
                val send = compose.onNodeWithContentDescription("Senden")
                val confirm = compose.onNodeWithContentDescription("Bestätigen")
                val reject = compose.onNodeWithText("Verwerfen")
                val open = compose.onNodeWithText("Aufgabe öffnen · Laufen")
                input.performTextReplacement("Entwurf")
                val installed = listOf(send, confirm, reject, open).map { it.clickAction() }
                compose.runOnIdle {
                    view.unbind()
                    installed.forEach { it() }
                    show()
                }
                compose.waitForIdle()
                compose.runOnIdle { installed.forEach { it() } }
                assertTrue(calls.toString(), calls.isEmpty())
                input.assertTextEquals("Entwurf")

                val current = send.clickAction()
                compose.runOnIdle { show() }
                compose.runOnIdle { current() }
                input.assertTextEquals("Entwurf")
                assertEquals(listOf("Entwurf"), calls)
                compose.runOnIdle { show(busy = true) }
                confirm.assertIsNotEnabled()
                reject.assertIsNotEnabled()
                send.assertIsNotEnabled()
                compose.runOnIdle { accept = true; show() }
                confirm.performSemanticsAction(SemanticsActions.OnClick)
                reject.performSemanticsAction(SemanticsActions.OnClick)
                send.performSemanticsAction(SemanticsActions.OnClick)
                assertEquals(listOf("Entwurf", "confirm", "reject", "Entwurf"), calls)
                input.assertTextEquals("")
            }
        } finally {
            if (previous == null) System.clearProperty(visibility) else System.setProperty(visibility, previous)
        }
    }

    private fun SemanticsNodeInteraction.clickAction(): () -> Boolean =
        checkNotNull(fetchSemanticsNode().config[SemanticsActions.OnClick].action)
}
