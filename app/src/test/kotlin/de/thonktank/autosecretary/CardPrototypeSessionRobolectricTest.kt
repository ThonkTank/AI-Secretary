package de.thonktank.autosecretary

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import de.thonktank.autosecretary.data.preferences.FocusStepLimit
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayUiModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

/** Proves the prototype's real writes and timer lifecycle stay inside its disposable session. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@LooperMode(LooperMode.Mode.PAUSED)
class CardPrototypeSessionRobolectricTest {
    private val owners = mutableListOf<Pair<ViewModelStore, CardPrototypeSession>>()

    @After fun close() {
        owners.forEach { it.first.clear() }
        await("Every sandbox must close Room, executors, timer state and draft files") {
            owners.all { it.second.resourcesReleased }
        }
    }

    @Test fun realWritesAndPreferencesAreIndependentForIdenticalFixtureIds() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val productPreferences = context.getSharedPreferences("forest_ui", Context.MODE_PRIVATE)
        val originalPreferences = productPreferences.all.toMap()
        val originalDatabases = context.databaseList().toSet()
        val first = mount("routine")
        val second = mount("routine")
        assertEquals(first.taskId, second.taskId)
        assertNull(first.today.state().value.today().focus)
        assertEquals(1, task(first).row.steps.count { it.done })
        assertEquals(1, task(second).row.steps.count { it.done })

        first.preferences.setFocusStepLimit(FocusStepLimit.FIVE)
        val action = TodayAction.toggleStep(task(first).detail.steps.last().id)
        first.actions.emit(action)
        await("The genuine Today action must update its Room-backed projection") {
            task(first).row.steps.last().done &&
                first.today.state().value.focusStepLimit == FocusStepLimit.FIVE
        }

        assertEquals(2, task(first).row.steps.count { it.done })
        assertEquals(1, task(second).row.steps.count { it.done })
        assertEquals(FocusStepLimit.AUTO, second.preferences.focusStepLimit())
        assertEquals(listOf(action), first.records)
        assertTrue(second.records.isEmpty())
        assertEquals(originalPreferences, productPreferences.all)
        assertEquals(originalDatabases, context.databaseList().toSet())
    }

    @Test fun finalOwnerDisposalCancelsRunningTimersAndIgnoresLateCardActions() {
        val session = mount("routine")
        val duration = task(session).detail.steps.first { it.durationSeconds > 0 }
        session.actions.emit(TodayAction.startDurationTimer(
            duration.id, duration.title, duration.durationSeconds))
        await("Duration timer must run through the genuine RoomTimerSessionStore") {
            session.timers.snapshot().forStep(duration.id) != null
        }
        val recordedBeforeClose = session.records
        owners.single().first.clear()
        await("Final ViewModel disposal must drain the session") { session.resourcesReleased }

        session.actions.emit(TodayAction.toggleStep(duration.id))
        shadowOf(Looper.getMainLooper()).idleFor(90, TimeUnit.SECONDS)
        assertEquals(recordedBeforeClose, session.records)
        assertTrue(session.timers.snapshot().sessions.isEmpty())
        assertTrue(session.resourcesReleased)
    }

    private fun mount(scenario: String): CardPrototypeSession {
        val session = CardPrototypeSession(ApplicationProvider.getApplicationContext(), scenario)
        val store = ViewModelStore().apply { put("card", session) }
        owners += store to session
        await("Initial deterministic fixture must become available") {
            !session.today.state().value.loading &&
                session.today.state().value.today().openTasks.size == 1
        }
        return session
    }

    private fun task(session: CardPrototypeSession): TodayUiModel.OpenTask =
        session.today.state().value.today().openTasks.single()

    private fun await(message: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(5)
        }
        fail(message)
    }
}
