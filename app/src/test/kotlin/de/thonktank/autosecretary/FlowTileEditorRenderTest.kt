package de.thonktank.autosecretary

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ApplicationProvider
import androidx.lifecycle.SavedStateHandle
import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import de.thonktank.autosecretary.presentation.editor.FlowTileEditorScreen
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import java.time.LocalTime

/** Reviewed compact Android references derived from the approved tile-only interaction contract. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h1000dp-mdpi")
class FlowTileEditorGoldenRobolectricTest {
    @Test fun sharedStackShowsBothPrerequisites() {
        render("stack-shared-320", 1f, false, false)
    }

    @Test fun independentStackExtendsItsNeighbour() {
        render("stack-independent-320", 1f, false, true)
    }
    @Test fun compactAndLargeStepDialogsRenderWithTheDirectCheckbox() {
        var failure: AssertionError? = null
        listOf(Triple("step-320", 1f, true), Triple("step-320-large", 1.6f, true),
            Triple("tiles-320", 1f, false)).forEach { (name, scale, form) ->
            try { render(name, scale, form) } catch (error: AssertionError) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
    }

    private fun render(name: String, scale: Float, form: Boolean, narrow: Boolean? = null) {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val originalConfig = android.content.res.Configuration(activity.resources.configuration)
        val originalMetrics = android.util.DisplayMetrics().apply { setTo(activity.resources.displayMetrics) }
        var composition: ComposeView? = null
        try {
            val config = android.content.res.Configuration(activity.resources.configuration)
            config.fontScale = scale
            @Suppress("DEPRECATION")
            activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
            var draft = FlowEditorDraft.empty().rename("Wäsche")
            listOf("Buntwäsche", "Weißwäsche", "Decken", "Kissen", "Bezüge").forEach {
                draft = draft.addStep(it, FlowDelayPolicy.rememberLast(7_200_000L))
            }
            listOf("Trockner", "Falten", "Wegräumen").forEach {
                draft = draft.addStep(it, FlowDelayPolicy.fixed(if (it == "Trockner") 86_400_000L else 0L))
            }
            val ids = draft.steps.map { it.id }
            val graph = draft.graph.join(ids.take(5), ids[5]).join(listOf(ids[5]), ids[6]).join(listOf(ids[6]), ids[7])
            draft = draft.withGraph(graph)
            if (narrow != null) {
                draft = FlowEditorDraft.empty().rename("Abendessen")
                listOf("Vorbereiten", "Gemüse schneiden", "Anrichten", "Reis kochen").forEach {
                    draft = draft.appendStep(it, FlowDelayPolicy.fixed(0))
                }
                val keys = draft.graph.stepIds
                var stack = draft.graph.place(keys[3], keys[1],
                    de.thonktank.autosecretary.domain.model.FlowTileGraph.Placement.RIGHT, false)
                if (narrow) stack = stack.after(keys[2], listOf(keys[1]))
                draft = draft.withGraph(stack)
            }
            val vm = FlowEditorViewModel(ApplicationProvider.getApplicationContext(), draft, SavedStateHandle())
            if (form) vm.openStep(ids.first())
            val snapshot = vm.state.value
            val palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT)
            val root = ComposeView(activity).apply {
                setContent { FlowTileEditorScreen(snapshot, palette, vm, {}, {}) }
            }
            composition = root
            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            root.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 320, 1000)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val bitmap = Bitmap.createBitmap(320, 1000, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                root.draw(canvas)
                if (form) {
                    // Compose Dialog is a separate Android window; include that window in the
                    // reference, otherwise a modal regression would only snapshot its backdrop.
                    val dialog = requireNotNull(ShadowDialog.getLatestDialog()).window!!.decorView
                    dialog.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST))
                    dialog.layout(0, 0, dialog.measuredWidth, dialog.measuredHeight)
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
                    canvas.drawColor(0x52000000, android.graphics.PorterDuff.Mode.SRC_OVER)
                    canvas.save()
                    canvas.translate(0f, (1000 - dialog.height) / 2f)
                    dialog.draw(canvas)
                    canvas.restore()
                }
                val file = File("build/reports/flow-tiles", "$name.png")
                requireNotNull(file.parentFile).mkdirs()
                file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                assertTrue(file.length() > 1000)
                GoldenAssertions.compare(FlowTileEditorGoldenRobolectricTest::class.java,
                    "/golden/flow-tiles/$name.png", File("src/test/resources/golden/flow-tiles", "$name.png"),
                    File("build/reports/goldens/flow-tiles", name), bitmap, 0, 0.0, "UPDATE_FLOW_TILE_GOLDENS")
            } finally { bitmap.recycle() }
        } finally {
            composition?.disposeComposition()
            @Suppress("DEPRECATION")
            activity.resources.updateConfiguration(originalConfig, originalMetrics)
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
