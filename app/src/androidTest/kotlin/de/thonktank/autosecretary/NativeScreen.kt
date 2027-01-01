package de.thonktank.autosecretary

import android.app.Activity
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assert.assertTrue
import de.thonktank.autosecretary.ui.today.TouchGestureDriver
import kotlin.math.roundToInt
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
        val activity = read { it }
        val decor = read { it.window.decorView }
        PresentationAwaiter.await(instrumentation, label, timeout,
            { predicate(activity) }, decor)
    }

    fun find(selector: BySelector, scroll: BySelector? = null, maxScrolls: Int = 16): UiObject2 {
        device.wait(Until.findObject(selector), if (scroll == null) 5_000 else 1_000)?.let { return it }
        if (scroll != null) {
            for (direction in listOf(Direction.DOWN, Direction.UP)) {
                for (attempt in 0 until maxScrolls) {
                    val container = device.wait(Until.findObject(scroll), 1_000) ?: break
                    if (!container.isScrollable) break
                    val more = container.scroll(direction, 0.8f)
                    device.wait(Until.findObject(selector), 500)?.let { return it }
                    if (!more) break
                }
            }
        }
        throw nativeSearchFailure("Native element not reachable: $selector",
            "scroll=$scroll, maxScrolls=$maxScrolls") {
            instrumentation.uiAutomation.rootInActiveWindow
        }
    }

    fun click(selector: BySelector, scroll: BySelector? = null) {
        val tap: (Rect) -> Unit = { bounds ->
            assertTrue("Native tap failed for $selector", device.click(bounds.centerX(), bounds.centerY()))
            instrumentation.waitForIdleSync()
        }
        if (scroll == null) {
            // AnimatedContent can replace several nodes after the authoritative state has changed.
            tapNativeWhenReady(
                discoverBounds = { device.findObject(selector)?.visibleBounds },
                tap = tap,
                failure = {
                    nativeSearchFailure("Native element has no reachable click bounds: $selector",
                        "scroll=null, timeoutMs=5000") {
                        instrumentation.uiAutomation.rootInActiveWindow
                    }
                },
            )
            return
        }
        tapNativeWithScroll(selector, { find(selector, scroll).visibleBounds }, tap)
    }

    /** Scroll the actual tagged native viewport; a missing scroll-finished event is not an end-of-list proof. */
    fun scrollListTo(tag: String, selector: BySelector, maxPages: Int = 100): UiObject2 {
        repeat(maxPages) {
            device.wait(Until.findObject(selector), 300)?.let { return it }
            val node = accessibilityNode(tag)
            val action = node.actionList.firstOrNull {
                it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                    it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
            }
            if (action == null || !node.performAction(action.id)) {
                val bounds = find(By.res(tag)).visibleBounds
                val inset = (bounds.height() / 8).coerceAtLeast(1)
                assertTrue("Native list swipe failed for $tag",
                    device.swipe(bounds.centerX(), bounds.bottom - inset,
                        bounds.centerX(), bounds.top + inset, 24))
            }
            device.wait(Until.findObject(selector), 650)?.let { return it }
        }
        throw nativeSearchFailure("Native element not reachable after $maxPages pages in $tag: $selector",
            "list=$tag, maxPages=$maxPages") {
            instrumentation.uiAutomation.rootInActiveWindow
        }
    }

    /** Snapshot actual visible row geometry, including while a pointer is still held. */
    fun visibleRows(prefix: String): Map<String, Rect> {
        val result = linkedMapOf<String, Rect>()
        fun walk(node: AccessibilityNodeInfo) {
            val tag = node.viewIdResourceName
            if (node.isVisibleToUser && tag != null && tag.startsWith(prefix)) {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                if (!bounds.isEmpty) result[tag] = bounds
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let(::walk)
        }
        instrumentation.uiAutomation.rootInActiveWindow?.let(::walk)
        return result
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
        val driver = TouchGestureDriver(instrumentation, read { it.window.decorView })
        driver.down(intArrayOf(x.roundToInt(), y.roundToInt()))
        try {
            if (holdMillis > 0) driver.holdFor(holdMillis)
            afterHold()
            val (targetX, targetY) = destination()
            driver.moveTo(intArrayOf(targetX.roundToInt(), targetY.roundToInt()), moveMillis)
            if (holdAtEndMillis > 0) driver.holdFor(holdAtEndMillis)
            afterMove()
            if (cancel) driver.cancel() else driver.up()
        } finally {
            driver.cancel()
        }
        instrumentation.waitForIdleSync()
    }

    fun actionLabels(tag: String): List<String> =
        accessibilityNode(tag).actionList.mapNotNull { it.label?.toString() }
}

/** Retry the entire scrolling search once for a stale node, never the tap. */
internal fun tapNativeWithScroll(
    selector: BySelector,
    discoverBounds: () -> Rect,
    tap: (Rect) -> Unit,
) {
    val bounds = try {
        discoverBounds()
    } catch (_: StaleObjectException) {
        discoverBounds()
    }
    assertTrue("Empty click bounds for $selector", !bounds.isEmpty)
    tap(bounds)
}

/** Retry only locating a visible target, within the normal five-second search budget.
 * A failed or already dispatched tap is never retried. Framework IPC is cooperative. */
internal fun tapNativeWhenReady(
    discoverBounds: () -> Rect?,
    tap: (Rect) -> Unit,
    failure: () -> AssertionError,
    now: () -> Long = { SystemClock.uptimeMillis() },
    pause: () -> Unit = { SystemClock.sleep(40) },
) {
    val deadline = now() + 5_000
    do {
        val bounds = try {
            discoverBounds()
        } catch (_: StaleObjectException) {
            null
        }
        if (bounds != null && !bounds.isEmpty) {
            tap(bounds)
            return
        }
        if (now() >= deadline) break
        pause()
    } while (now() < deadline)
    throw failure()
}

internal fun nativeSearchFailure(
    message: String,
    context: String,
    root: () -> AccessibilityNodeInfo?,
): AssertionError = AssertionError("$message\n" + nativeSearchFailureSnapshot(context, root))

/** Failure-only, best-effort snapshot before the scenario is torn down. No UI waits or retries. */
private fun nativeSearchFailureSnapshot(
    context: String,
    root: () -> AccessibilityNodeInfo?,
): String {
    val started = SystemClock.elapsedRealtime()
    val result = StringBuilder("Native search snapshot (deviceEpochMs=${System.currentTimeMillis()}, $context)\n")
    val bounds = Rect()
    var visited = 0
    var truncated = false

    // Limit both traversal and text. The time budget is cooperative between accessibility
    // calls; an individual framework IPC can take longer.
    fun withinBudget(): Boolean {
        val allowed = visited < 96 && result.length < 6000 &&
            SystemClock.elapsedRealtime() - started < 400
        if (!allowed) truncated = true
        return allowed
    }

    fun field(value: CharSequence?): String =
        value?.take(120)?.map { if (it.isISOControl()) ' ' else it }?.joinToString("") ?: "-"

    fun walk(node: AccessibilityNodeInfo, depth: Int) {
        if (!withinBudget()) return
        visited++
        if (node.isVisibleToUser) {
            node.getBoundsInScreen(bounds)
            val row = "${" ".repeat(depth)}class=${field(node.className)} id=${field(node.viewIdResourceName)} " +
                "text=${field(node.text)} desc=${field(node.contentDescription)} bounds=${bounds.toShortString()}\n"
            if (result.length + row.length > 6000) {
                truncated = true
                return
            }
            result.append(row)
        }
        if (depth >= 14) {
            if (node.childCount > 0) truncated = true
            return
        }
        for (index in 0 until node.childCount) {
            if (!withinBudget()) break
            node.getChild(index)?.let { walk(it, depth + 1) }
        }
    }

    try {
        val active = root()
        if (active == null) result.append("Active accessibility root unavailable.\n")
        else walk(active, 0)
    } catch (failure: Throwable) {
        // Preserve the original search assertion even if accessibility capture itself fails.
        result.append("Snapshot unavailable or incomplete: ${failure.javaClass.simpleName}\n")
    }
    if (truncated) result.append("Snapshot truncated (node, depth, text or time limit).\n")
    result.append("Snapshot visited=$visited elapsedMs=${SystemClock.elapsedRealtime() - started}")
    return result.toString()
}
