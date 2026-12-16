package de.thonktank.autosecretary.presentation.observable

import de.thonktank.autosecretary.data.observable.ClockInvalidationReason
import java.time.LocalDate
import java.util.function.BooleanSupplier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.mapNotNull

fun interface LoadedDashboardDate {
    fun get(): LocalDate?
}

/** Separates projection work from cheap appearance updates without losing day-boundary reads. */
class DashboardInvalidationRouting internal constructor(
    dashboardChanges: Flow<PresentationInvalidation>,
    loadedDate: LoadedDashboardDate,
    calendarExpired: BooleanSupplier = BooleanSupplier { false },
) {
    constructor(
        invalidations: PresentationInvalidationSource,
        loadedDate: LoadedDashboardDate,
        calendarExpired: BooleanSupplier,
    ) : this(invalidations.dashboardChanges, loadedDate, calendarExpired)

    val contentChanges: Flow<PresentationInvalidation> = dashboardChanges.mapNotNull { event ->
        when {
            requiresContentRead(event, loadedDate.get()) -> event
            event.cause == PresentationInvalidationCause.CLOCK && calendarExpired.asBoolean ->
                event.copy(cause = PresentationInvalidationCause.CALENDAR)
            else -> null
        }
    }

    val appearanceChanges: Flow<PresentationInvalidation> = dashboardChanges.filter { event ->
        event.cause == PresentationInvalidationCause.DISPLAY_PREFERENCES ||
            event.cause == PresentationInvalidationCause.CLOCK
    }

    val todayPreferenceChanges: Flow<PresentationInvalidation> = dashboardChanges.filter { event ->
        event.cause == PresentationInvalidationCause.DISPLAY_PREFERENCES
    }

    internal companion object {
        fun requiresContentRead(
            event: PresentationInvalidation,
            loadedDate: LocalDate?,
        ): Boolean = when (event.cause) {
            PresentationInvalidationCause.INITIAL,
            PresentationInvalidationCause.DATABASE,
            PresentationInvalidationCause.CALENDAR,
            PresentationInvalidationCause.CALENDAR_POLICY,
            -> true
            PresentationInvalidationCause.DISPLAY_PREFERENCES -> false
            PresentationInvalidationCause.WIDGET_HOST -> false
            PresentationInvalidationCause.CLOCK -> {
                val snapshot = event.clock ?: return true
                snapshot.reason != ClockInvalidationReason.MINUTE_TICK ||
                    loadedDate == null || snapshot.date != loadedDate
            }
        }
    }
}
