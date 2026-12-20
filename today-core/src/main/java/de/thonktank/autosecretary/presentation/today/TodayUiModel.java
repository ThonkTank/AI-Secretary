package de.thonktank.autosecretary.presentation.today;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;

/** One day of executions and calendar events. Expanding a task leaves both lists intact. */
public final class TodayUiModel {
    public final XpProgress xpProgress;
    public final FocusTaskUiModel focus;
    public final List<CalendarEventSnapshot> calendar;
    public final List<CompletedTaskUiModel> completedToday;
    public final List<FlowRunSummary> flowRuns;
    public final List<OpenTask> openTasks;
    public final List<OpenTask> otherTasks;
    public final List<TimelineTaskUiModel> hiddenTasks;

    private final Map<String, OpenTask> todayByKey;
    private final Map<String, OpenTask> alternatives;

    public static final class OpenTask {
        public final TimelineTaskUiModel row;
        public final FocusTaskUiModel detail;

        public final java.time.LocalDate scheduledOn;
        public final boolean tomorrow;
        public final boolean hasDeferredSteps;

        public String key() { return row.actionTarget.item.key(); }

        public OpenTask(TimelineTaskUiModel row, FocusTaskUiModel detail) {
            this(row, detail, null, false);
        }

        public OpenTask(TimelineTaskUiModel row, FocusTaskUiModel detail,
                        java.time.LocalDate scheduledOn, boolean tomorrow) {
            this(row, detail, scheduledOn, tomorrow, false);
        }

        public OpenTask(TimelineTaskUiModel row, FocusTaskUiModel detail,
                        java.time.LocalDate scheduledOn, boolean tomorrow, boolean hasDeferredSteps) {
            if (!row.actionTarget.item.key().equals(detail.actionTarget.item.key()))
                throw new IllegalArgumentException("List row and detail must identify the same execution");
            this.hasDeferredSteps = hasDeferredSteps;
            this.scheduledOn = scheduledOn;
            this.tomorrow = tomorrow;
            this.row = row;
            this.detail = detail;
        }
    }

    public static TodayUiModel overview(XpProgress xp, List<CompletedTaskUiModel> completed,
                                        List<FlowRunSummary> runs, List<OpenTask> open,
                                        List<TimelineTaskUiModel> hidden, List<OpenTask> other) {
        return new TodayUiModel(xp, completed, runs, open, hidden, other);
    }

    private TodayUiModel(XpProgress xpProgress, List<CompletedTaskUiModel> completedToday,
                         List<FlowRunSummary> flowRuns, List<OpenTask> openTasks,
                         List<TimelineTaskUiModel> hiddenTasks, List<OpenTask> otherTasks) {
        focus = null;
        calendar = Collections.emptyList();
        this.otherTasks = Collections.unmodifiableList(new ArrayList<>(otherTasks));
        if (xpProgress == null || completedToday == null || flowRuns == null)
            throw new IllegalArgumentException("Today projection is required");
        this.xpProgress = xpProgress;
        this.completedToday = Collections.unmodifiableList(new ArrayList<>(completedToday));
        this.flowRuns = Collections.unmodifiableList(new ArrayList<>(flowRuns));
        this.openTasks = Collections.unmodifiableList(new ArrayList<>(openTasks));
        this.hiddenTasks = Collections.unmodifiableList(new ArrayList<>(hiddenTasks));
        todayByKey = index(this.openTasks);
        alternatives = index(this.otherTasks);
    }

    private static Map<String, OpenTask> index(List<OpenTask> tasks) {
        Map<String, OpenTask> result = new HashMap<>();
        for (var task : tasks) result.put(task.key(), task);
        return result;
    }

    /** All replaces a partially deferred execution in place and also includes entirely held work. */
    public OpenTask execution(String key, boolean all) {
        OpenTask full = all ? alternatives.get(key) : null;
        return full != null ? full : todayByKey.get(key);
    }

    /** Selection and calendar updates share the immutable execution snapshot. */
    private TodayUiModel(TodayUiModel source, FocusTaskUiModel focus, List<CalendarEventSnapshot> calendar) {
        this.focus = focus;
        this.calendar = calendar;
        xpProgress = source.xpProgress;
        completedToday = source.completedToday;
        flowRuns = source.flowRuns;
        openTasks = source.openTasks;
        hiddenTasks = source.hiddenTasks;
        otherTasks = source.otherTasks;
        todayByKey = source.todayByKey;
        alternatives = source.alternatives;
    }

    public TodayUiModel withCalendar(List<CalendarEventSnapshot> events) {
        if (events.isEmpty() && calendar.isEmpty()) return this;
        var scheduled = new ArrayList<>(events);
        scheduled.sort(Comparator.comparingInt(event -> event.minuteOfDay));
        return new TodayUiModel(this, focus, Collections.unmodifiableList(scheduled));
    }

    public TodayUiModel select(String selectedKey) {
        return select(selectedKey, false);
    }

    public TodayUiModel select(String selectedKey, boolean all) {
        OpenTask selected = execution(selectedKey, all);
        return withUpdatedFocus(selected == null ? null : selected.detail);
    }

    TodayUiModel withUpdatedFocus(FocusTaskUiModel updatedFocus) {
        return new TodayUiModel(this, updatedFocus, calendar);
    }

    public static TodayUiModel empty() {
        return overview(new XpProgress(0), Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }
}
