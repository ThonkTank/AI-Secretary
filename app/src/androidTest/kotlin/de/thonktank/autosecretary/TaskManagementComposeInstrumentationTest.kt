package de.thonktank.autosecretary

import android.view.ViewConfiguration
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeHostView.ViewportSnapshot
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.uiautomator.By
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.presentation.management.TaskManagementComposeFixture
import de.thonktank.autosecretary.presentation.management.TaskManagementUiState
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TaskManagementComposeInstrumentationTest {
    @get:Rule
    val activityRule = ActivityScenarioRule(TaskManagementComposeHarnessActivity::class.java)
    private val ui by lazy { NativeScreen(activityRule.scenario) }
    private val list = By.res("all-tasks:list")
    private val search = By.res("all-tasks:search")

    @Test
    fun searchFilterAndModeActionsReturnThroughTheAuthoritativeState() {
        ui.replaceText(search, "Statistik")
        ui.await("title search") { it.state.query == "Statistik" }
        ui.find(By.text("Abgabe Statistik-Übung"), list)
        ui.gone(By.text("Morgenroutine"))

        ui.replaceText(search, "")
        ui.click(By.res("all-tasks:filters-button"))
        ui.find(By.res("all-tasks:filter-sheet"))
        ui.click(By.res("all-tasks:filter:slot:EVENING"))
        ui.await("evening filter") { it.state.slots == setOf(TaskSlot.EVENING) }
        ui.click(By.res("all-tasks:filter-sheet:done"))
        ui.gone(By.text("Bett machen"))

        ui.click(By.res("all-tasks:mode"))
        ui.await("sort mode") { it.state.mode == TaskManagementUiState.Mode.SORT }
        ui.find(By.text("Fertig"))
        activityRule.scenario.recreate()
        ui.find(By.text("Fertig"))
        assertEquals(TaskManagementUiState.Mode.SORT, ui.read { it.state.mode })
    }

    @Test
    fun weekdaySelectionSurvivesSortRecreationButDoesNotFilterNormalCards() {
        val normalKeys = ui.read { it.state.tasks.map { row -> row.cardKey } }
        ui.click(By.res("all-tasks:mode"))
        ui.await("sort mode") { it.state.mode == TaskManagementUiState.Mode.SORT }
        ui.click(By.res("all-tasks:filters-button"))
        ui.click(By.res("all-tasks:filter:weekday:2"))
        ui.await("Tuesday") { it.state.weekday == 2 }
        ui.click(By.res("all-tasks:filter-sheet:done"))
        activityRule.scenario.recreate()
        assertEquals(2, ui.read { it.state.weekday })
        ui.click(By.res("all-tasks:mode"))
        ui.await("list mode") { it.state.mode == TaskManagementUiState.Mode.LIST }
        assertEquals(0, ui.read { it.state.weekday })
        assertEquals(normalKeys, ui.read { it.state.tasks.map { row -> row.cardKey } })
        activityRule.scenario.recreate()
        assertEquals(normalKeys, ui.read { it.state.tasks.map { row -> row.cardKey } })
    }

    @Test
    fun emptySearchFilterAndStatusRemainDistinctAndRecoverable() {
        ui.replaceText(search, "Aufgabenblatt")
        ui.await("step search") { it.state.query == "Aufgabenblatt" }
        ui.find(By.text("Abgabe Statistik-Übung"), list)
        // The query itself is already visible in the search field. Wait for the matching step.
        ui.find(By.text("Aufgabenblatt lesen"))

        ui.replaceText(search, "nicht vorhanden")
        ui.await("empty search") { it.state.query == "nicht vorhanden" }
        message("SEARCH", R.string.all_empty_search_title, R.string.all_empty_search_subtitle)
        ui.find(By.res("all-tasks:filters-button"))
        ui.replaceText(search, "")
        ui.await("reset search") { it.state.query.isEmpty() }
        ui.find(By.text("Morgenroutine"), list)

        ui.click(By.res("all-tasks:filters-button"))
        ui.click(By.res("all-tasks:filter:slot:LATER"))
        ui.await("later filter") { it.state.slots == setOf(TaskSlot.LATER) }
        ui.click(By.res("all-tasks:filter-sheet:done"))
        message("FILTERS", R.string.all_empty_filter_title, R.string.all_empty_filter_subtitle)
        ui.click(By.res("all-tasks:filters-button"))
        ui.click(By.res("all-tasks:filter:slot:LATER"))
        ui.await("reset slot filter") { it.state.slots.isEmpty() }
        ui.click(By.res("all-tasks:filter-sheet:done"))
        ui.find(By.text("Morgenroutine"), list)

        ui.onActivity {
            it.render(TaskManagementComposeFixture.state(false).withStatus(TaskListFilter.Status.ARCHIVED))
        }
        message("STATUS", R.string.all_empty_status_title, R.string.all_empty_status_subtitle)
        ui.find(By.res("all-tasks:filters-button"))
        ui.onActivity { it.render(TaskManagementComposeFixture.state()) }
        ui.find(By.text("Morgenroutine"), list)
    }

    @Test
    fun expansionAndFiltersSurviveActivityRecreation() {
        ui.click(By.desc("Schritte anzeigen"), list)
        ui.await("expanded card") { it.state.expandedCardKeys.isNotEmpty() }
        val expanded = ui.read { it.state.expandedCardKeys.single() }
        ui.replaceText(search, "Routine")
        ui.await("routine search") { it.state.query == "Routine" }
        activityRule.scenario.recreate()

        ui.find(By.text("Morgenroutine"), list)
        assertEquals("Routine", ui.read { it.state.query })
        assertTrue(ui.read { it.state.expandedCardKeys.contains(expanded) })
        assertEquals(2, ui.device.findObjects(By.text("Morgenroutine")).size)
    }

    @Test
    fun lazyListVirtualizesADeepCatalogAndKeepsStableRowsAddressable() {
        ui.onActivity { it.render(TaskManagementComposeFixture.longState(200)) }
        ui.find(By.text("Aufgabe 0"), list)
        ui.gone(By.text("Aufgabe 199"))

        ui.scrollListTo("all-tasks:list", By.text("Aufgabe 199"))
        ui.gone(By.text("Aufgabe 0"))
    }

    @Test
    fun compactDragPresentationKeepsStableDropMappingWithoutPermanentTargetRows() {
        val expanded = expandedFixture()
        ui.onActivity {
            it.render(expanded)
            it.taskManagement.setDragSourceForTest("step:morning|MORNING:morning-step-0")
        }
        ui.find(By.res("all-tasks:row:step:morning|MORNING:morning-step-0"), list)
        ui.gone(By.text("Schritt hier einfügen"))
        ui.onActivity {
            assertTrue(it.taskManagement.dispatchDropForTest(
                "step:morning|MORNING:morning-step-0", "STEP_TARGET:bed|MORNING:end"))
            assertEquals("step:morning-step-0:bed:null", it.lastMove)
        }
    }

    @Test
    fun longPressPointerDragUsesTheSameStableDropBoundary() {
        ui.onActivity { it.render(expandedFixture()) }
        val source = "all-tasks:row:step:morning|MORNING:morning-step-0"
        val target = "all-tasks:row:step:morning|MORNING:morning-step-1"
        ui.find(By.res(target), list)
        val start = ui.find(By.res(source), list).visibleBounds
        val end = ui.find(By.res(target)).visibleBounds
        PresentationTrace.clear()
        ui.pointer(start.exactCenterX(), start.exactCenterY(),
            destination = { end.exactCenterX() to end.exactCenterY() },
            holdMillis = longPressDurationMillis(), moveMillis = 300,
            afterHold = {
                ui.await("drag started") { PresentationTrace.describe().contains("all-tasks-drag/start") }
                assertFalse(ui.device.hasObject(By.text("Schritt hier einfügen")))
            })
        ui.await("drop emitted") { it.lastMove != null }
        val trace = PresentationTrace.describe()
        assertTrue(trace, trace.contains("all-tasks-drag/start"))
        assertTrue(trace, trace.contains("all-tasks-drag/drop"))
        assertEquals("swap:morning-step-0:morning-step-1", ui.read { it.lastMove })
    }

    @Test
    fun activeLongPressDragScrollsAtTheLazyListEdgeAndStopsAfterRelease() {
        ui.onActivity { it.render(TaskManagementComposeFixture.longDragState(60)) }
        val start = ui.find(By.res("all-tasks:row:step:drag-source|MORNING:drag-source-step-0"), list).visibleBounds
        val bounds = ui.find(list).visibleBounds
        val edgeY = ui.read { activity ->
            val decor = activity.window.decorView
            val density = activity.resources.displayMetrics.density
            val origin = IntArray(2)
            decor.getLocationOnScreen(origin)
            val insets = ViewCompat.getRootWindowInsets(decor)?.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.systemGestures())
            // Remain in the scroll edge, but avoid the OS navigation/gesture strip.
            minOf(bounds.bottom - 8f * density,
                origin[1] + decor.height - (insets?.bottom ?: 0) - 8f * density)
        }
        assertTrue("The held pointer must move downward inside the list", edgeY > start.exactCenterY())
        var before = ui.read { it.taskManagement.viewportForTest() }
        fun advanced(position: ViewportSnapshot): Boolean =
            position.firstIndex > before.firstIndex ||
                (position.firstIndex == before.firstIndex && position.offset > before.offset + 4)
        PresentationTrace.clear()
        ui.pointer(start.exactCenterX(), start.exactCenterY(),
            destination = { start.exactCenterX() to edgeY },
            holdMillis = longPressDurationMillis(), moveMillis = 200,
            afterHold = {
                ui.await("management long press acquired the drag") {
                    PresentationTrace.describe().contains("all-tasks-drag/start")
                }
                before = ui.read { it.taskManagement.viewportForTest() }
            },
            afterMove = {
                // A pointer is still held; prove actual scroll progress before drop.
                // Accessibility bounds can lag behind Compose's measured list position.
                ui.await("held pointer moves real LazyList from $before") {
                    advanced(it.taskManagement.viewportForTest())
                }
                val during = ui.read { it.taskManagement.viewportForTest() }
                assertTrue("Real viewport did not advance: $before -> $during", advanced(during))
                val trace = PresentationTrace.describe()
                assertTrue(trace, trace.contains("all-tasks-drag/edge direction=1"))
            })
        ui.await("edge auto-scroll stopped after release") {
            val lastEdge = PresentationTrace.snapshot().lastOrNull { event ->
                event.owner == "all-tasks-drag" && event.kind == "edge"
            }
            lastEdge?.detail == "direction=0" && !it.taskManagement.viewportForTest().scrolling
        }
        val trace = PresentationTrace.describe()
        assertTrue(trace, trace.contains("all-tasks-drag/start"))
        assertTrue(trace, trace.contains("all-tasks-drag/edge direction=1"))
        assertTrue(trace, trace.contains("all-tasks-drag/drop"))
    }

    @Test
    fun accessibilityExposesOnlyValidOrganizationActions() {
        ui.onActivity { it.render(TaskManagementComposeFixture.state().toggleExpanded(
            TaskListCatalog.cardKey("morning", TaskSlot.MORNING))) }
        val row = "all-tasks:row:step:morning|MORNING:morning-step-0"
        ui.find(By.res(row), list)
        val labels = ui.actionLabels(row)
        assertFalse(labels.contains("Schritt nach oben verschieben"))
        assertTrue(labels.contains("Schritt nach unten verschieben"))
        assertTrue(labels.contains("Schritt zur nächsten Aufgabe verschieben"))
        ui.customAction(row, "Schritt nach unten verschieben")
        assertEquals("step:morning-step-0:morning:morning-step-2", ui.read { it.lastMove })
        ui.customAction(row, "Schritt zum Tauschen auswählen")
        ui.find(By.descContains("Schritt zum Tauschen ausgewählt."), list)
        ui.click(By.res("all-tasks:filters-button"))
        ui.find(By.res("all-tasks:filter-sheet"))
        activityRule.scenario.recreate()
        ui.find(list)
        ui.gone(By.res("all-tasks:filter-sheet"))
        ui.gone(By.descContains("Schritt zum Tauschen ausgewählt."))
        val restored = "all-tasks:row:step:morning|MORNING:morning-step-1"
        ui.find(By.res(restored), list)
        assertFalse(ui.actionLabels(restored).contains("Mit ausgewähltem Schritt tauschen"))
    }

    @Test
    fun directEditActionOpensTheExistingTaskEditorBoundary() {
        ui.click(By.res("all-tasks:edit:morning|MORNING"), list)
        ui.await("direct edit") { it.lastMove == "edit-task:morning" }
    }

    private fun expandedFixture() = TaskManagementComposeFixture.state()
        .toggleExpanded(TaskListCatalog.cardKey("morning", TaskSlot.MORNING))
        .toggleExpanded(TaskListCatalog.cardKey("bed", TaskSlot.MORNING))

    private fun message(reason: String, title: Int, subtitle: Int) {
        // An empty list has one visible row, not a scrollable search space.
        ui.find(By.res("all-tasks:row:empty:$reason"))
        ui.find(By.text(ui.read { it.getString(title) }))
        ui.find(By.text(ui.read { it.getString(subtitle) }))
    }

    private fun longPressDurationMillis(): Long =
        ViewConfiguration.getLongPressTimeout().toLong() + 150L
}
