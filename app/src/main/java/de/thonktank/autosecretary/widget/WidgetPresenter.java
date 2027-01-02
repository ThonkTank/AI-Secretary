package de.thonktank.autosecretary.widget;

import android.content.Context;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import de.thonktank.autosecretary.calendar.CalendarResult;
import de.thonktank.autosecretary.AppContainer;
import de.thonktank.autosecretary.data.observable.ClockSnapshot;
import de.thonktank.autosecretary.presentation.observable.DayRefresh;
import de.thonktank.autosecretary.presentation.today.CalendarEventSnapshot;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.WidgetSizeClassifier;

public final class WidgetPresenter {
    public static final class CycleData {
        final WidgetDashboardUiModel dashboard;
        final WidgetUiModel.CalendarItem calendar;
        final DayPalette palette;

        public CycleData(WidgetDashboardUiModel dashboard, CalendarResult calendar,
                         DayPalette palette, Instant now) {
            this.dashboard = dashboard;
            this.calendar = nextCalendar(calendar, now);
            this.palette = palette;
        }

        /** A projection without calendar access needs no clock to select an event. */
        public CycleData(WidgetDashboardUiModel dashboard, CalendarResult.PermissionMissing denied,
                         DayPalette palette) {
            this.dashboard = dashboard;
            this.calendar = nextCalendar(denied, Instant.EPOCH);
            this.palette = palette;
        }
    }

    private final Context context;
    private final AppContainer container;
    private final WidgetContentReader contents;

    public WidgetPresenter(Context context, AppContainer container) {
        this.context = context.getApplicationContext();
        this.container = container;
        contents = container == null ? null : new WidgetContentReader(container.currentDay::prepareDate,
                container.today.loadDashboard::focus, container.calendar::loadToday,
                new WidgetDashboardMapper(container.texts),
                context.getString(R.string.calendar_error));
    }

    public WidgetPresenter(Context context) {
        this(context, null);
    }

    public void prepare(DayRefresh refresh) {
        ClockSnapshot snapshot = Objects.requireNonNull(refresh.getClock());
        contents.prepare(refresh.getDashboard(), snapshot.getDate(), snapshot.getEpochMillis());
    }

    public CycleData load(DayRefresh refresh) {
        ClockSnapshot snapshot = Objects.requireNonNull(refresh.getClock());
        return contents.loadPrepared(palette(snapshot), Instant.ofEpochMilli(snapshot.getEpochMillis()));
    }

    private DayPalette palette(ClockSnapshot snapshot) {
        DayPalette.Mode mode = DayPalette.Mode.valueOf(container.uiPreferences.themeMode().name());
        return DayPalette.at(snapshot.getTime(), mode);
    }

    public WidgetUiModel present(CycleData data, WidgetSizeClassifier.Size size) {
        WidgetTaskUiModel focus = data.dashboard.focus;
        if (focus == null) return empty(data.palette, size,
                supportsCalendar(size) && data.calendar != null && data.calendar.status
                        ? data.calendar : null);
        List<WidgetStepUiModel> steps = new ArrayList<>();
        if (size != WidgetSizeClassifier.Size.SMALL) {
            for (int i = 0; i < Math.min(3, focus.steps.size()); i++) {
                steps.add(focus.steps.get(i));
            }
        }
        List<Boolean> progress = new ArrayList<>();
        for (int i = 0; i < Math.min(3, focus.steps.size()); i++)
            progress.add(focus.steps.get(i).done);
        String after = size == WidgetSizeClassifier.Size.LARGE
                ? data.dashboard.afterTitle : null;
        WidgetUiModel.CalendarItem calendar = supportsCalendar(size)
                ? data.calendar : null;
        WidgetUiModel.PrimaryAction action = size == WidgetSizeClassifier.Size.LARGE
                ? WidgetUiModel.PrimaryAction.NONE
                : focus.requiresApp ? WidgetUiModel.PrimaryAction.OPEN_APP
                : focus.terminalCondition ? WidgetUiModel.PrimaryAction.CONFIRM_CLOSE
                : WidgetUiModel.PrimaryAction.COMPLETE_OCCURRENCE;
        String actionId = focus.terminalCondition ? focus.taskId : focus.itemId;
        return new WidgetUiModel(size, data.palette,
                context.getString(focus.overdue ? R.string.marker_overdue : R.string.marker_now),
                focus.title, focus.overdue, false, steps, progress,
                Math.max(0, focus.steps.size() - 3), after, calendar, action, actionId,
                size == WidgetSizeClassifier.Size.LARGE ? null : focus.primaryActionLabel,
                size == WidgetSizeClassifier.Size.LARGE, focus.title);
    }

    private WidgetUiModel empty(DayPalette palette, WidgetSizeClassifier.Size size,
                                WidgetUiModel.CalendarItem calendar) {
        return new WidgetUiModel(size, palette, context.getString(R.string.nav_today),
                context.getString(R.string.widget_empty_title), false, true,
                Collections.emptyList(), Collections.emptyList(), 0, null, calendar,
                size == WidgetSizeClassifier.Size.LARGE ? WidgetUiModel.PrimaryAction.NONE
                        : WidgetUiModel.PrimaryAction.OPEN_EDITOR,
                null, size == WidgetSizeClassifier.Size.LARGE ? null
                        : context.getString(R.string.action_add_task),
                size == WidgetSizeClassifier.Size.LARGE, "");
    }

    private static boolean supportsCalendar(WidgetSizeClassifier.Size size) {
        return size == WidgetSizeClassifier.Size.TALL || size == WidgetSizeClassifier.Size.LARGE;
    }

    private static WidgetUiModel.CalendarItem nextCalendar(CalendarResult result, Instant now) {
        Instant minute = now.truncatedTo(ChronoUnit.MINUTES);
        CalendarEventSnapshot next = null;
        for (CalendarEventSnapshot event : result.displayEvents()) {
            if (event.start == null) {
                if (next == null) next = event;
                break;
            }
            if (event.start.isBefore(minute)) continue;
            // Local timeline order can differ from instant order when clocks fall back.
            if (next == null || event.start.isBefore(next.start)) next = event;
        }
        return next == null ? null : new WidgetUiModel.CalendarItem(next.calendarKey, next.time,
                next.title, next.status);
    }
}
