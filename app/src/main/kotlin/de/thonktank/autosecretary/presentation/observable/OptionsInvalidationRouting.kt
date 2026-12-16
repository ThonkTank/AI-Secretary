package de.thonktank.autosecretary.presentation.observable

import java.util.function.BooleanSupplier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter

/** Routes only options-owned projections out of the shared dashboard invalidation stream. */
class OptionsInvalidationRouting internal constructor(
    dashboardChanges: Flow<PresentationInvalidation>,
    calendarExpired: BooleanSupplier = BooleanSupplier { false },
) {
    constructor(
        invalidations: PresentationInvalidationSource,
        calendarExpired: BooleanSupplier,
    ) : this(invalidations.dashboardChanges, calendarExpired)

    val appearanceChanges: Flow<PresentationInvalidation> =
        dashboardChanges.filter { event ->
            event.cause == PresentationInvalidationCause.INITIAL ||
                event.cause == PresentationInvalidationCause.DISPLAY_PREFERENCES ||
                event.cause == PresentationInvalidationCause.CLOCK
        }

    val calendarChanges: Flow<PresentationInvalidation> =
        dashboardChanges.filter { event ->
            event.cause == PresentationInvalidationCause.INITIAL ||
                event.cause == PresentationInvalidationCause.CALENDAR ||
                event.cause == PresentationInvalidationCause.CALENDAR_POLICY ||
                (event.cause == PresentationInvalidationCause.CLOCK && calendarExpired.asBoolean)
        }
}
