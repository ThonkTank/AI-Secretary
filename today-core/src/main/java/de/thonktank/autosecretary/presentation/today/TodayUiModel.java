package de.thonktank.autosecretary.presentation.today;


import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;

/** Today projection with an optional expanded task in the open timeline. */
public final class TodayUiModel {
    public final XpProgress xpProgress;
    public final FocusTaskUiModel focus;
    public final List<TimelineItemUiModel> timeline;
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
            this.hasDeferredSteps = hasDeferredSteps;
            this.scheduledOn = scheduledOn;
            this.tomorrow = tomorrow;
            this.row = row;
            this.detail = detail;
        }
    }

    public TodayUiModel(XpProgress xpProgress, FocusTaskUiModel focus,
                        List<TimelineItemUiModel> timeline,
                        List<CompletedTaskUiModel> completedToday) {
        this(xpProgress, focus, timeline, completedToday, Collections.emptyList());
    }

    public TodayUiModel(XpProgress xpProgress, FocusTaskUiModel focus,
                        List<TimelineItemUiModel> timeline,
                        List<CompletedTaskUiModel> completedToday,
                        List<FlowRunSummary> flowRuns) {
        this(xpProgress, focus, timeline, completedToday, flowRuns,
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }

    /** The ordered executions are the sole source of timeline rows in a selectable overview. */
    public static TodayUiModel overview(XpProgress xp, List<CompletedTaskUiModel> completed,
                                        List<FlowRunSummary> runs, List<OpenTask> open,
                                        List<TimelineTaskUiModel> hidden, List<OpenTask> other) {
        List<TimelineItemUiModel> timeline = new ArrayList<>(open.size());
        for (var task : open) timeline.add(TimelineItemUiModel.task(task.row));
        return new TodayUiModel(xp, null, timeline, completed, runs, open, hidden, other);
    }

    private TodayUiModel(XpProgress xpProgress, FocusTaskUiModel focus,
                         List<TimelineItemUiModel> timeline, List<CompletedTaskUiModel> completedToday,
                         List<FlowRunSummary> flowRuns, List<OpenTask> openTasks,
                         List<TimelineTaskUiModel> hiddenTasks, List<OpenTask> otherTasks) {
        this.otherTasks = Collections.unmodifiableList(new ArrayList<>(otherTasks));
        if (xpProgress == null || timeline == null || completedToday == null || flowRuns == null)
            throw new IllegalArgumentException("Today projection is required");
        this.xpProgress = xpProgress;
        this.focus = focus;
        this.timeline = Collections.unmodifiableList(new ArrayList<>(timeline));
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
    private TodayUiModel(TodayUiModel source, FocusTaskUiModel focus, List<TimelineItemUiModel> timeline) {
        this.focus = focus;
        this.timeline = timeline;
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
        List<TimelineItemUiModel> scheduled = new ArrayList<>();
        for (CalendarEventSnapshot event : events) scheduled.add(TimelineItemUiModel.event(event));
        scheduled.sort(Comparator.comparingInt(item -> item.minute));
        List<TimelineItemUiModel> values = new ArrayList<>();
        int nextEvent = 0;
        for (TimelineItemUiModel task : timeline) if (task.task != null) {
            while (nextEvent < scheduled.size() && scheduled.get(nextEvent).minute <= task.minute)
                values.add(scheduled.get(nextEvent++));
            values.add(task);
        }
        values.addAll(scheduled.subList(nextEvent, scheduled.size()));
        return new TodayUiModel(this, focus, Collections.unmodifiableList(values));
    }

    public TodayUiModel select(String selectedKey) {
        return select(selectedKey, false);
    }

    public TodayUiModel select(String selectedKey, boolean all) {
        OpenTask selected = execution(selectedKey, all);
        return withUpdatedFocus(selected == null ? null : selected.detail);
    }

    TodayUiModel withUpdatedFocus(FocusTaskUiModel updatedFocus) {
        return new TodayUiModel(this, updatedFocus, timeline);
    }

    public static TodayUiModel compose(TodayUiModel today, List<CalendarEventSnapshot> events) {
        return today.withCalendar(events);
    }

    public static TodayUiModel empty() {
        return new TodayUiModel(new XpProgress(0), null, Collections.emptyList(),
                Collections.emptyList());
    }
}
