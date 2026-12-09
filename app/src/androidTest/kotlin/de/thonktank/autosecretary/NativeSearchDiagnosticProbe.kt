package de.thonktank.autosecretary

import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.uiautomator.By
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runners.MethodSorters

/** Temporary intentionally red transport probe for #501. Never merge this probe. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class NativeSearchDiagnosticProbe {
    @get:Rule
    val activityRule = ActivityScenarioRule(TaskManagementComposeHarnessActivity::class.java)
    private val ui by lazy { NativeScreen(activityRule.scenario) }
    private val search = By.res("all-tasks:search")

    @Test
    fun aMissingElementOnMarkedScreen() {
        ui.replaceText(search, "probe-before-failure-501")
        ui.await("marked failure screen") { it.state.query == "probe-before-failure-501" }
        ui.find(By.text("probe-before-failure-501"))
        // Deliberately absent, so the real search assertion must fail.
        ui.find(By.res("probe:absent:501"))
    }

    @Test
    fun bDifferentScreenAfterFailure() {
        ui.replaceText(search, "probe-after-failure-501")
        ui.await("different subsequent screen") { it.state.query == "probe-after-failure-501" }
        ui.find(By.text("probe-after-failure-501"))
    }
    @Test
    fun cUnavailableSnapshotPreservesSearchAssertion() {
        val original = "Native element not reachable: synthetic fallback"
        val missing = nativeSearchFailure(original, "fallback probe") { null }
        assertEquals(original, missing.message!!.lineSequence().first())
        assertTrue(missing.message!!.contains("Active accessibility root unavailable."))
        val failed = nativeSearchFailure(original, "fallback probe") {
            throw IllegalStateException("synthetic capture failure")
        }
        assertEquals(original, failed.message!!.lineSequence().first())
        assertTrue(failed.message!!.contains("Snapshot unavailable or incomplete: IllegalStateException"))
    }
}
