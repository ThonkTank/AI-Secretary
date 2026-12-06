package de.thonktank.autosecretary

import android.animation.ValueAnimator
import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.view.View
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.thonktank.autosecretary.calendar.CalendarDataSource
import de.thonktank.autosecretary.calendar.CalendarResult
import de.thonktank.autosecretary.data.observable.CalendarInvalidationSource
import de.thonktank.autosecretary.data.observable.ClockInvalidationSource
import de.thonktank.autosecretary.data.observable.DatabaseInvalidationSource
import de.thonktank.autosecretary.data.observable.PreferenceInvalidationSource
import de.thonktank.autosecretary.data.observable.TimeSignalSubscription
import de.thonktank.autosecretary.data.preferences.UiPreferences
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.StepAmount
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TaskDefinition
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.domain.repository.ComboPolicySource
import de.thonktank.autosecretary.domain.usecase.IdGenerator
import de.thonktank.autosecretary.infrastructure.AppLogger
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider
import de.thonktank.autosecretary.presentation.DashboardPresenter
import de.thonktank.autosecretary.presentation.DashboardUiMapper
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource
import de.thonktank.autosecretary.presentation.shell.AppShellAction
import de.thonktank.autosecretary.presentation.shell.AppShellViewModel
import de.thonktank.autosecretary.presentation.today.StepNoteDraft
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayRequest
import de.thonktank.autosecretary.presentation.today.TodayViewModel
import de.thonktank.autosecretary.testing.StepTestFixtures
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.LocalDate
import java.time.LocalTime
import java.util.ArrayDeque
import java.util.concurrent.AbstractExecutorService
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Real host windows with a test-owned Compose recomposer, frame clock and disposal. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StepEditorHostRobolectricTest {
    @get:Rule(order = 0) val compose = createEmptyComposeRule()
    @get:Rule(order = 1) val instantExecutors = InstantTaskExecutorRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: RoomRepositoryFixture
    private lateinit var tasks: ApplicationUseCaseComposition
    private lateinit var viewModel: TodayViewModel
    private lateinit var invalidations: PresentationInvalidationSource
    private val direct = Executor { it.run() }
    private val ids = AtomicInteger()
    private val clock = object : Clock {
        override fun today(): LocalDate = LocalDate.of(2026, 8, 15)
        override fun time(): LocalTime = LocalTime.of(10, 15)
    }
    private val logger = object : AppLogger {
        override fun info(tag: String, message: String) = Unit
        override fun error(tag: String, message: String, error: Throwable) = Unit
    }

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteSharedPreferences("forest_ui")
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().setQueryExecutor(direct).setTransactionExecutor(direct).build()
        repository = RoomRepositoryFixture(database)
        tasks = ApplicationUseCaseComposition(database, clock,
            IdGenerator { "step-host-${ids.incrementAndGet()}" }, ComboPolicySource.defaults())
    }

    @After fun tearDown() {
        if (::viewModel.isInitialized) viewModel.onCleared()
        if (::invalidations.isInitialized) invalidations.close()
        database.close()
        context.deleteSharedPreferences("forest_ui")
    }

    @Test fun hostRetainsNoteAcrossNavigationAndPresentsQueuedRequestAfterDismissal() {
        val saved = SavedStateHandle(mapOf("today.stepDialog" to Bundle().apply {
            putBundle("note", StepNoteDraft("step", "Entwurf", "", false).saved())
        }))
        viewModel = newViewModel(saved, DirectExecutor())
        visibleWindows().use {
            Robolectric.buildActivity(MainActivity::class.java).use { host ->
                mountTodayHost(host)
                val firstNote = stepEditorWindow()
                val shell = ViewModelProvider(host.get())[AppShellViewModel::class.java]

                compose.runOnIdle { shell.dispatch(AppShellAction.destinationSelected(NavigationDestination.OPTIONS)) }
                assertAfterIdle("Note window must close outside Today") { !firstNote.isShowing }
                compose.runOnIdle { viewModel.dispatch(TodayAction.requestClose("other", "Andere Aufgabe")) }
                val outsideToday = confirmationWindow()
                assertEquals("Entwurf", noteDraft().text)
                compose.runOnIdle { outsideToday.getButton(AlertDialog.BUTTON_NEGATIVE).performClick() }
                assertAfterIdle("Dismissed outside-Today confirmation must be acknowledged") {
                    !outsideToday.isShowing && state().firstRequest() == null
                }

                compose.runOnIdle { shell.dispatch(AppShellAction.destinationSelected(NavigationDestination.TODAY)) }
                val returnedNote = stepEditorWindow()
                assertEquals("Entwurf", noteDraft().text)
                compose.runOnIdle { viewModel.dispatch(TodayAction.requestClose("task", "Aufgabe")) }
                compose.waitForIdle()
                assertSame(returnedNote, ShadowDialog.getLatestDialog())
                assertTrue(returnedNote.isShowing)
                compose.runOnIdle { viewModel.cancelStepDialog() }
                val confirmation = confirmationWindow()
                assertFalse(returnedNote.isShowing)
                assertEquals(TodayRequest.Kind.CONFIRM_CLOSE, state().firstRequest()?.kind)
                compose.runOnIdle { confirmation.getButton(AlertDialog.BUTTON_NEGATIVE).performClick() }
                assertAfterIdle("Queued confirmation must be acknowledged after draft dismissal") {
                    !confirmation.isShowing && state().firstRequest() == null
                }
            }
        }
    }

    @Test fun recreationKeepsVisibleConfirmationInFrontOfLateNoteDraft() {
        val id = orphanNoteStep()
        val worker = ManualExecutor()
        viewModel = newViewModel(SavedStateHandle(), worker)
        lateinit var noteWindow: Dialog
        visibleWindows().use {
            Robolectric.buildActivity(MainActivity::class.java).use { host ->
                mountTodayHost(host)
                compose.runOnIdle {
                    viewModel.dispatch(TodayAction.editStep(id))
                    viewModel.dispatch(TodayAction.requestClose("task", "Aufgabe"))
                }
                val original = confirmationWindow()
                assertEquals(TodayRequest.Kind.CONFIRM_CLOSE, state().firstRequest()?.kind)
                compose.runOnIdle { worker.runAll() }
                compose.waitForIdle()
                assertEquals(id, noteDraft().id)
                assertSame(original, ShadowDialog.getLatestDialog())
                assertTrue(original.isShowing)

                val previousActivity = host.get()
                compose.runOnIdle { host.recreate() }
                compose.waitForIdle()
                assertNotSame(previousActivity, host.get())
                assertEquals(Lifecycle.State.DESTROYED, previousActivity.lifecycle.currentState)
                assertVisibleTodayHost(host.get())
                assertSame(viewModel, ViewModelProvider(host.get())[TodayViewModel::class.java])
                assertFalse(original.isShowing)
                val recreated = confirmationWindow()
                assertNotSame(original, recreated)
                assertEquals(TodayRequest.Kind.CONFIRM_CLOSE, state().firstRequest()?.kind)
                compose.runOnIdle { recreated.getButton(AlertDialog.BUTTON_NEGATIVE).performClick() }
                assertAfterIdle("Recreated confirmation must be acknowledged before showing the draft") {
                    !recreated.isShowing && state().firstRequest() == null
                }
                noteWindow = stepEditorWindow()
                assertEquals("40 kg", noteDraft().text)
            }
            // There is no Compose root to await after the real ActivityController has closed.
            assertFalse("Destroying the host must dismiss its Compose window", noteWindow.isShowing)
        }
    }

    private fun mountTodayHost(host: ActivityController<MainActivity>) {
        compose.runOnUiThread {
            ViewModelProvider(host.get(), object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T = requireNotNull(modelClass.cast(viewModel))
            })[TodayViewModel::class.java]
            host.setup()
        }
        compose.waitForIdle()
        assertVisibleTodayHost(host.get())
    }

    private fun assertVisibleTodayHost(activity: MainActivity) {
        val host = activity.findViewById<View>(R.id.step_quick_editor_host)
        assertEquals(Lifecycle.State.RESUMED, activity.lifecycle.currentState)
        assertTrue(host.isAttachedToWindow)
        assertEquals(View.VISIBLE, host.windowVisibility)
    }

    private fun stepEditorWindow(): Dialog {
        compose.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue("Expected a visible Compose step editor", dialog != null && dialog.isShowing && dialog !is AlertDialog)
        return dialog
    }

    private fun confirmationWindow(): AlertDialog {
        compose.waitForIdle()
        val dialog = ShadowDialog.getLatestDialog()
        assertTrue("Expected a visible confirmation in front of the retained draft", dialog is AlertDialog && dialog.isShowing)
        return dialog as AlertDialog
    }

    private fun assertAfterIdle(message: String, expected: () -> Boolean) {
        compose.waitForIdle()
        assertTrue(message, expected())
    }

    private fun visibleWindows(): AutoCloseable {
        // Legacy Robolectric graphics omits the foreground window flag even after setup/recreate.
        val key = "robolectric.areWindowsMarkedVisible"
        val previous = System.getProperty(key)
        val resolver = context.contentResolver
        val durationSetting = Settings.Global.ANIMATOR_DURATION_SCALE
        fun floatSetting() = try { Settings.Global.getFloat(resolver, durationSetting) }
            catch (_: Settings.SettingNotFoundException) { null }
        fun intSetting() = try { Settings.Global.getInt(resolver, durationSetting) }
            catch (_: Settings.SettingNotFoundException) { null }
        val previousScale = floatSetting()
        val previousIntegerScale = intSetting()
        val previousSetting = Settings.Global.getString(resolver, durationSetting)
        val previousAnimatorScale = ValueAnimator.getDurationScale()
        // These contracts check state/window ordering. Native suites exercise animated behavior;
        // reduced motion keeps the foreground forest's infinite animator out of Espresso idling.
        Settings.Global.putFloat(resolver, durationSetting, 0f)
        System.setProperty(key, "true")
        return AutoCloseable {
            try {
                Settings.Global.putFloat(resolver, durationSetting, previousScale ?: previousAnimatorScale)
                if (previousScale == null) {
                    if (previousIntegerScale != null) Settings.Global.putInt(resolver, durationSetting, previousIntegerScale)
                    else Settings.Global.putString(resolver, durationSetting, previousSetting)
                }
            } finally {
                if (previous == null) System.clearProperty(key) else System.setProperty(key, previous)
            }
            // Fixture teardown must leave later suites with the exact settings they started with.
            assertEquals(previous, System.getProperty(key))
            assertEquals(previousScale, floatSetting())
            assertEquals(previousIntegerScale, intSetting())
            assertEquals(previousSetting, Settings.Global.getString(resolver, durationSetting))
            assertEquals(previousAnimatorScale, ValueAnimator.getDurationScale(), 0f)
        }
    }

    private fun newViewModel(saved: SavedStateHandle, worker: AbstractExecutorService): TodayViewModel {
        val calendar = object : CalendarDataSource {
            override fun loadToday() = CalendarResult.Success(DashboardFixtures.calendarEvents())
            override fun observeChanges(observer: Runnable) = CalendarDataSource.Subscription { }
        }
        val preferences = UiPreferences(context, logger)
        invalidations = PresentationInvalidationSource(DatabaseInvalidationSource(database),
            CalendarInvalidationSource(calendar), PreferenceInvalidationSource(preferences),
            ClockInvalidationSource(clock) { TimeSignalSubscription { } }, direct)
        val texts = AndroidUiTextProvider(context)
        val presenter = DashboardPresenter(clock, tasks.today.loadDashboard, tasks.today.materializeDue,
            DashboardUiMapper(texts))
        return TodayViewModel(tasks.today, tasks.catalog, presenter, calendar, preferences, clock,
            logger, texts, invalidations, saved, worker, direct)
    }

    private fun orphanNoteStep(): String {
        tasks.catalog.create.execute(TaskDefinition("Notiz", null, TaskSlot.MORNING, Recurrence.DAILY,
            1, 0, 1, TaskBoundKind.FOREVER, null, null, null, null, "",
            listOf(StepTestFixtures.definition(null, 0, "Rudern", 0, StepAmount.setsReps(3, 12), "40 kg"))))
        tasks.today.materializeDue.execute()
        val step = repository.steps.occurrenceSteps(repository.today.openOccurrences()[0].id)[0]
        database.steps().deleteTemplate(step.sourceTemplateId)
        return step.id
    }

    private fun state() = viewModel.state().value
    private fun noteDraft() = state().stepDialog as StepNoteDraft

    private open class DirectExecutor : AbstractExecutorService() {
        private var stopped = false
        override fun shutdown() { stopped = true }
        override fun shutdownNow(): MutableList<Runnable> { stopped = true; return mutableListOf() }
        override fun isShutdown() = stopped
        override fun isTerminated() = stopped
        override fun awaitTermination(timeout: Long, unit: TimeUnit) = stopped
        override fun execute(command: Runnable) { check(!stopped); command.run() }
    }

    private class ManualExecutor : DirectExecutor() {
        private val pending = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { check(!isShutdown); pending.add(command) }
        fun runAll() {
            var remaining = 100
            while (pending.isNotEmpty() && remaining-- > 0) pending.remove().run()
            check(pending.isEmpty()) { "Executor did not become idle" }
        }
    }
}
