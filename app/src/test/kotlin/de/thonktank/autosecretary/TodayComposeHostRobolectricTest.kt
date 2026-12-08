package de.thonktank.autosecretary

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import de.thonktank.autosecretary.domain.model.*
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import de.thonktank.autosecretary.presentation.today.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime
import java.util.function.BiConsumer
import java.util.function.Consumer

/** Real host and shared card, without a second UI state owner or a database fixture. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w412dp-h892dp-mdpi")
class TodayComposeHostRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val palette = DayPalette.at(LocalTime.of(9, 40), DayPalette.Mode.LIGHT)
    private val anchors = RewardAnchorRegistry()
    private val actions = mutableListOf<TodayAction>()
    private val visibleProperty = "robolectric.areWindowsMarkedVisible"
    private var previousVisibility: String? = null

    @Before fun makeWindowsVisible() {
        previousVisibility = System.getProperty(visibleProperty)
        System.setProperty(visibleProperty, "true")
    }

    @After fun restoreWindowVisibility() {
        if (previousVisibility == null) System.clearProperty(visibleProperty)
        else System.setProperty(visibleProperty, previousVisibility!!)
    }

    @Test fun lazyCatalogReachesTheLastOf1200RowsAndRestoresItsOwnScope() {
        val date = LocalDate.of(2026, 12, 8)
        val placements = (0 until 1200).map { index ->
            val definition = TaskDefinition.basic("Aufgabe $index", TaskSlot.MORNING,
                Recurrence.DAILY, 1, 0, emptyList())
            val task = Task.create(TaskId.of("task-$index"), definition, date.plusDays(1), index.toLong())
            object : TaskListCatalog.Placement(task, TaskSlot.MORNING) {}
        }
        val catalog = TaskListCatalog(TaskListFilter.defaults(), false, placements)
        val empty = TodayUiModel.empty()
        withHost { host ->
            bind(host, empty, catalog, all = true)
            row("template:task-0|MORNING").assertIsDisplayed()
            row("template:task-1199|MORNING").assertDoesNotExist()
            // Index 0 is the existing controls; the last template is item 1200.
            compose.onNodeWithTag("today:list").performScrollToIndex(1200)
            row("template:task-1199|MORNING").assertIsDisplayed()
            row("template:task-0|MORNING").assertDoesNotExist()

            bind(host, empty, catalog, all = false)
            compose.onNodeWithText(host.context.getString(R.string.today_no_open_work)).assertIsDisplayed()
            row("template:task-1199|MORNING").assertDoesNotExist()

            bind(host, empty, catalog, all = true)
            row("template:task-1199|MORNING").assertIsDisplayed()
            row("template:task-0|MORNING").assertDoesNotExist()

            // Leaving the task list for another destination disposes its transient UI,
            // not the saved scroll anchor of this scope.
            compose.runOnUiThread { host.closeTransientState() }
            compose.waitForIdle()
            compose.onNodeWithTag("today:list").assertDoesNotExist()
            bind(host, empty, catalog, all = true)
            row("template:task-1199|MORNING").assertIsDisplayed()
        }
    }

    @Test fun normalCardOnlyOpensAfterTheAuthoritativeSelectionIsPublished() {
        val focus = FocusTaskFixtures.task("task", "Morgenroutine")
            .occurrence("execution")
            .steps(listOf(FocusTaskFixtures.simpleStep("step", "Messschritt", false))).build()
        val timeline = FocusTaskFixtures.timeline(focus, "", 1L)
        val model = TodayUiModel(XpProgress(0), null, listOf(TimelineItemUiModel.task(timeline)),
            emptyList(), emptyList(), listOf(TodayUiModel.OpenTask(timeline, focus)), emptyList())
        withHost { host ->
            bind(host, model, TaskListCatalog.empty(), all = false)
            row("OCCURRENCE:execution").assertIsDisplayed()
            compose.onNodeWithText("Messschritt").assertDoesNotExist()
            compose.onNodeWithTag("prototype:task-header")
                .performSemanticsAction(SemanticsActions.OnClick) { click -> assertTrue(click()) }
            compose.runOnIdle {
                assertEquals(1, actions.size)
                assertEquals(TodayAction.Kind.SELECT_TASK, actions.single().kind)
                assertEquals("OCCURRENCE:execution", actions.single().target.item.key())
            }
            compose.onNodeWithText("Messschritt").assertDoesNotExist()

            bind(host, model.select("OCCURRENCE:execution"), TaskListCatalog.empty(), all = false)
            compose.onNodeWithText("Messschritt").assertIsDisplayed()
            bind(host, model, TaskListCatalog.empty(), all = false)
            compose.onNodeWithText("Messschritt").assertDoesNotExist()
        }
    }

    private fun row(key: String) = compose.onNodeWithTag("today:row:$key", useUnmergedTree = true)

    private fun bind(host: TodayComposeHostView, model: TodayUiModel, catalog: TaskListCatalog, all: Boolean) {
        compose.runOnUiThread {
            host.bind(TodayScreenStateFixtures.today(model), palette, catalog, all,
                TodayActionSink { actions.add(it) }, TaskManagementActionSink { },
                BiConsumer<TaskListFilter, Boolean?> { _, _ -> },
                Consumer<NavigationDestination> { }, anchors)
        }
        compose.waitForIdle()
    }

    private fun withHost(block: (TodayComposeHostView) -> Unit) {
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            lateinit var host: TodayComposeHostView
            compose.runOnUiThread {
                val activity = controller.setup().get()
                host = TodayComposeHostView(activity).also { it.id = R.id.today_compose_host }
                activity.setContentView(host)
            }
            try { block(host) }
            finally { compose.runOnUiThread { host.dispose() } }
        }
    }
}
