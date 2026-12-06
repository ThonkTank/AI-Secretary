package de.thonktank.autosecretary.ui.leaf

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.ui.today.SetBarsView
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.time.LocalTime

/** Real Compose placement verifies the bridge at the existing native renderer boundary. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w320dp-h700dp-mdpi")
class ComposeGrainBridgeRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()
    private var activity: ActivityController<ComponentActivity>? = null
    private var composition: ComposeView? = null
    private val light = DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT)

    @After fun close() {
        composition?.disposeComposition()
        activity?.pause()?.stop()?.destroy()
        shadowOf(Looper.getMainLooper()).idle()
        WoodGrainRenderPipeline.awaitIdleForTest()
    }

    @Test fun masksOnlyVisibleNonblankTextLinesInFinalCardCoordinates() {
        mount {
            ComposeGrainSurface(light, true, Modifier.size(240.dp, 160.dp)) {
                val mask = textMask("note")
                Column(Modifier.offset(x = 12.dp, y = 16.dp)) {
                    BasicText("Kurz\n\nLängerer Name", Modifier.width(210.dp).then(mask.modifier),
                        style = TextStyle(fontSize = 16.sp), onTextLayout = mask.onTextLayout)
                }
            }
        }
        val result = geometry()
        assertEquals(2, result.masks.size)
        assertTrue(result.masks.all { it.left >= 12f && it.top >= 16f && it.right < 222f })
        assertTrue(result.masks[0].right < result.masks[1].right)
        assertTrue("The blank line must remain unmasked", result.masks[0].bottom < result.masks[1].top)
        assertEquals(236, result.width)
    }

    @Test fun clippedSourcesDisappearAndReturnAndDisposedRowsLeaveNoGrain() {
        val viewportHeight = mutableStateOf(48)
        val showRow = mutableStateOf(true)
        mount {
            ComposeGrainSurface(light, true, Modifier.size(240.dp, 180.dp)) {
                Box(Modifier.width(200.dp).height(viewportHeight.value.dp).clipToBounds()) {
                    if (showRow.value) {
                        Box(Modifier.offset(y = 70.dp).size(28.dp)
                            .then(anchorModifier("reward", 3, 26f, 26f)))
                        val mask = textMask("later-note")
                        BasicText("Folgeschritt", Modifier.offset(y = 70.dp).then(mask.modifier),
                            style = TextStyle(fontSize = 16.sp), onTextLayout = mask.onTextLayout)
                    }
                }
            }
        }
        assertTrue(geometry().anchors.isEmpty())
        assertTrue(geometry().masks.isEmpty())
        compose.runOnIdle { viewportHeight.value = 120 }
        assertEquals(1, geometry().anchors.size)
        assertEquals(1, geometry().masks.size)
        assertEquals(26f, geometry().anchors.single().bounds.let { it.right - it.left }, .01f)
        compose.runOnIdle { viewportHeight.value = 48 }
        assertTrue(geometry().anchors.isEmpty())
        assertTrue(geometry().masks.isEmpty())
        compose.runOnIdle { viewportHeight.value = 120; showRow.value = false }
        assertTrue(geometry().anchors.isEmpty())
        assertTrue(geometry().masks.isEmpty())
    }

    @Test fun expandedPaperInsetAndResizeUseTheFinalNativeGrainSize() {
        val width = mutableStateOf(240)
        val expanded = mutableStateOf(true)
        mount {
            ComposeGrainSurface(light, expanded.value, Modifier.size(width.value.dp, 160.dp)) {
                Box(Modifier.size(48.dp).then(anchorModifier("header", 4)))
            }
        }
        assertEquals(236, geometry().width)
        assertEquals(155, geometry().height)
        compose.runOnIdle { width.value = 280 }
        assertEquals(276, geometry().width)
        assertEquals(1, geometry().anchors.size)
        val builds = WoodGrainRenderPipeline.buildCountForTest()
        compose.runOnIdle { expanded.value = false }
        settle()
        val bridge = requireNotNull(findBridge(requireNotNull(composition)))
        assertNull(bridge.lastGeometry)
        assertEquals(View.INVISIBLE, bridge.getChildAt(0).visibility)
        assertEquals(280, bridge.getChildAt(0).width)
        assertEquals(160, bridge.getChildAt(0).height)
        assertEquals("Collapsed cards must not build contours", builds,
            WoodGrainRenderPipeline.buildCountForTest())
        compose.runOnIdle { expanded.value = true }
        assertEquals(276, geometry().width)
        assertEquals(155, geometry().height)
        assertEquals(View.VISIBLE, bridge.getChildAt(0).visibility)
    }

    @Test fun clippedNativeGraphicBoundsMaskOnlyTheVisibleViewportAndLeaveOnDisposal() {
        val y = mutableStateOf(40)
        val show = mutableStateOf(true)
        mount {
            ComposeGrainSurface(light, true, Modifier.size(240.dp, 160.dp)) {
                if (show.value) Box(Modifier.offset(x = 30.dp, y = y.value.dp)
                    .size(70.dp, 44.dp).clipToBounds().then(boundsMaskModifier("native-sets"))
                    .horizontalScroll(rememberScrollState())) {
                    AndroidView(factory = { SetBarsView(it).apply {
                        bind("sets", 8, listOf(12, 10), -1, light) { }
                    } }, modifier = Modifier.width(232.dp).height(44.dp))
                }
            }
        }
        assertEquals(GrainBounds(30f, 40f, 100f, 84f), geometry().masks.single())
        compose.runOnIdle { y.value = 140 }
        assertEquals("The lower paper edge clips the specialty-graphic viewport too",
            GrainBounds(30f, 140f, 100f, 155f), geometry().masks.single())
        compose.runOnIdle { y.value = 170 }
        assertTrue(geometry().masks.isEmpty())
        compose.runOnIdle { y.value = 40; show.value = false }
        assertTrue(geometry().masks.isEmpty())
    }

    @Test fun tickAndTextMaskChangesDoNotRebuildUnchangedContourGeometry() {
        val tick = mutableStateOf(10)
        val night = mutableStateOf(false)
        mount {
            ComposeGrainSurface(if (night.value) DayPalette.at(LocalTime.NOON, DayPalette.Mode.DARK)
                else light, true, Modifier.size(240.dp, 160.dp)) {
                Box(Modifier.size(48.dp).then(anchorModifier("header", 4)))
                val mask = textMask("timer")
                BasicText("${tick.value} Sek.", Modifier.offset(x = 70.dp, y = 10.dp).then(mask.modifier),
                    style = TextStyle(fontSize = 16.sp), onTextLayout = mask.onTextLayout)
            }
        }
        val initial = geometry()
        val builds = WoodGrainRenderPipeline.buildCountForTest()
        compose.runOnIdle { tick.value = 9 }
        val updated = geometry()
        assertEquals(initial.anchors, updated.anchors)
        assertNotEquals("The narrower text must update its actual mask", initial.masks, updated.masks)
        assertEquals(builds, WoodGrainRenderPipeline.buildCountForTest())
        compose.runOnIdle { night.value = true }
        geometry()
        assertEquals("Changing ink does not change the contours", builds,
            WoodGrainRenderPipeline.buildCountForTest())
    }

    private fun mount(content: @Composable () -> Unit) {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val host = requireNotNull(activity).get()
        // The activity gives its root exact screen constraints. A neutral Box relaxes child
        // minimums so each fixture's 240 x 160 dp surface really owns that geometry.
        composition = ComposeView(host).apply { setContent { Box { content() } } }
        host.setContentView(composition)
        settle()
    }

    private fun geometry(): ResolvedComposeGrain {
        settle()
        val bridge = findBridge(requireNotNull(composition))
        assertNotNull("The card must mount the existing graphics bridge", bridge)
        return requireNotNull(bridge?.lastGeometry)
    }

    private fun settle() {
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        WoodGrainRenderPipeline.awaitIdleForTest()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun findBridge(view: View): ComposeGrainBridgeView? {
        if (view is ComposeGrainBridgeView) return view
        if (view is ViewGroup) for (index in 0 until view.childCount) {
            findBridge(view.getChildAt(index))?.let { return it }
        }
        return null
    }
}
