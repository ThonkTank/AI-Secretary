package de.thonktank.autosecretary.presentation.observable

import de.thonktank.autosecretary.calendar.CalendarPolicy
import de.thonktank.autosecretary.data.observable.CalendarInvalidationSource
import de.thonktank.autosecretary.data.observable.ClockInvalidationSource
import de.thonktank.autosecretary.data.observable.ClockSnapshot
import de.thonktank.autosecretary.data.observable.DatabaseInvalidationSource
import de.thonktank.autosecretary.data.observable.PreferenceInvalidationSource
import de.thonktank.autosecretary.data.preferences.DisplayPreferences
import java.io.Closeable
import java.util.concurrent.Executor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.shareIn

enum class PresentationInvalidationTarget {
    DASHBOARD,
    CATALOG,
    WIDGETS,
    FLOW_RUNS,
}

enum class PresentationInvalidationCause {
    INITIAL,
    DATABASE,
    CALENDAR,
    DISPLAY_PREFERENCES,
    CALENDAR_POLICY,
    CLOCK,
    WIDGET_HOST,
}

/** One typed reason to recompute one or more presentation projections. */
data class PresentationInvalidation(
    val cause: PresentationInvalidationCause,
    val targets: Set<PresentationInvalidationTarget>,
    val changedTables: Set<String> = emptySet(),
    val displayPreferences: DisplayPreferences? = null,
    val calendarPolicy: CalendarPolicy? = null,
    val clock: ClockSnapshot? = null,
) {
    companion object {
        internal fun initial(target: PresentationInvalidationTarget) = PresentationInvalidation(
            cause = PresentationInvalidationCause.INITIAL,
            targets = setOf(target),
        )
    }
}

/**
 * Process-local presentation invalidations shared by every active consumer.
 *
 * The underlying cold sources are subscribed at most once and only while at least one target
 * flow is collected. Every target flow owns its initial impulse, independent of shared history.
 */
class PresentationInvalidationSource internal constructor(
    databaseChanges: Flow<Set<String>>,
    calendarChanges: Flow<Unit>,
    displayPreferenceChanges: Flow<DisplayPreferences>,
    calendarPolicyChanges: Flow<CalendarPolicy>,
    clockChanges: Flow<ClockSnapshot>,
    currentClock: () -> ClockSnapshot,
    sharingDispatcher: CoroutineDispatcher,
) : Closeable {
    constructor(
        databaseInvalidations: DatabaseInvalidationSource,
        calendarInvalidations: CalendarInvalidationSource,
        preferenceInvalidations: PreferenceInvalidationSource,
        clockInvalidations: ClockInvalidationSource,
    ) : this(
        databaseChanges = databaseInvalidations.changes,
        calendarChanges = calendarInvalidations.changes,
        displayPreferenceChanges = preferenceInvalidations.displayPreferences,
        calendarPolicyChanges = preferenceInvalidations.calendarPolicy,
        clockChanges = clockInvalidations.changes,
        currentClock = clockInvalidations::currentSnapshot,
        sharingDispatcher = Dispatchers.Default,
    )

    /** Deterministic Java-friendly construction for tests without changing source ownership. */
    constructor(
        databaseInvalidations: DatabaseInvalidationSource,
        calendarInvalidations: CalendarInvalidationSource,
        preferenceInvalidations: PreferenceInvalidationSource,
        clockInvalidations: ClockInvalidationSource,
        sharingExecutor: Executor,
    ) : this(
        databaseChanges = databaseInvalidations.changes,
        calendarChanges = calendarInvalidations.changes,
        displayPreferenceChanges = preferenceInvalidations.displayPreferences,
        calendarPolicyChanges = preferenceInvalidations.calendarPolicy,
        clockChanges = clockInvalidations.changes,
        currentClock = clockInvalidations::currentSnapshot,
        sharingDispatcher = sharingExecutor.asCoroutineDispatcher(),
    )

    private val scope = CoroutineScope(SupervisorJob() + sharingDispatcher)
    private val closed = CompletableDeferred<Unit>()
    private val widgetHostChanges = MutableSharedFlow<PresentationInvalidation>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private val shared = merge(
        databaseChanges.map { tables ->
            PresentationInvalidation(
                cause = PresentationInvalidationCause.DATABASE,
                targets = databaseTargets(tables),
                changedTables = tables,
            )
        },
        calendarChanges.map {
            PresentationInvalidation(
                cause = PresentationInvalidationCause.CALENDAR,
                targets = DASHBOARD_AND_WIDGETS,
            )
        },
        displayPreferenceChanges.map { preferences ->
            PresentationInvalidation(
                cause = PresentationInvalidationCause.DISPLAY_PREFERENCES,
                targets = DASHBOARD_AND_WIDGETS,
                displayPreferences = preferences,
            )
        },
        calendarPolicyChanges.map { policy ->
            PresentationInvalidation(
                cause = PresentationInvalidationCause.CALENDAR_POLICY,
                targets = DASHBOARD_AND_WIDGETS,
                calendarPolicy = policy,
            )
        },
        clockChanges.map { snapshot ->
            PresentationInvalidation(
                cause = PresentationInvalidationCause.CLOCK,
                targets = CLOCK_TARGETS,
                clock = snapshot,
            )
        },
    ).shareIn(
        scope = scope,
        started = SharingStarted.WhileSubscribed(
            stopTimeoutMillis = 0,
            replayExpirationMillis = 0,
        ),
        replay = 0,
    )

    val dashboardChanges: Flow<PresentationInvalidation> = forTarget(
        PresentationInvalidationTarget.DASHBOARD,
    )
    val catalogChanges: Flow<PresentationInvalidation> = forTarget(
        PresentationInvalidationTarget.CATALOG,
    )
    // Preparation and the interruptible read share one instant, including on host changes.
    val widgetChanges = forTarget(PresentationInvalidationTarget.WIDGETS).map { event ->
        if (event.clock != null) event else event.copy(clock = currentClock())
    }
    val flowRunChanges: Flow<PresentationInvalidation> = forTarget(
        PresentationInvalidationTarget.FLOW_RUNS,
    )

    /** Requests a fresh widget projection for provider lifecycle or size changes. */
    fun materializeWidgetHostChange() {
        widgetHostChanges.tryEmit(
            PresentationInvalidation(
                cause = PresentationInvalidationCause.WIDGET_HOST,
                targets = setOf(PresentationInvalidationTarget.WIDGETS),
            ),
        )
    }

    private fun forTarget(
        target: PresentationInvalidationTarget,
    ): Flow<PresentationInvalidation> = channelFlow {
        val initialDelivered = CompletableDeferred<Unit>()
        fun subscribe(events: Flow<PresentationInvalidation>) = launch(start = CoroutineStart.UNDISPATCHED) {
            events.collect { event ->
                initialDelivered.await()
                send(event)
            }
        }
        val sharedCollection = subscribe(shared.filter { target in it.targets })
        // A resize after INITIAL must reach the widget even while shareIn is still starting.
        val hostCollection = if (target == PresentationInvalidationTarget.WIDGETS)
            subscribe(widgetHostChanges) else null
        send(PresentationInvalidation.initial(target))
        initialDelivered.complete(Unit)
        closed.await()
        hostCollection?.cancelAndJoin()
        sharedCollection.cancelAndJoin()
    }

    override fun close() {
        closed.complete(Unit)
        scope.cancel()
    }

    private companion object {
        // A catalog item is composed only of its task, step templates and schedule.
        val catalogTables = setOf("tasks", "task_steps", "task_schedule_entries")

        // The monitor shows active execution snapshots plus current task and resource names.
        val runTables = setOf("tasks", "capacity_resources", "step_flow_runs", "flow_run_steps",
            "flow_run_edges", "flow_run_resources")

        // Widgets display the queue, step states and flow offers. XP and result details
        // change the dashboard independently of that queue.
        val dashboardOnlyTables = setOf("stats", "combo_progress", "reward_bookings",
            "repetition_results")

        fun databaseTargets(tables: Set<String>) = buildSet {
            add(PresentationInvalidationTarget.DASHBOARD)
            if (tables.any { it !in dashboardOnlyTables }) add(PresentationInvalidationTarget.WIDGETS)
            if (tables.any { it in catalogTables }) add(PresentationInvalidationTarget.CATALOG)
            if (tables.any { it in runTables }) add(PresentationInvalidationTarget.FLOW_RUNS)
        }

        val DASHBOARD_AND_WIDGETS = setOf(
            PresentationInvalidationTarget.DASHBOARD,
            PresentationInvalidationTarget.WIDGETS,
        )
        val CLOCK_TARGETS = DASHBOARD_AND_WIDGETS + PresentationInvalidationTarget.FLOW_RUNS
    }
}
