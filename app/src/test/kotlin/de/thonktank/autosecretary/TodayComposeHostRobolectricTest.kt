package de.thonktank.autosecretary

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import de.thonktank.autosecretary.domain.model.*
import de.thonktank.autosecretary.presentation.management.TaskManagementAction
import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection
import de.thonktank.autosecretary.presentation.today.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-mdpi")
class TodayComposeHostRobolectricTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun sameRawIdNeverChangesTheTargetDuringAQuickScopeSwitch() {
        val targets = listOf(TodayItemTarget.task("id"), TodayItemTarget.flowTaskSheet("id"),
            TodayItemTarget.occurrence("id"))
        val executions = targets.map {
            val identity = TaskActionTarget.of("task", it, "Titel", TaskSlot.MORNING, false, false)
            TodayUiModel.OpenTask(FocusTaskUiModel.builder(identity)
                .vessel(DashboardFixtures.simpleTask().vessel).build())
        }
        val day = TodayUiModel.overview(XpProgress(0), emptyList(), emptyList(), executions, emptyList(), emptyList())
        val catalog = TaskListCatalog.empty()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val host = TodayComposeHostView(activity, { LocalDate.of(2026, 11, 18) },
            {}, {}, {}, { _, _ -> }, {}, RewardAnchorRegistry())
        val palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT)
        for (scope in listOf(TaskListScope.TODAY, TaskListScope.ALL, TaskListScope.TODAY)) {
            for (target in targets) {
                val selected = day.select(target.key(), scope)
                host.bind(TodayScreenStateFixtures.today(selected), palette, catalog, null, false)
                val header = TaskListProjection.header(selected, catalog, target.key())
                assertSame(target, header.actionTarget.item)
                assertSame(target, selected.focus.actionTarget.item)
                assertEquals(targets.map { it.key() }, rowKeys(TaskListProjection(selected, catalog, false).rows))
            }
        }
        assertNull(TaskListProjection.header(day, catalog, "id"))
        try {
            activity.setContentView(host)
            compose.onNodeWithTag("today:tab:TODAY").assertIsSelected()
            compose.onNode(hasTestTag("prototype:steps") and
                hasAnyAncestor(hasTestTag("today:row:" + targets.last().key())), useUnmergedTree = true)
                .assertExists()
        } finally {
            host.disposeComposition()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun projectedKeysSurviveAnInsertedAppointmentWithCanonicalIdentities() {
        val task = TodayUiModel.OpenTask(DashboardFixtures.simpleTask())
        val day = TodayUiModel.overview(XpProgress(0), emptyList(), emptyList(), listOf(task),
            emptyList(), emptyList())
        val event = CalendarEventSnapshot("calendar:termin", "Ganztägig", "Termin", null)
        val duplicate = CalendarEventSnapshot("calendar:termin:duplicate:0", "Ganztägig", "Termin", null)
        fun keys(events: List<CalendarEventSnapshot>) = rowKeys(
            TaskListProjection(day.withCalendar(events), TaskListCatalog.empty(), false).rows)
        val before = keys(listOf(event, duplicate))
        val after = keys(listOf(CalendarEventSnapshot("calendar:other", "Ganztägig", "Anderer Termin", null), event, duplicate))
        assertEquals(3, before.distinct().size)
        assertTrue(before.contains(task.key()))
        assertEquals(before, after.filter { it in before })
    }

    @Test fun realProjectionKeepsTheHeaderAndDispatchesToTheExistingOwner() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val recorded = mutableListOf<TodayAction>()
        val palette = DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT)
        val row = TodayUiModel.OpenTask(DashboardFixtures.taskWithSteps())
        val day = TodayUiModel.overview(XpProgress(2800), emptyList(), emptyList(), listOf(row),
            emptyList(), emptyList())
        val host = TodayComposeHostView(activity, { LocalDate.of(2026, 11, 18) }, {},
            { recorded.add(it) }, {}, { _, _ -> }, {}, RewardAnchorRegistry())
        fun show(model: TodayUiModel) = host.bind(TodayScreenStateFixtures.today(model),
            palette, TaskListCatalog.empty(), null, false)
        try {
            activity.setContentView(host)
            show(day)
            compose.onNodeWithTag("today:calendar").assertExists()
            fun header() = listOf("prototype:task-header", "prototype:vessel", "prototype:task-menu").map {
                compose.onNodeWithTag(it).assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
            }
            val closed = header()
            compose.onNodeWithTag("prototype:task-header").performClick()
            compose.runOnIdle {
                assertEquals(row.key(), (recorded.last() as TodayAction.SelectTask).item.key())
                show(day.select(row.key()))
            }
            compose.onNodeWithTag("prototype:steps").assertExists()
            assertEquals(closed, header())
            compose.onNodeWithTag("today:tab:ALL").performClick()
            compose.runOnIdle {
                assertEquals(TaskListScope.ALL, (recorded.last() as TodayAction.ChooseScope).scope)
                show(day.select(row.key(), TaskListScope.ALL))
            }
            compose.onNodeWithTag("today:tab:ALL").assertIsSelected()
            compose.onNodeWithTag("prototype:steps").assertExists()
        } finally {
            host.disposeComposition()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun flowSummaryOpensIntoIndividualVesselsAndCollectsOnlyTheReadyRun() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val recorded = mutableListOf<TodayAction>()
        val anchors = RewardAnchorRegistry()
        val target = TaskActionTarget.of("laundry", TodayItemTarget.flowTaskSheet("laundry"), "Wäsche",
            TaskSlot.MORNING, true, false)
        val ready = FlowChainFixtures.chain("ready", "Dunkel", FlowChainUiModel.Mode.READY, 4000000L)
        val waiting = FlowChainFixtures.chain("waiting", "Hell", FlowChainUiModel.Mode.RESOURCE, 4000000L)
        val row = TodayUiModel.OpenTask(FocusTaskUiModel.builder(target)
            .vessel(DashboardFixtures.simpleTask().vessel).chains(listOf(waiting, ready)).allowBulkComplete(false).build())
        val day = TodayUiModel.overview(XpProgress(2800), emptyList(), emptyList(), listOf(row),
            emptyList(), emptyList())
        val host = TodayComposeHostView(activity, { LocalDate.of(2026, 11, 18) }, {},
            { recorded.add(it) }, {}, { _, _ -> }, {}, anchors)
        fun show(model: TodayUiModel) = host.bind(TodayScreenStateFixtures.today(model),
            DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT), TaskListCatalog.empty(), null, false)
        val key = RewardAnchorKey(RewardAnchorKey.Kind.VESSEL, ready.runId)
        try {
            activity.setContentView(host)
            show(day)
            compose.onNodeWithText("2 Läufe · 1 bereit", useUnmergedTree = true).assertExists()
            compose.onNodeWithTag("prototype:vessel").assertDoesNotExist()
            compose.runOnIdle {
                assertNull(anchors.find(key))
                show(day.select(row.key()))
            }
            compose.onNodeWithTag("prototype:steps").assertExists()
            compose.runOnIdle {
                val vessel = requireNotNull(anchors.find(key))
                assertTrue((vessel.parent as android.view.View).performClick())
                assertEquals(ready.runId, (recorded.single() as TodayAction.CollectFlow).runId)
                show(day)
            }
            compose.runOnIdle { assertNull(anchors.find(key)) }
        } finally {
            host.disposeComposition()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun templatesEditTheirDefinitionAndHistoryRestoresTheTypedItem() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val recorded = mutableListOf<TodayAction>()
        val edited = mutableListOf<TaskManagementAction>()
        val date = LocalDate.of(2026, 11, 18)
        val items = listOf("Reifen wechseln", "Sicherung prüfen").mapIndexed { i, title ->
            val definition = TaskDefinition.basic(title, TaskSlot.MORNING, Recurrence.DAILY, 1, 0, emptyList())
            val task = Task.create(TaskId.of("future-$i"), definition, date.plusDays(2), i.toLong() + 1)
            TaskCatalog.Item(task, emptyList(), listOf(TaskScheduleEntry("am-$i", task.id, TaskSlot.MORNING, 1)))
        }
        val catalog = TaskListCatalog(TaskCatalog(items), TaskListFilter.defaults())
        val hidden = TodayUiModel.HiddenTask(TodayItemTarget.occurrence("hidden"), "Gießen", TaskSlot.MORNING)
        val day = TodayUiModel.overview(XpProgress(0), listOf(CompletedTaskUiModel.of("done", "Lesen", 10, true)),
            emptyList(), emptyList(), listOf(hidden), emptyList())
        val host = TodayComposeHostView(activity, { date }, {}, { recorded.add(it) }, { edited.add(it) },
            { _, _ -> }, {}, RewardAnchorRegistry())
        fun show(model: TodayUiModel) = host.bind(TodayScreenStateFixtures.today(model),
            DayPalette.at(LocalTime.NOON, DayPalette.Mode.LIGHT), catalog, null, false)
        try {
            activity.setContentView(host)
            show(day.select(null, TaskListScope.ALL))
            for ((i, title) in listOf("Reifen wechseln", "Sicherung prüfen").withIndex()) {
                compose.onNodeWithText(title).assertHasClickAction().performClick()
                compose.runOnIdle { assertEquals("future-$i", (edited.last() as TaskManagementAction.EditTask).taskId.value) }
            }
            compose.runOnIdle { show(day) }
            compose.onNodeWithTag("list:hidden").performClick()
            compose.onNodeWithText(activity.getString(R.string.today_restore)).performClick()
            compose.runOnIdle { assertEquals(hidden.item.key(), (recorded.last() as TodayAction.RestoreTask).item.key()) }
            compose.onNodeWithTag("list:history").performClick()
            compose.onNodeWithText(activity.getString(R.string.action_undo)).performClick()
            compose.runOnIdle { assertTrue(recorded.last() is TodayAction.UndoOccurrence) }
        } finally {
            host.disposeComposition()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
