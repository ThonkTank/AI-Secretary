package de.thonktank.autosecretary.ui.today.compose

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.PresentationTrace
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/** Pixel proof: an exit must survive AndroidView's detached RenderNode/display-list cleanup. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h700dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrototypeRemovalAnimationRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    @Config(sdk = [26, 35])
    fun liveNestedRecordingCompositesTranslucentPixelsExactlyOnce() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        lateinit var single: PrototypeRemovalAnimations.Entry
        lateinit var task: PrototypeRemovalAnimations.Entry
        lateinit var row: PrototypeRemovalAnimations.Entry
        val host = ComposeView(activity).apply {
            setContent {
                val owner = rememberPrototypeRemovalAnimations("alpha-test",
                    listOf("single", "task", "row"))
                val singleEntry = rememberPrototypeRemovalEntry(owner, "single")
                val taskEntry = rememberPrototypeRemovalEntry(owner, "task")
                val rowEntry = rememberPrototypeRemovalEntry(owner, "row")
                SideEffect { single = singleEntry; task = taskEntry; row = rowEntry }
                // White is outside every recorded layer, so a second translucent draw is visible.
                Box {
                    Row(Modifier.size(120.dp, 40.dp).background(Color.White)) {
                        Box(Modifier.size(40.dp).background(Color(HALF_BLACK)))
                        Box(Modifier.size(40.dp).recordForRemoval(singleEntry)
                            .background(Color(HALF_BLACK)))
                        Box(Modifier.size(40.dp).recordForRemoval(taskEntry)) {
                            Box(Modifier.size(40.dp).recordForRemoval(rowEntry)
                                .background(Color(HALF_BLACK)))
                        }
                    }
                }
            }
        }
        try {
            activity.setContentView(host)
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            compose.runOnIdle {
                // Draw the live hierarchy; an opaque-only fixture would hide duplicate drawing.
                val live = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
                try {
                    host.draw(Canvas(live))
                    assertTrue("The single layer was really recorded", single.recorded)
                    assertTrue("The task layer was really recorded", task.recorded)
                    assertTrue("The nested row layer was really recorded", row.recorded)
                    val reference = live.getPixel(20, 20)
                    assertEquals("Alpha128 black on white is drawn once", HALF_BLACK_ON_WHITE, reference)
                    assertEquals("One recording layer preserves live alpha", reference, live.getPixel(60, 20))
                    assertEquals("Nested task and row layers preserve live alpha", reference,
                        live.getPixel(100, 20))
                } finally { live.recycle() }
            }
        } finally {
            host.disposeComposition()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun frozenExitRetainsNativeGraphicPixelsAfterTheAndroidViewIsDisposed() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val present = mutableStateOf(true)
        lateinit var entry: PrototypeRemovalAnimations.Entry
        lateinit var native: View
        val host = ComposeView(activity).apply {
            setContent {
                val owner = rememberPrototypeRemovalAnimations("pixel-test",
                    if (present.value) listOf("row") else emptyList())
                // Relax the activity's exact root constraints for the 120 x 80 dp fixture.
                Box {
                    if (present.value) {
                        val row = rememberPrototypeRemovalEntry(owner, "row")
                        SideEffect { entry = row }
                        Box(Modifier.size(120.dp, 80.dp).onGloballyPositioned(row::position)
                            .recordForRemoval(row).background(Color(SHEET))) {
                            AndroidView(factory = { context ->
                                View(context).apply { setBackgroundColor(NATIVE); native = this }
                            }, modifier = Modifier.offset(24.dp, 16.dp).size(32.dp))
                        }
                    }
                }
            }
        }
        var exit: ExitDrawable? = null
        val trace = PresentationTrace.subscribe { event ->
            if (event.owner == "prototype-removal" && event.kind == "exit-start"
                && event.detail == "row") exit = entry.exit
        }
        try {
            activity.setContentView(host)
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            compose.runOnIdle {
                assertTrue("The regression needs the real native child attached", native.isAttachedToWindow)
                assertTrue("The exit contract is tested with animations enabled", ValueAnimator.areAnimatorsEnabled())
                // Force the actual composited draw, including AndroidView, before accepting a swipe.
                val live = Bitmap.createBitmap(host.width, host.height, Bitmap.Config.ARGB_8888)
                host.draw(Canvas(live))
                live.recycle()
                assertTrue(entry.recorded)
                entry.acceptedSwipe(1)
                val frozen = requireNotNull(entry.frozenBitmapForTest())
                assertEquals(120, frozen.width)
                assertEquals(80, frozen.height)
                assertEquals("Compose sheet pixels are captured", SHEET, frozen.getPixel(100, 60))
                assertEquals("AndroidView pixels are captured before detach", NATIVE, frozen.getPixel(40, 32))
                present.value = false
            }
            compose.waitForIdle()
            shadowOf(Looper.getMainLooper()).idle()
            compose.runOnIdle {
                assertFalse("The native graphic must actually be detached", native.isAttachedToWindow)
                val drawable = requireNotNull(exit) { "Authoritative removal must create the exit overlay" }
                // Keep the emitted drawable even if its short animation has already completed.
                drawable.move(0f)
                val bitmap = Bitmap.createBitmap(activity.window.decorView.width,
                    activity.window.decorView.height, Bitmap.Config.ARGB_8888)
                try {
                    drawable.draw(Canvas(bitmap))
                    val x = drawable.visible.left.roundToInt()
                    val y = drawable.visible.top.roundToInt()
                    assertEquals("Compose pixels survive removal", SHEET, bitmap.getPixel(x + 100, y + 60))
                    assertEquals("Detached AndroidView pixels remain in the exit", NATIVE,
                        bitmap.getPixel(x + 40, y + 32))

                    // Sample the emitted production drawable at controlled in-flight positions.
                    // This is a pixel/geometry proof, not a wall-clock or device timing assertion.
                    for (shift in listOf(40, -20)) {
                        bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
                        drawable.move(shift.toFloat())
                        drawable.draw(Canvas(bitmap))
                        assertEquals("The detached native graphic moves with the frozen sheet", NATIVE,
                            bitmap.getPixel(x + 40 + shift, y + 32))
                        assertEquals("The recorded Compose sheet moves by the same amount", SHEET,
                            bitmap.getPixel(x + 100 + shift, y + 60))
                        val vacatedX = if (shift > 0) x + 5 else x + 115
                        assertEquals("The vacated edge must not leave a second frozen sheet",
                            android.graphics.Color.TRANSPARENT, bitmap.getPixel(vacatedX, y + 60))
                    }
                    bitmap.eraseColor(android.graphics.Color.TRANSPARENT)
                    drawable.move(bitmap.width - drawable.visible.left)
                    drawable.draw(Canvas(bitmap))
                    assertEquals("At the off-screen endpoint no source pixels remain",
                        android.graphics.Color.TRANSPARENT, bitmap.getPixel(x + 100, y + 60))
                } finally { bitmap.recycle() }
            }
        } finally {
            trace.close()
            host.disposeComposition()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun listPlacementUsesOneViewportAndRejectsScrollOrReorder() {
        val before = PrototypeListPlacement("controls" to 0,
            linkedMapOf("controls" to 0, "source" to 60, "neighbour" to 150, "other" to 240))
        val after = PrototypeListPlacement("controls" to 0,
            linkedMapOf("controls" to 0, "neighbour" to 60, "other" to 150))
        assertEquals(mapOf("neighbour" to 90, "other" to 90),
            before.shiftsTo(after, setOf("source")))
        assertTrue(before.shiftsTo(after.copy(anchor = "controls" to -20), setOf("source")).isEmpty())
        assertTrue(before.shiftsTo(after.copy(anchor = "neighbour" to 0), setOf("source")).isEmpty())
        val reordered = after.copy(offsets = linkedMapOf("controls" to 0, "other" to 60, "neighbour" to 150))
        assertTrue(before.shiftsTo(reordered, setOf("source")).isEmpty())
        assertTrue(before.shiftsTo(before, setOf("source")).isEmpty())
    }

    private companion object {
        val HALF_BLACK = 0x80000000.toInt()
        val HALF_BLACK_ON_WHITE = 0xff7f7f7f.toInt()
        val SHEET = 0xff2444aa.toInt()
        val NATIVE = 0xff17ba62.toInt()
    }
}
