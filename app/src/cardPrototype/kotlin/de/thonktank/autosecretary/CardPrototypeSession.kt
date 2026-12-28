package de.thonktank.autosecretary

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.room.Room
import de.thonktank.autosecretary.calendar.CalendarDataSource
import de.thonktank.autosecretary.calendar.CalendarResult
import de.thonktank.autosecretary.data.local.ComboEntity
import de.thonktank.autosecretary.data.observable.CalendarInvalidationSource
import de.thonktank.autosecretary.data.observable.ClockInvalidationSource
import de.thonktank.autosecretary.data.observable.DatabaseInvalidationSource
import de.thonktank.autosecretary.data.observable.PreferenceInvalidationSource
import de.thonktank.autosecretary.data.observable.TimeSignalSubscription
import de.thonktank.autosecretary.data.preferences.UiPreferences
import de.thonktank.autosecretary.domain.model.ComboProgress
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.RestTimerPolicy
import de.thonktank.autosecretary.domain.model.SetResult
import de.thonktank.autosecretary.domain.model.StepActivationKind
import de.thonktank.autosecretary.domain.model.StepAmount
import de.thonktank.autosecretary.domain.model.StepPrescription
import de.thonktank.autosecretary.domain.model.TaskBoundKind
import de.thonktank.autosecretary.domain.model.TaskDefinition
import de.thonktank.autosecretary.domain.model.TaskId
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.domain.model.TaskStepDefinition
import de.thonktank.autosecretary.domain.model.TimeOfDay
import de.thonktank.autosecretary.domain.usecase.IdGenerator
import de.thonktank.autosecretary.infrastructure.AppLogger
import de.thonktank.autosecretary.presentation.AndroidUiTextProvider
import de.thonktank.autosecretary.presentation.DashboardPresenter
import de.thonktank.autosecretary.presentation.DashboardTexts
import de.thonktank.autosecretary.presentation.management.TaskManagementViewModel
import de.thonktank.autosecretary.presentation.navigation.AppDestination
import de.thonktank.autosecretary.presentation.navigation.AppNavigator
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource
import de.thonktank.autosecretary.presentation.today.TodayAction
import de.thonktank.autosecretary.presentation.today.TodayActionSink
import de.thonktank.autosecretary.presentation.today.TodayViewModel
import de.thonktank.autosecretary.timer.RoomTimerSessionStore
import de.thonktank.autosecretary.timer.TimerClock
import de.thonktank.autosecretary.timer.TimerManager
import de.thonktank.autosecretary.timer.TimerNotificationPublisher
import de.thonktank.autosecretary.timer.TimerScheduler
import de.thonktank.autosecretary.timer.TimerSession
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** A retained, disposable sandbox using the real application operations and screen owners. */
class CardPrototypeSession(context: Context, scenario: String) : ViewModel() {
    val scenario: String = scenario.takeIf { it in SCENARIOS }
        ?: throw IllegalArgumentException("Unknown card scenario: $scenario")
    private val sandbox = PrototypeContext(context.applicationContext)
    private val closed = AtomicBoolean()
    private val main = Handler(Looper.getMainLooper())
    private val mainExecutor = Executor { command ->
        if (Looper.myLooper() == Looper.getMainLooper()) command.run() else main.post(command)
    }
    private val todayWorker = worker("today")
    private val editorWorker = worker("editor")
    private val managementWorker = worker("management")
    private val databaseWorker = worker("database")
    private val timerWorker = worker("timer")
    private val timerExecutor = object : Executor {
        private var accepting = true
        @Synchronized override fun execute(command: Runnable) {
            if (accepting) timerWorker.execute(command)
        }
        @Synchronized fun close() { accepting = false }
    }
    private val logger = object : AppLogger {
        override fun info(tag: String, message: String) { Log.i("CardPrototype/$tag", message) }
        override fun error(tag: String, message: String, error: Throwable) {
            Log.e("CardPrototype/$tag", message, error)
        }
    }
    val clock: Clock = object : Clock {
        override fun today(): LocalDate = LocalDate.of(2026, 12, 6)
        override fun time(): LocalTime = LocalTime.of(9, 40)
    }
    private val database = Room.inMemoryDatabaseBuilder(sandbox, AppDatabase::class.java)
        .allowMainThreadQueries().setQueryExecutor(databaseWorker).build()
    private val timerStore = RoomTimerSessionStore(database)
    private val timerScheduler = PrototypeTimerScheduler(main)
    val timers = TimerManager(timerStore, timerScheduler, TimerNotificationPublisher(sandbox),
        object : TimerClock {
            // This in-memory preview and its database cannot outlive this process.
            override fun bootCount(): Int = 0
            override fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()
            override fun epochMillis(): Long = System.currentTimeMillis()
        }, timerExecutor, logger)
    internal val preferences = UiPreferences(sandbox, logger)
    private val identities = AtomicInteger()
    private val cases = ApplicationUseCaseComposition(database, clock, SystemMomentSource(),
        IdGenerator { "card-${this.scenario}-${identities.incrementAndGet()}" }, preferences, timers)
    val taskId: TaskId = seed()
    private val calendar = object : CalendarDataSource {
        override fun loadToday(): CalendarResult = CalendarResult.Success(emptyList())
        override fun observeChanges(observer: Runnable): CalendarDataSource.Subscription =
            CalendarDataSource.Subscription { }
    }
    private val invalidations = PresentationInvalidationSource(
        DatabaseInvalidationSource(database), CalendarInvalidationSource(calendar),
        PreferenceInvalidationSource(preferences),
        ClockInvalidationSource({ clock.now().toInstant(java.time.ZoneOffset.UTC).toEpochMilli() },
                { java.time.ZoneOffset.UTC }) { TimeSignalSubscription { } }, mainExecutor)
    private val texts = AndroidUiTextProvider(sandbox)
    private val currentDay = cases.currentDay { }
    val editor = TaskEditorViewModel(cases.catalog, currentDay,
        clock, logger, texts, SavedStateHandle(), editorWorker,
        File(sandbox.cacheDir, "editor-sessions"))
    private val navigator = AppNavigator { destination ->
        if (!closed.get() && destination is AppDestination.TaskEditor) {
            editor.dispatch(if (destination.taskId == null) TaskEditorAction.openNew()
                else TaskEditorAction.open(destination.taskId.value, destination.stepId?.value,
                    destination.addStep))
        }
    }
    val today = TodayViewModel(cases.today, cases.catalog,
        DashboardPresenter(cases.today.loadDashboard, DashboardTexts.projection(texts), currentDay), calendar, preferences, clock, logger, texts,
        invalidations, timers, navigator, SavedStateHandle(), todayWorker, mainExecutor)
    val management = TaskManagementViewModel(cases.catalog.loadTaskCatalog, cases.catalog.definitions,
        cases.catalog.moveScheduleEntry, cases.catalog.transferTaskSteps,
        texts, SavedStateHandle(), managementWorker, invalidations, mainExecutor, navigator, today.taskList)
    private val recorded = CopyOnWriteArrayList<TodayAction>()
    val records: List<TodayAction> get() = recorded.toList()
    val actions = TodayActionSink { action ->
        if (!closed.get()) { recorded.add(action); today.dispatch(action) }
    }
    internal val resourcesReleased: Boolean
        get() = closed.get() && !database.isOpen &&
            listOf(todayWorker, editorWorker, managementWorker, timerWorker, databaseWorker)
                .all { it.isTerminated } && !sandbox.cacheDir.exists() &&
            timers.snapshot().sessions.isEmpty()

    init {
        timerScheduler.onDue = { session ->
            timers.finishIfDue(session.id, session.targetEpochMillis, null)
        }
        timers.reconcile()
    }

    private fun seed(): TaskId {
        val source = CardPrototypeFixtures.definition(if (scenario == "list") "routine" else scenario)
        val task = cases.catalog.definitions.create(source)
        val levels = intArrayOf(2, 8, 4, 3, 8, 3, 3, 2)
        database.rewards().putCombo(ComboEntity(ComboProgress.taskOwner(task), task.value, "TASK",
            105, clock.today().toString()))
        database.stepTemplates().templates(task.value).forEachIndexed { index, step ->
            val level = levels[index % levels.size]
            database.rewards().putCombo(ComboEntity(ComboProgress.stepOwner(step.id), task.value, "STEP",
                level * (level + 1) / 2, clock.today().toString()))
        }
        // Use executions with real streaks: a template-only catalog would skip almost all grain work.
        if (scenario == "list") {
            database.runInTransaction(Runnable {
                database.rewards().putStats(de.thonktank.autosecretary.data.local.StatsEntity(3360))
                val titles = listOf("Einkauf planen", "Pflanzen gießen", "Paket abholen", "Rechnung bezahlen",
                    "Wohnung aufräumen", "Spazieren gehen", "Abendessen", "Tasche packen", "Lesen")
                repeat(63) { index ->
                    val taskId = cases.catalog.definitions.create(TaskDefinition.basic(
                        titles.getOrNull(index) ?: "Listenaufgabe ${index + 1}", TaskSlot.MORNING, Recurrence.DAILY, 1, 0, emptyList()))
                    val level = levels[index % levels.size]
                    database.rewards().putCombo(ComboEntity(ComboProgress.taskOwner(taskId), taskId.value,
                        "TASK", level * (level + 1) / 2, clock.today().toString()))
                }
            })
        }
        cases.today.materializeDue.execute()
        val occurrence = requireNotNull(database.occurrences().openForTask(task.value, "OPEN"))
        val first = database.steps().occurrenceSteps(occurrence.id).first()
        if (scenario == "routine" || scenario == "list") cases.today.steps.toggleStep(first.id)
        else repeat(if (scenario == "stress") 8 else 1) {
            cases.today.steps.recordSetResult(first.id, SetResult.repetitions(if (it == 0) 12 else 10))
        }
        return task
    }

    /** Activity recreation retains this owner; only final ViewModel disposal closes the sandbox. */
    override fun onCleared() {
        if (!closed.compareAndSet(false, true)) return
        timerScheduler.close()
        timerExecutor.close()
        today.onCleared()
        editor.onCleared()
        management.onCleared()
        invalidations.close()
        // Drain UI writes first, then stop timers and close Room off the Android main thread.
        Thread({
            try {
                listOf(todayWorker, editorWorker, managementWorker).forEach(::drain)
                timerWorker.submit {
                    val remaining = timerStore.all()
                    database.runInTransaction { remaining.forEach { timerStore.delete(it.id) } }
                    timers.executionCommitted(remaining)
                }.get()
            } catch (error: Exception) {
                logger.error("Session", "Could not finish sandbox timer cleanup", error)
            } finally {
                timerWorker.shutdown()
                drain(timerWorker)
                database.close()
                databaseWorker.shutdown()
                drain(databaseWorker)
                sandbox.dispose()
            }
        }, "card-prototype-close").apply { isDaemon = true; start() }
    }

    private fun worker(name: String): ExecutorService = Executors.newSingleThreadExecutor { command ->
        Thread(command, "card-prototype-$name").apply { isDaemon = true }
    }
    private fun drain(executor: ExecutorService) {
        while (!executor.awaitTermination(1, TimeUnit.SECONDS)) { /* The small sandbox queue drains. */ }
    }

    companion object { val SCENARIOS: List<String> = listOf("training", "routine", "stress", "list") }
}

/** Stable fixture definitions are shared by both renderers; edits still execute real use cases. */
object CardPrototypeFixtures {
    fun definition(scenario: String): TaskDefinition {
        val steps = when (scenario) {
            "training" -> listOf(
                step("Rudern", StepAmount.setsReps(3, 12), "40 kg\nSitz 7", RestTimerPolicy.custom(30)),
                step("Liegestütze", StepAmount.repetitions(20), "Ruhig absenken"),
                step("Planke", StepAmount.duration(45), "Bauch fest"),
                step("Dehnen", StepAmount.none(), "Hüfte und Waden"),
                step("Kniebeugen", StepAmount.setsReps(3, 15), "20 kg"),
                step("Wasser trinken"), step("Duschen"), step("Tasche packen"),
            )
            "routine" -> listOf("Zähne putzen", "Duschen", "Haare waschen", "Nasenhaare",
                "Rasieren", "Peeling", "Nägel schneiden", "Gesicht eincremen",
                "Kaffee vorbereiten", "Frühstücken", "Tasche packen", "Fenster schließen")
                .mapIndexed { index, title -> step(title, if (index == 1) StepAmount.duration(60)
                    else StepAmount.none(), if (index == 4) "Langsam und vorsichtig" else "") }
            "stress" -> listOf(step("Ausdauerzirkel", StepAmount.setsReps(40, 12),
                "Lange Notiz mit mehreren Zeilen\nBeide Hände fest am Griff", RestTimerPolicy.off())) +
                (1..23).map { index -> step("Übung $index mit einem längeren Namen",
                    when (index % 4) {
                        0 -> StepAmount.none()
                        1 -> StepAmount.repetitions(25)
                        2 -> StepAmount.duration(30)
                        else -> StepAmount.setsReps(3, 12)
                    }, if (index % 3 == 0) "Sitz ${index + 2}, 25 kg" else "") }
            else -> throw IllegalArgumentException("Unknown card scenario: $scenario")
        }
        return TaskDefinition(when (scenario) {
            "training" -> "Training"
            "routine" -> "Morgenroutine"
            else -> "Training mit vielen Schritten"
        }, 30, TaskSlot.MORNING, Recurrence.DAILY, 1, 0, TimeOfDay.MORNING.bit,
            TaskBoundKind.FOREVER, null, null, null, null, "",
            steps.mapIndexed { index, step -> TaskStepDefinition(null, index, step.text, 0, 0,
                step.prescription, step.note, StepActivationKind.SCHEDULED) })
    }

    private fun step(title: String, amount: StepAmount = StepAmount.none(), note: String = "",
                     rest: RestTimerPolicy = RestTimerPolicy.forAmount(amount)) =
        TaskStepDefinition(null, 0, title, 0, 0, StepPrescription(amount, rest), note,
            StepActivationKind.SCHEDULED)
}

/** UiPreferences asks for applicationContext; retain the wrapper at that boundary too. */
private class PrototypeContext(base: Context) : ContextWrapper(base) {
    private val token = "card-prototype-${UUID.randomUUID()}"
    private val preferenceNames = linkedSetOf<String>()
    private val cache = File(base.cacheDir, token).apply { mkdirs() }
    override fun getApplicationContext(): Context = this
    override fun getCacheDir(): File = cache
    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        val isolated = "$token-$name"
        synchronized(preferenceNames) { preferenceNames.add(isolated) }
        return baseContext.getSharedPreferences(isolated, mode)
    }
    fun dispose() {
        synchronized(preferenceNames) { preferenceNames.forEach(baseContext::deleteSharedPreferences) }
        cache.deleteRecursively()
    }
}

/** Session-local wakeups never enter the product receiver or open its persistent database. */
private class PrototypeTimerScheduler(private val handler: Handler) : TimerScheduler {
    var onDue: ((TimerSession) -> Unit)? = null
    private val callbacks = linkedMapOf<String, Runnable>()
    private var closed = false
    @Synchronized override fun schedule(session: TimerSession): Boolean {
        if (closed) return false
        cancel(session)
        val callback = Runnable {
            synchronized(this) {
                if (!closed) { callbacks.remove(session.id); onDue?.invoke(session) }
            }
        }
        callbacks[session.id] = callback
        handler.postDelayed(callback, maxOf(0L, session.targetElapsedRealtime - SystemClock.elapsedRealtime()))
        return false // This foreground experiment intentionally owns no exact Android alarm.
    }
    @Synchronized override fun cancel(session: TimerSession) {
        callbacks.remove(session.id)?.let(handler::removeCallbacks)
    }
    override fun exactAlarmsAvailable(): Boolean = false
    @Synchronized fun close() {
        closed = true
        callbacks.values.forEach(handler::removeCallbacks)
        callbacks.clear()
        onDue = null
    }
}
