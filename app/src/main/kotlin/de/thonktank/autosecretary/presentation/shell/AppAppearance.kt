package de.thonktank.autosecretary.presentation.shell

import de.thonktank.autosecretary.DayPalette
import de.thonktank.autosecretary.data.observable.ClockInvalidationSource
import de.thonktank.autosecretary.data.preferences.UiPreferences
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidation
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationCause
import de.thonktank.autosecretary.presentation.observable.PresentationInvalidationSource
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** Appearance shared by the shell and independently launched flow screens. */
class AppAppearance(
    private val preferences: UiPreferences,
    private val clock: ClockInvalidationSource,
    invalidations: PresentationInvalidationSource,
) {
    class Snapshot(val palette: DayPalette, val epochMillis: Long)

    val events = invalidations.dashboardChanges.filter { event ->
        event.cause == PresentationInvalidationCause.INITIAL ||
            event.cause == PresentationInvalidationCause.DISPLAY_PREFERENCES ||
            event.cause == PresentationInvalidationCause.CLOCK
    }
    val palettes = events.map { read(it).palette }

    @JvmOverloads
    fun read(event: PresentationInvalidation? = null): Snapshot {
        val themeMode = event?.displayPreferences?.themeMode ?: preferences.themeMode()
        val time = event?.clock ?: clock.currentSnapshot()
        return Snapshot(DayPalette.at(time.time, DayPalette.Mode.valueOf(themeMode.name)), time.epochMillis)
    }
}
