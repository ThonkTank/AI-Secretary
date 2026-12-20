package de.thonktank.autosecretary.presentation.observable

import de.thonktank.autosecretary.data.observable.ClockSnapshot
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Work still needed by one day projection after routing. The latest signal owns the clock. */
data class DayRefresh(
    val clock: ClockSnapshot?,
    val dashboard: Boolean,
    val calendar: Boolean,
) {
    internal fun merge(next: DayRefresh) = DayRefresh(
        next.clock,
        dashboard || next.dashboard,
        calendar || next.calendar,
    )

    companion object {
        @JvmStatic
        fun today(event: PresentationInvalidation) = DayRefresh(
            event.clock,
            event.cause != PresentationInvalidationCause.CALENDAR &&
                event.cause != PresentationInvalidationCause.CALENDAR_POLICY,
            event.cause != PresentationInvalidationCause.DATABASE,
        )

        @JvmStatic
        fun widget(event: PresentationInvalidation) = DayRefresh(
            event.clock,
            refreshWidgetDashboard(event.cause),
            true,
        )

        @JvmStatic
        fun refreshWidgetDashboard(cause: PresentationInvalidationCause) =
            cause == PresentationInvalidationCause.INITIAL || cause == PresentationInvalidationCause.DATABASE

        @JvmStatic
        fun <O> observe(
            events: Flow<PresentationInvalidation>,
            route: (PresentationInvalidation) -> DayRefresh,
            worker: Executor,
            collectionExecutor: Executor?,
            prepare: LatestReadPreparation<DayRefresh>,
            read: LatestRead<DayRefresh, O>,
            publish: LatestReadPublication<O>,
            failure: LatestReadFailure,
        ) = LatestReadPipeline.prepared(
            events.map(route), worker, collectionExecutor, prepare, read, publish, failure,
            merge = DayRefresh::merge,
        )
    }
}
