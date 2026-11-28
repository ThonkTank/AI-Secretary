package de.thonktank.autosecretary

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import de.thonktank.autosecretary.data.local.AgentMessageEntity
import de.thonktank.autosecretary.ui.today.ProductActivitySession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class SecretaryHistoryInstrumentationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)

    @Test
    fun loadingOlderMessagesKeepsTheVisibleMessageInPlace() {
        assertEquals("de.thonktank.autosecretary.test", context.packageName)
        val db = AutoSecretaryApplication.from(context).container().database
        assertEquals(0, db.agent().latestMessages(1).size)
        try {
            db.runInTransaction {
                for (i in 1L..83) {
                    db.agent().insertMessage(AgentMessageEntity(
                        "assistant-viewport-$i", i, "assistant", "Verlaufsnachricht $i", i,
                    ))
                }
            }
            ProductActivitySession(instrumentation).use { session ->
                session.launch()
                visible(By.res(context.packageName, "navigation_assistant")).click()
                visible(By.text("Verlaufsnachricht 83"))

                loadOlderPage("Verlaufsnachricht 44")
                loadOlderPage("Verlaufsnachricht 4")
                scrollTo(By.text("Verlaufsnachricht 1"))
                assertFalse(device.hasObject(By.text(LOAD_OLDER)))
            }
        } finally {
            db.openHelper.writableDatabase.execSQL(
                "DELETE FROM agent_messages WHERE id LIKE 'assistant-viewport-%'",
            )
        }
    }

    private fun loadOlderPage(anchorText: String) {
        val button = By.text(LOAD_OLDER)
        val anchor = By.text(anchorText)
        scrollTo(button)
        val previousTop = visible(anchor).visibleBounds.top
        visible(button).click()
        assertTrue("The previous page boundary must leave the viewport",
            device.wait(Until.gone(button), TIMEOUT_MS))
        assertTrue("Older messages must finish loading",
            device.wait(Until.gone(By.text("Ältere Nachrichten werden geladen")), TIMEOUT_MS))
        val top = visible(anchor).visibleBounds.top
        assertTrue("$anchorText moved from $previousTop to $top", abs(top - previousTop) <= 1)
    }

    private fun scrollTo(selector: BySelector) {
        val history = By.scrollable(true)
        repeat(20) {
            if (device.hasObject(selector)) return
            visible(history).scroll(Direction.UP, .7f)
            device.waitForIdle()
        }
        visible(selector)
    }

    private fun visible(selector: BySelector): UiObject2 =
        device.wait(Until.findObject(selector), TIMEOUT_MS)
            ?: throw AssertionError("Missing visible element $selector")

    private companion object {
        const val LOAD_OLDER = "Ältere Nachrichten laden"
        const val TIMEOUT_MS = 10_000L
    }
}
