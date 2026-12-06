package de.thonktank.autosecretary.ui.today.compose

import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import de.thonktank.autosecretary.TaskCardComparisonActivity
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/** Compares real hardware pixels, including API26's text and GraphicsLayer rendering paths. */
object PrototypeRecordingPixelProbe {
    fun verify(instrumentation: Instrumentation) {
        ActivityScenario.launch<TaskCardComparisonActivity>(
            Intent(instrumentation.targetContext, TaskCardComparisonActivity::class.java)
                .putExtra("renderer", "native").putExtra("scenario", "training"),
        ).use { scenario ->
            val drawn = CountDownLatch(1)
            lateinit var host: ComposeView
            lateinit var parent: ViewGroup
            scenario.onActivity { activity ->
                parent = activity.findViewById(android.R.id.content)
                host = ComposeView(activity).apply {
                    setContent {
                        // Integer physical pixels avoid changing glyph subpixel phase per column.
                        CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
                            val owner = rememberPrototypeRemovalAnimations("hardware-alpha",
                                listOf("single", "task", "row"))
                            val single = rememberPrototypeRemovalEntry(owner, "single")
                            val task = rememberPrototypeRemovalEntry(owner, "task")
                            val row = rememberPrototypeRemovalEntry(owner, "row")
                            Row(Modifier.size(240.dp, 120.dp).background(Color.White)
                                .onGloballyPositioned {
                                    // Wait for this layout and a complete subsequent hardware frame.
                                    postOnAnimation { postOnAnimation { drawn.countDown() } }
                                }) {
                                Sample(Modifier)
                                Sample(Modifier.recordForRemoval(single))
                                Box(Modifier.size(80.dp, 120.dp).recordForRemoval(task)) {
                                    Sample(Modifier.recordForRemoval(row))
                                }
                            }
                        }
                    }
                }
                parent.addView(host, FrameLayout.LayoutParams(240, 120, Gravity.CENTER))
            }
            try {
                assertTrue("The recording fixture reaches a rendered frame", drawn.await(5, TimeUnit.SECONDS))
                val origin = IntArray(2)
                scenario.onActivity {
                    assertTrue("This comparison must use the actual hardware window", host.isHardwareAccelerated)
                    assertEquals(240, host.width)
                    assertEquals(120, host.height)
                    host.getLocationOnScreen(origin)
                }
                val screen = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
                try {
                    assertEquals("Alpha128 black on white is drawn once", 0xff7f7f7f.toInt(),
                        screen.getPixel(origin[0] + 20, origin[1] + 12))
                    assertTextIsVisible(screen, origin, 36, "Plain text")
                    assertTextIsVisible(screen, origin, 72, "Text with its halo")
                    assertSamePixels(screen, origin, 80, "One recording layer")
                    assertSamePixels(screen, origin, 160, "Nested task and row layers")
                } finally { screen.recycle() }
            } finally {
                scenario.onActivity { host.disposeComposition(); parent.removeView(host) }
            }
        }
    }

    @Composable
    private fun Sample(recording: Modifier) {
        Box(Modifier.size(80.dp, 120.dp).then(recording)) {
            Box(Modifier.size(40.dp, 24.dp).background(Color(0x80000000)))
            BasicText("Rudern", Modifier.offset(y = 36.dp), style = TextStyle(
                color = Color.Black, fontSize = 15.sp, fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal,
            ))
            BasicText("Rudern", Modifier.offset(y = 72.dp), style = TextStyle(
                color = Color.Black, fontSize = 15.sp, fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Normal, shadow = Shadow(Color.White, Offset.Zero, 3f),
            ))
        }
    }

    private fun assertSamePixels(screen: Bitmap, origin: IntArray, offset: Int, label: String) {
        for (y in 0 until 120) for (x in 0 until 80) {
            assertEquals("$label must preserve live alpha and text at ($x,$y)",
                screen.getPixel(origin[0] + x, origin[1] + y),
                screen.getPixel(origin[0] + offset + x, origin[1] + y))
        }
    }

    private fun assertTextIsVisible(screen: Bitmap, origin: IntArray, top: Int, label: String) {
        var inkPixels = 0
        for (y in top until top + 24) for (x in 0 until 60) {
            if (android.graphics.Color.red(screen.getPixel(origin[0] + x, origin[1] + y)) < 128) inkPixels++
        }
        assertTrue("$label must actually be rendered before comparing layers", inkPixels > 20)
    }
}
