package de.thonktank.autosecretary.cardbenchmark

import android.content.ComponentName
import android.content.Intent
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.MemoryUsageMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.junit.runners.Parameterized

/** Both renderers use the same seeded owner and the same externally visible harness controls. */
@RunWith(Parameterized::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class TaskCardBenchmark(
    private val scenario: String,
    private val renderer: String,
    @Suppress("unused") private val order: String,
) {
    @get:Rule val benchmark = MacrobenchmarkRule()

    @Before
    fun requireExplicitEmulatorExploration() {
        val arguments = InstrumentationRegistry.getArguments()
        val suppressions = arguments.getString("androidx.benchmark.suppressErrors", "")
            .split(',').map(String::trim).filter(String::isNotEmpty).toSet()
        check(suppressions.isEmpty() || (
            suppressions == setOf("EMULATOR") &&
                arguments.getString("cardBenchmarkEmulatorExploration") == "true"
            )) {
            "Only EMULATOR may be suppressed, with cardBenchmarkEmulatorExploration=true."
        }
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).setOrientationNatural()
    }

    @After
    fun restoreRotation() {
        UiDevice.getInstance(InstrumentationRegistry.getInstrumentation()).unfreezeRotation()
    }

    @Test
    fun coldStartup() = benchmark.measureRepeated(
        packageName = TARGET,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = CompilationMode.Full(),
        startupMode = StartupMode.COLD,
        iterations = ITERATIONS,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait(fixtureIntent())
        awaitExpansion(open = true)
        device.waitForIdle()
    }

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun warmInteraction() = benchmark.measureRepeated(
        packageName = TARGET,
        metrics = listOf(
            FrameTimingMetric(),
            MemoryUsageMetric(
                mode = MemoryUsageMetric.Mode.Max,
                subMetrics = listOf(
                    MemoryUsageMetric.SubMetric.RssAnon,
                    MemoryUsageMetric.SubMetric.RssFile,
                ),
            ),
        ),
        compilationMode = CompilationMode.Full(),
        iterations = ITERATIONS,
        setupBlock = {
            // Reset the in-memory fixture for every iteration, then warm both renderers equally.
            // Startup is outside this measurement; it has its own coldStartup test above.
            killProcess()
            startActivityAndWait(fixtureIntent())
            awaitExpansion(open = true)
            prepareTimerCapabilities()
            toggle(open = false)
            toggle(open = true)
            scrollRoundTrip()
        },
    ) {
        repeat(3) {
            toggle(open = false)
            toggle(open = true)
        }
        if (scenario == "list") {
            toggle(open = false)
            scrollRoundTrip(5)
            toggle(open = true)
        } else repeat(2) { scrollRoundTrip() }

        // Wait for a changed projection, not merely for the click to have been delivered.
        val state = view("card_prototype_state")
        val before = checkNotNull(state.text).also { check(it.isNotBlank()) }
        view("card_prototype_advance").click()
        check(state.wait(Until.textNotEquals(before), TIMEOUT_MS) == true) {
            "Step action did not publish a changed $renderer/$scenario projection"
        }
        awaitExpansion(open = true)
        device.waitForIdle()
    }

    private fun fixtureIntent() = Intent().apply {
        component = ComponentName(TARGET, "de.thonktank.autosecretary.TaskCardComparisonActivity")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        putExtra("renderer", renderer)
        putExtra("scenario", scenario)
    }

    private fun MacrobenchmarkScope.awaitExpansion(open: Boolean) {
        val expected = "card-prototype:$renderer:$scenario:${if (open) "open" else "closed"}"
        check(device.wait(Until.hasObject(By.res(TARGET, "card_prototype_state").desc(expected)),
            TIMEOUT_MS) == true) { "Ready state not reached: $expected" }
    }

    private fun MacrobenchmarkScope.toggle(open: Boolean) {
        view("card_prototype_toggle").click()
        awaitExpansion(open)
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.prepareTimerCapabilities() {
        val before = view("card_prototype_state").text
        // The training fixture records set one via the genuine use case, which now persists REST.
        // Clear it via the same action as the real UI, before either renderer is measured.
        if (scenario == "training") {
            awaitTimer("rest-blocked")
            view("card_prototype_timer_probe").click()
            awaitTimer("idle")
            awaitExpansion(open = true)
            check(view("card_prototype_state").text == before) {
                "Skipping the seeded rest changed the committed task/step projection"
            }
        }
        view("card_prototype_timer_probe").click()
        // The isolated foreground scheduler deliberately has no exact alarm capability. Acknowledge
        // the genuine permission notice before measurement, then return to the original fixture.
        val continueButton = checkNotNull(
            device.wait(Until.findObject(By.res("android", "button2")), TIMEOUT_MS),
        ) { "The real timer capability notice did not appear during warmup" }
        continueButton.click()
        awaitTimer("running")
        view("card_prototype_timer_probe").click()
        awaitTimer("idle")
        awaitExpansion(open = true)
        check(view("card_prototype_state").text == before) {
            "Timer warmup changed the fixture's committed task/step projection"
        }
    }

    private fun MacrobenchmarkScope.awaitTimer(state: String) {
        check(device.wait(Until.hasObject(By.res(TARGET, "card_prototype_timer_probe")
            .desc("card-prototype-timer:$state")), TIMEOUT_MS) == true) {
            "Timer probe did not reach $state"
        }
    }

    private fun MacrobenchmarkScope.scrollRoundTrip(pages: Int = 1) {
        val bounds = view(if (scenario == "list" && renderer == "compose")
            "card_prototype_surface" else "card_prototype_scroll").visibleBounds
        check(bounds.width() > 0 && bounds.height() > 0) { "Card viewport is not visible" }
        val top = bounds.top + bounds.height() / 4
        val bottom = bounds.bottom - bounds.height() / 4
        // Fixed gestures also run on short cards; the stress fixture actually scrolls.
        repeat(pages) { check(device.swipe(bounds.centerX(), bottom, bounds.centerX(), top, 32)) }
        device.waitForIdle()
        repeat(pages) { check(device.swipe(bounds.centerX(), top, bounds.centerX(), bottom, 32)) }
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.view(id: String): UiObject2 = checkNotNull(
        device.wait(Until.findObject(By.res(TARGET, id)), TIMEOUT_MS),
    ) { "Missing harness control $id for $renderer/$scenario" }

    companion object {
        private const val TARGET = "de.thonktank.autosecretary.benchmark"
        private const val ITERATIONS = 5
        private const val TIMEOUT_MS = 10_000L

        @JvmStatic
        @Parameterized.Parameters(name = "scenario={0},renderer={1},order={2}")
        fun cases(): List<Array<Any>> {
            val arguments = InstrumentationRegistry.getArguments()
            val order = arguments.getString("rendererOrder", "native-first")
            val renderers = when (order) {
                "native-first" -> listOf("native", "compose")
                "compose-first" -> listOf("compose", "native")
                else -> error("Unknown rendererOrder: $order")
            }
            val cases = listOf("training", "routine", "stress", "list")
            val selected = arguments.getString("cardBenchmarkScenario")
            require(selected == null || selected in cases) { "Unknown scenario: $selected" }
            return (if (selected == null) cases else listOf(selected)).flatMap { scenario ->
                renderers.map { renderer -> arrayOf<Any>(scenario, renderer, checkNotNull(order)) }
            }
        }
    }
}
