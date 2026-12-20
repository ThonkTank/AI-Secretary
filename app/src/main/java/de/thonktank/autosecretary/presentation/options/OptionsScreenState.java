package de.thonktank.autosecretary.presentation.options;

import androidx.annotation.Nullable;

import de.thonktank.autosecretary.presentation.PendingRequests;

import de.thonktank.autosecretary.CalendarPermissionStatus;
import de.thonktank.autosecretary.CalendarUiState;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.data.preferences.FocusStepLimit;
import de.thonktank.autosecretary.data.preferences.UiThemeMode;
import de.thonktank.autosecretary.update.presentation.UpdateUiState;
import de.thonktank.autosecretary.domain.model.ComboPolicy;

import java.util.List;

/** Complete atomic render state for the options and updater screen. */
public final class OptionsScreenState {
    public final DayPalette palette;
    public final UiThemeMode themeMode;
    public final FocusStepLimit focusStepLimit;
    public final int restTimerDefaultSeconds;
    public final ComboPolicy comboPolicy;
    public final CalendarPermissionStatus calendarPermission;
    public final CalendarUiState calendar;
    public final UpdateUiState update;
    public final PendingRequests<OptionsRequest> requests;

    public OptionsScreenState(DayPalette palette, UiThemeMode themeMode,
                              FocusStepLimit focusStepLimit, int restTimerDefaultSeconds,
                              CalendarPermissionStatus calendarPermission,
                              CalendarUiState calendar, UpdateUiState update,
                              List<OptionsRequest> requests) {
        this(palette, themeMode, focusStepLimit, restTimerDefaultSeconds,
                ComboPolicy.defaults(), calendarPermission, calendar, update, requests);
    }

    public OptionsScreenState(DayPalette palette, UiThemeMode themeMode,
                              FocusStepLimit focusStepLimit, int restTimerDefaultSeconds,
                              ComboPolicy comboPolicy,
                              CalendarPermissionStatus calendarPermission,
                              CalendarUiState calendar, UpdateUiState update,
                              List<OptionsRequest> requests) {
        if (palette == null || themeMode == null || focusStepLimit == null
                || restTimerDefaultSeconds < 1
                || comboPolicy == null || calendarPermission == null || calendar == null || update == null
                || requests == null)
            throw new IllegalArgumentException("Complete options state is required");
        this.palette = palette;
        this.themeMode = themeMode;
        this.focusStepLimit = focusStepLimit;
        this.restTimerDefaultSeconds = restTimerDefaultSeconds;
        this.comboPolicy = comboPolicy;
        this.calendarPermission = calendarPermission;
        this.calendar = calendar;
        this.update = update;
        this.requests = PendingRequests.copyOf(requests);
    }

    public OptionsScreenState withAppearance(DayPalette palette, UiThemeMode theme,
                                             FocusStepLimit limit, int restTimerDefaultSeconds,
                                             ComboPolicy comboPolicy) {
        return new OptionsScreenState(palette, theme, limit, restTimerDefaultSeconds, comboPolicy,
                calendarPermission, calendar, update, requests);
    }
    public OptionsScreenState withPermission(CalendarPermissionStatus permission) {
        return new OptionsScreenState(palette, themeMode, focusStepLimit,
                restTimerDefaultSeconds, comboPolicy, permission, calendar, update, requests);
    }
    public OptionsScreenState withCalendar(CalendarUiState value) {
        return new OptionsScreenState(palette, themeMode, focusStepLimit,
                restTimerDefaultSeconds, comboPolicy, calendarPermission, value, update, requests);
    }
    public OptionsScreenState withUpdate(UpdateUiState value) {
        return new OptionsScreenState(palette, themeMode, focusStepLimit,
                restTimerDefaultSeconds, comboPolicy, calendarPermission, calendar, value, requests);
    }

    @Nullable public OptionsRequest firstRequest() {
        return requests.first();
    }
    @Nullable public OptionsRequest request(String id) {
        return requests.find(id);
    }
    OptionsScreenState withRequests(PendingRequests<OptionsRequest> value) {
        if (requests == value) return this;
        return new OptionsScreenState(palette, themeMode, focusStepLimit,
                restTimerDefaultSeconds, comboPolicy, calendarPermission, calendar, update, value);
    }
}
