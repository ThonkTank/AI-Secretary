package de.thonktank.autosecretary.presentation.today;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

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
    /** The day queue, independent of the selected scope. */
    public final List<OpenTask> openTasks;
    /** Ordered executions of the current scope before catalog filters. */
    public final List<OpenTask> executions;
    public final List<HiddenTask> hiddenTasks;

    private final TaskExecutions tasks;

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
        if (xpProgress == null || completedToday == null || flowRuns == null)
            throw new IllegalArgumentException("Today projection is required");
        this.xpProgress = xpProgress;
        this.completedToday = Collections.unmodifiableList(new ArrayList<>(completedToday));
        this.flowRuns = Collections.unmodifiableList(new ArrayList<>(flowRuns));
        tasks = new TaskExecutions(openTasks, otherTasks);
        this.openTasks = tasks.today;
        executions = tasks.today;
        this.hiddenTasks = Collections.unmodifiableList(new ArrayList<>(hiddenTasks));
    }

    /** Count distinct executions before filtering, including other slots of the same task. */
    public boolean multipleExecutions(String taskId) {
        return tasks.multiple(taskId, scope);
    }

    public OpenTask execution(String key, TaskListScope scope) {
        return tasks.find(key, scope);
    }

    /** Selection and calendar updates share the immutable execution snapshot. */
    private TodayUiModel(TodayUiModel source, TaskListScope scope, FocusTaskUiModel focus,
                         List<CalendarEventSnapshot> calendar) {
        this.scope = java.util.Objects.requireNonNull(scope);
        this.focus = focus;
        this.calendar = Collections.unmodifiableList(java.util.Objects.requireNonNull(calendar));
        xpProgress = source.xpProgress;
        completedToday = source.completedToday;
        flowRuns = source.flowRuns;
        openTasks = source.openTasks;
        hiddenTasks = source.hiddenTasks;
        tasks = source.tasks;
        executions = scope == TaskListScope.ALL ? tasks.all : tasks.today;
    }

    public TodayUiModel withCalendar(List<CalendarEventSnapshot> events) {
        if (events == calendar) return this;
        if (events.isEmpty() && calendar.isEmpty()) return this;
        List<CalendarEventSnapshot> scheduled = new ArrayList<>(java.util.Objects.requireNonNull(events));
        Comparator<CalendarEventSnapshot> order = Comparator.comparingInt(event -> event.minuteOfDay);
        boolean ordered = true;
        for (int index = 1; index < scheduled.size(); index++) {
            if (order.compare(scheduled.get(index - 1), scheduled.get(index)) > 0) {
                ordered = false;
                break;
            }
        }
        if (!ordered) scheduled.sort(order);
        return withCalendarSnapshot(Collections.unmodifiableList(scheduled));
    }

    /**
     * Attaches an already immutable, canonically ordered calendar snapshot without copying it.
     * CalendarResult owns the single defensive copy at the provider boundary.
     */
    public TodayUiModel withCalendarSnapshot(List<CalendarEventSnapshot> events) {
        if (events == calendar) return this;
        if (events.isEmpty() && calendar.isEmpty()) return this;
        return new TodayUiModel(this, scope, focus,
                java.util.Objects.requireNonNull(events));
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
