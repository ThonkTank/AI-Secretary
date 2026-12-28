package de.thonktank.autosecretary

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import de.thonktank.autosecretary.domain.model.XpProgress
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

    @Test fun projectedKeysSurviveAnInsertedAppointmentAndDistinguishDuplicates() {
        val task = TodayUiModel.OpenTask(DashboardFixtures.simpleTask())
        val day = TodayUiModel.overview(XpProgress(0), emptyList(), emptyList(), listOf(task),
            emptyList(), emptyList())
        val event = CalendarEventSnapshot("Ganztägig", "Termin", null)
        fun keys(events: List<CalendarEventSnapshot>) = rowKeys(
            TaskListProjection(day.withCalendar(events), TaskListCatalog.empty(), false).rows)
        val before = keys(listOf(event, event))
        val after = keys(listOf(CalendarEventSnapshot("Ganztägig", "Anderer Termin", null), event, event))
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
            compose.onNodeWithTag("prototype:task-header").performClick()
            compose.runOnIdle {
                assertEquals(row.key(), (recorded.last() as TodayAction.SelectTask).item.key())
                show(day.select(row.key()))
            }
            compose.onNodeWithTag("prototype:steps").assertExists()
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
}
