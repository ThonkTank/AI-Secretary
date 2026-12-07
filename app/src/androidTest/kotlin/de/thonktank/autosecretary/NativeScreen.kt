package de.thonktank.autosecretary

import android.app.Activity
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import java.util.concurrent.atomic.AtomicReference

/** Real Android accessibility/input actions and main-thread snapshots; no Compose idle bridge. */
internal class NativeScreen<A : Activity>(private val scenario: ActivityScenario<A>) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val device = UiDevice.getInstance(instrumentation)

    fun onActivity(action: (A) -> Unit) {
        scenario.onActivity { action(it) }
        instrumentation.waitForIdleSync()
    }

    fun <T> read(value: (A) -> T): T {
        val result = AtomicReference<T>()
        scenario.onActivity { result.set(value(it)) }
        return result.get()
    }

    fun await(label: String, timeout: Long = 5_000, predicate: (A) -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeout
        do {
            if (read(predicate)) return
            SystemClock.sleep(40)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("State did not settle: $label")
    }

    fun find(selector: BySelector, scroll: BySelector? = null): UiObject2 {
        device.wait(Until.findObject(selector), if (scroll == null) 5_000 else 1_000)?.let { return it }
        if (scroll != null) {
            for (direction in listOf(Direction.DOWN, Direction.UP)) {
                for (attempt in 0 until 16) {
                    val container = device.wait(Until.findObject(scroll), 1_000) ?: break
                    if (!container.isScrollable) break
                    val more = container.scroll(direction, 0.8f)
                    device.wait(Until.findObject(selector), 500)?.let { return it }
                    if (!more) break
                }
            }
        }
        throw AssertionError("Native element not reachable: $selector")
    }

    fun click(selector: BySelector, scroll: BySelector? = null) {
        find(selector, scroll).click()
        instrumentation.waitForIdleSync()
    }

    fun replaceText(selector: BySelector, text: String, scroll: BySelector? = null) {
        find(selector, scroll).text = text
        instrumentation.waitForIdleSync()
    }

    fun gone(selector: BySelector) {
        assertTrue("Unexpected visible element: $selector", device.wait(Until.gone(selector), 5_000))
    }

    fun accessibilityNode(tag: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 5_000
        fun walk(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.viewIdResourceName == tag) return node
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                val match = walk(child)
                if (match != null) return match
            }
            return null
        }
        do {
            instrumentation.uiAutomation.rootInActiveWindow?.let { root ->
                walk(root)?.let { return it }
            }
            SystemClock.sleep(40)
        } while (SystemClock.uptimeMillis() < deadline)
        throw AssertionError("Accessibility node not found: $tag")
    }

    fun customAction(tag: String, label: String) {
        val node = accessibilityNode(tag)
        val action = node.actionList.singleOrNull { it.label?.toString() == label }
            ?: throw AssertionError("Accessibility action not found: $tag / $label")
        assertTrue("Accessibility action rejected: $label", node.performAction(action.id))
        instrumentation.waitForIdleSync()
    }

    /** Hold and move a real touchscreen pointer; always end or cancel it on failure. */
    fun pointer(
        x: Float,
        y: Float,
        destination: () -> Pair<Float, Float>,
        holdMillis: Long = 0,
        moveMillis: Long = 200,
        holdAtEndMillis: Long = 0,
        cancel: Boolean = false,
        afterHold: () -> Unit = {},
        afterMove: () -> Unit = {},
    ) {
        val down = SystemClock.uptimeMillis()
        var lastX = x
        var lastY = y
        fun send(action: Int, px: Float, py: Float) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, px, py, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try {
                assertTrue("Native pointer injection failed: $action", instrumentation.uiAutomation.injectInputEvent(event, true))
            } finally { event.recycle() }
            lastX = px
            lastY = py
        }
        var ended = false
        send(MotionEvent.ACTION_DOWN, x, y)
        try {
            val holdUntil = SystemClock.uptimeMillis() + holdMillis
            while (SystemClock.uptimeMillis() < holdUntil) {
                SystemClock.sleep(40)
                send(MotionEvent.ACTION_MOVE, x, y)
            }
            afterHold()
            val (targetX, targetY) = destination()
            for (step in 1..12) {
                SystemClock.sleep((moveMillis / 12).coerceAtLeast(1L))
                send(MotionEvent.ACTION_MOVE, x + (targetX - x) * step / 12,
                    y + (targetY - y) * step / 12)
            }
            if (holdAtEndMillis > 0) SystemClock.sleep(holdAtEndMillis)
            afterMove()
            send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, targetX, targetY)
            ended = true
        } finally {
            if (!ended) send(MotionEvent.ACTION_CANCEL, lastX, lastY)
        }
        instrumentation.waitForIdleSync()
    }

    fun actionLabels(tag: String): List<String> =
        accessibilityNode(tag).actionList.mapNotNull { it.label?.toString() }
}
