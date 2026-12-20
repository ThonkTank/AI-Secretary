package de.thonktank.autosecretary.presentation.today;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.XpProgress;
import de.thonktank.autosecretary.domain.model.FlowRunSummary;

/** One day of executions and calendar events. Expanding a task leaves both lists intact. */
public final class TodayUiModel {
    public final XpProgress xpProgress;
    public final TaskListScope scope;
    public final FocusTaskUiModel focus;
    public final List<CalendarEventSnapshot> calendar;
    public final List<CompletedTaskUiModel> completedToday;
    public final List<FlowRunSummary> flowRuns;
    public final List<OpenTask> openTasks;
    public final List<OpenTask> otherTasks;
    public final List<HiddenTask> hiddenTasks;

    private final Map<String, OpenTask> todayByKey;
    private final Map<String, OpenTask> alternatives;

    public static final class HiddenTask {
        public final TodayItemTarget item;
        public final String title;
        public final TaskSlot slot;

        public HiddenTask(TodayItemTarget item, String title, TaskSlot slot) {
            this.item = item;
            this.title = title;
            this.slot = slot;
        }
    }

    public static final class OpenTask {
        public final TimelineTaskUiModel row;
        public final FocusTaskUiModel detail;

        public final LocalDate scheduledOn;
        public final boolean tomorrow;
        public final boolean hasDeferredSteps;

        public String key() { return row.actionTarget.item.key(); }

        public OpenTask(FocusTaskUiModel detail) {
            this(detail, detail.actionTarget.slot, "", null, false, false);
        }

        public OpenTask(FocusTaskUiModel detail, TaskSlot displaySlot, String softTime,
                        LocalDate scheduledOn, boolean tomorrow, boolean hasDeferredSteps) {
            row = new TimelineTaskUiModel(detail, displaySlot, softTime);
            this.hasDeferredSteps = hasDeferredSteps;
            this.scheduledOn = scheduledOn;
            this.tomorrow = tomorrow;
            this.detail = detail;
        }
    }

    public static TodayUiModel overview(XpProgress xp, List<CompletedTaskUiModel> completed,
                                        List<FlowRunSummary> runs, List<OpenTask> open,
                                        List<HiddenTask> hidden, List<OpenTask> other) {
        return new TodayUiModel(xp, completed, runs, open, hidden, other);
    }

    private TodayUiModel(XpProgress xpProgress, List<CompletedTaskUiModel> completedToday,
                         List<FlowRunSummary> flowRuns, List<OpenTask> openTasks,
                         List<HiddenTask> hiddenTasks, List<OpenTask> otherTasks) {
        scope = TaskListScope.TODAY;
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
    public OpenTask execution(String key, TaskListScope scope) {
        OpenTask full = scope == TaskListScope.ALL ? alternatives.get(key) : null;
        return full != null ? full : todayByKey.get(key);
    }

    /** Selection and calendar updates share the immutable execution snapshot. */
    private TodayUiModel(TodayUiModel source, TaskListScope scope, FocusTaskUiModel focus,
                         List<CalendarEventSnapshot> calendar) {
        this.scope = java.util.Objects.requireNonNull(scope);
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
        return new TodayUiModel(this, scope, focus, Collections.unmodifiableList(scheduled));
    }

    public TodayUiModel select(String selectedKey) {
        return select(selectedKey, scope);
    }

    public TodayUiModel select(String selectedKey, TaskListScope scope) {
        OpenTask selected = execution(selectedKey, scope);
        return new TodayUiModel(this, scope, selected == null ? null : selected.detail, calendar);
    }

    TodayUiModel withUpdatedFocus(FocusTaskUiModel updatedFocus) {
        return new TodayUiModel(this, scope, updatedFocus, calendar);
    }

    public static TodayUiModel empty() {
        return overview(new XpProgress(0), Collections.emptyList(), Collections.emptyList(),
                Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }
}
