package de.thonktank.autosecretary.ui.today;

import android.content.Context;
import android.view.ViewGroup;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import de.thonktank.autosecretary.PresentationTrace;
import de.thonktank.autosecretary.RewardAnchorKey;
import de.thonktank.autosecretary.RewardAnchorRegistry;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayItemTarget;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import de.thonktank.autosecretary.AccessibilityRoles;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.UiStyle;
import de.thonktank.autosecretary.presentation.today.TimelineItemUiModel;
import de.thonktank.autosecretary.presentation.today.TimelineTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.ui.leaf.GrainOcclusion;
import de.thonktank.autosecretary.ui.leaf.GrainSpec;
import de.thonktank.autosecretary.ui.leaf.LeafShape;
import de.thonktank.autosecretary.ui.leaf.LeafSurface;
import de.thonktank.autosecretary.ui.leaf.WoodGrainView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import de.thonktank.autosecretary.presentation.management.TaskManagementAction;
import de.thonktank.autosecretary.presentation.management.TaskManagementActionSink;
import de.thonktank.autosecretary.presentation.tasklist.TaskListCatalog;
import de.thonktank.autosecretary.presentation.tasklist.TaskListProjection;

/** Keeps every leaf in the timeline and mounts one reusable step panel below its header. */
public final class TodayOverviewView extends LinearLayout {
    private static final LeafShape LEAF = new LeafShape(6, 28, 6, 22);
    private static final LeafShape REVERSED = new LeafShape(20, 6, 22, 5);
    private static final LeafShape FORWARD = new LeafShape(6, 23, 5, 24);
    private final UiStyle style;
    private final TodayActionSink actions;
    private final ViewportColumn timeline;
    private final ViewportColumn hiddenRows;
    private final TaskRowDrag drag;
    private List<TimelineTaskUiModel> hiddenItems = List.of();
    private final TextView hiddenToggle;
    private final RewardAnchorRegistry rewardAnchors;
    private boolean hiddenExpanded;
    private DayPalette palette;

    public TodayOverviewView(Context context, TodayActionSink actions,
                             RewardAnchorRegistry rewardAnchors) {
        super(context);
        this.actions = actions;
        this.rewardAnchors = rewardAnchors;
        setClipChildren(false);
        style = new UiStyle(context);
        setOrientation(VERTICAL);
        timeline = new ViewportColumn(context);
        drag = new TaskRowDrag(timeline);
        timeline.setClipChildren(false);
        timeline.setId(R.id.dashboard_timeline);
        addView(timeline);
        hiddenToggle = button("", 16);
        hiddenToggle.setGravity(Gravity.CENTER_VERTICAL);
        hiddenToggle.setPadding(style.dp(13), 0, style.dp(13), 0);
        hiddenToggle.setOnClickListener(view -> {
            hiddenExpanded = !hiddenExpanded;
            applyHidden();
        });
        addView(hiddenToggle, new LayoutParams(-1, -2));
        hiddenRows = new ViewportColumn(context);
        addView(hiddenRows);
    }

    private boolean childGestureCancelled;

    @Override public boolean dispatchTouchEvent(android.view.MotionEvent event) {
        if (event.getActionMasked() == android.view.MotionEvent.ACTION_DOWN) childGestureCancelled = false;
        if (drag.hasLift() && !childGestureCancelled) {
            var cancel = android.view.MotionEvent.obtain(event);
            cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
            childGestureCancelled = true;
        }
        if (drag.touch(event)) return true;
        return super.dispatchTouchEvent(event);
    }

    @Override protected void onDetachedFromWindow() {
        drag.cancel();
        super.onDetachedFromWindow();
    }

    private LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(VERTICAL);
        return column;
    }

    public void bind(TodayUiModel dashboard, DayPalette palette) {
        bind(dashboard, palette, TaskListCatalog.empty(), false, false, action -> {});
    }

    public void bind(TodayUiModel dashboard, DayPalette palette, TaskListCatalog catalog, boolean all,
                     boolean priority, TaskManagementActionSink catalogActions) {
        this.palette = palette;
        List<TaskListProjection.Row> items = TaskListProjection.rows(dashboard, catalog, all, priority);
        if (PresentationTrace.enabled())
            PresentationTrace.emit("task-list", "projected", "rows=" + items.size());
        int taskCount = (int) items.stream().filter(item -> item.entry() == null || item.entry().task != null).count();
        ViewCompat.setAccessibilityPaneTitle(timeline, getResources().getQuantityString(
                R.plurals.today_open_tasks, taskCount, taskCount));
        Map<String, TodayUiModel.OpenTask> executions = new HashMap<>();
        List<TodayUiModel.OpenTask> available = new java.util.ArrayList<>(dashboard.openTasks);
        if (all) available.addAll(dashboard.otherTasks);
        Map<String, Integer> occurrences = new HashMap<>();
        for (var task : available) {
            String key = task.row.actionTarget.item.key();
            if (executions.put(key, task) == null) occurrences.merge(task.row.taskId, 1, Integer::sum);
        }
        String selected = dashboard.focus == null ? null : dashboard.focus.actionTarget.item.key();
        var todayKeys = new java.util.HashSet<String>();
        for (var entry : dashboard.timeline)
            if (entry.task != null) todayKeys.add(entry.task.actionTarget.item.key());
        drag.bind(items, todayKeys, priority, all, actions, catalogActions, ordered ->
                submitRows(ordered, selected, executions, occurrences, all, catalogActions));
        hiddenItems = dashboard.hiddenTasks;
        hiddenToggle.setText(getContext().getString(R.string.today_hidden_group, dashboard.hiddenTasks.size()));
        hiddenToggle.setTextColor(palette.ink2);
        hiddenToggle.setBackground(REVERSED.drawable(getContext(), palette.leaf2, palette.leaf2Edge, 1));
        hiddenToggle.setVisibility(all || dashboard.hiddenTasks.isEmpty() ? GONE : VISIBLE);
        applyHidden();
    }

    boolean hasPendingDrop() { return drag.hasPendingDrop(); }

    public void rejectPendingDrop() { drag.rejectPendingDrop(); }

    private void submitRows(List<TaskListProjection.Row> items, String selected,
                            Map<String, TodayUiModel.OpenTask> executions, Map<String, Integer> occurrences,
                            boolean all, TaskManagementActionSink catalogActions) {
        timeline.submit(new ViewportColumn.Rows() {
            public int size() { return Math.max(1, items.size()); }
            public String key(int index) {
                if (items.isEmpty()) return "empty";
                TaskListProjection.Row item = items.get(index);
                if (item.entry() == null) return "template:" + item.definition().cardKey;
                if (item.entry().task != null) return item.entry().task.actionTarget.item.key();
                return "calendar:" + index;
            }
            public View bind(int index, View previous) {
                View row = items.isEmpty() ? emptyRow(previous)
                        : bindRow(items.get(index), index, previous, selected, executions, occurrences, all, catalogActions);
                row.setLayoutParams(rowLayout(row, index));
                return row;
            }
        }, selected);
    }

    private View emptyRow(View previous) {
        TextView empty = previous == null ? style.sans("", 16, palette.hint, false) : (TextView) previous;
        empty.setText(R.string.today_no_open_work);
        empty.setTextColor(palette.hint);
        empty.setPadding(style.dp(12), style.dp(12), style.dp(12), style.dp(12));
        empty.setBackground(LEAF.drawable(getContext(), palette.leaf1, palette.leaf1Edge, 1));
        return empty;
    }

    private View bindRow(TaskListProjection.Row projected, int index, View previous, String selected,
                         Map<String, TodayUiModel.OpenTask> executions, Map<String, Integer> occurrences, boolean allDates,
                         TaskManagementActionSink catalogActions) {
        TimelineItemUiModel item = projected.entry();
        if (item == null) {
            var definition = projected.definition();
            TaskRow template = previous == null ? new TaskRow(false) : (TaskRow) previous;
            template.bindTemplate(definition, palette, catalogActions);
            return template;
        }
        if (item.task == null) {
            CalendarLeafView event = previous == null ? new CalendarLeafView(getContext()) : (CalendarLeafView) previous;
            event.bind(item.event, palette);
            return event;
        }
        String key = item.task.actionTarget.item.key();
        var execution = executions.get(key);
        TaskRow task = previous == null ? new TaskRow(false) : (TaskRow) previous;
        task.setShape(key.equals(selected) ? LEAF : index % 2 == 0 ? REVERSED : FORWARD);
        task.setRotation(key.equals(selected) ? 0 : index % 2 == 0 ? .5f : -.6f);
        task.bind(item.task, palette, execution == null ? null : execution.detail, key.equals(selected));
        if (execution != null) {
            boolean multiple = occurrences.get(item.task.taskId) > 1;
            String qualifier = execution.tomorrow ? getContext().getString(R.string.task_tomorrow) : "";
            if (multiple) qualifier += (qualifier.isEmpty() ? "" : " · ") + dateAndSlot(allDates ? execution.scheduledOn : null, item.task.actionTarget.slot);
            if (!qualifier.isEmpty()) task.qualify(qualifier);
        }
        return task;
    }

    private LayoutParams rowLayout(View row, int index) {
        LayoutParams params = new LayoutParams(-1, -2);
        if (row instanceof TaskRow task && !task.hidden) {
            if (!task.expanded) {
                params.setMarginStart(style.dp(index % 2 == 0 ? 8 : 1));
                params.setMarginEnd(style.dp(index % 2 == 0 ? 3 : 7));
            }
            params.bottomMargin = style.dp(9);
        } else params.bottomMargin = style.dp(6);
        return params;
    }

    public static final class ScrollPosition {
        private final ViewportColumn.Anchor anchor;
        private final int pixels;
        private ScrollPosition(ViewportColumn.Anchor anchor, int pixels) {
            this.anchor = anchor;
            this.pixels = pixels;
        }
    }

    public ScrollPosition scrollPosition(android.widget.ScrollView scroll) {
        var anchor = timeline.anchor();
        return new ScrollPosition(anchor == null ? hiddenRows.anchor() : anchor, scroll.getScrollY());
    }

    public void restorePosition(android.widget.ScrollView scroll, ScrollPosition position) {
        if (position == null) scroll.scrollTo(0, 0);
        else if (!timeline.restore(position.anchor) && !hiddenRows.restore(position.anchor))
            scroll.scrollTo(0, position.pixels);
    }

    public View header(String key) {
        TaskRow row = (TaskRow) timeline.row(key);
        return row == null ? null : row.header;
    }

    private FocusCardView inlineCard;
    private FocusTaskView standaloneCard;

    public void bindDetails(String key, FocusCardUiModel model, TodayDetailControls controls,
                            EdgeAutoScroller.ScrollHost scrollHost) {
        TaskRow row = (TaskRow) timeline.row(key);
        if (inlineCard != null) inlineCard.setVisibility(model != null && row != null ? VISIBLE : GONE);
        if (standaloneCard != null) standaloneCard.setVisibility(model != null && row == null ? VISIBLE : GONE);
        if (model == null) { controls.placeMenu(null); return; }
        View inactive = row == null ? inlineCard : standaloneCard;
        if (inactive != null && inactive.getParent() instanceof ViewGroup parent) parent.removeView(inactive);
        if (row == null) {
            if (standaloneCard == null) {
                standaloneCard = new FocusTaskView(getContext(), rewardAnchors, scrollHost);
                standaloneCard.setId(R.id.dashboard_focus);
            }
            attach(this, standaloneCard);
            controls.placeMenu(null);
            attach(this, controls.tools());
            standaloneCard.bind(model, false, actions);
            return;
        }

        if (inlineCard == null) {
            inlineCard = new FocusCardView(getContext(), actions, scrollHost, System::currentTimeMillis);
            inlineCard.setId(R.id.dashboard_focus);
            inlineCard.setInline(true);
        }
        controls.placeMenu(row.header);
        attach(row.body, controls.tools());
        attach(row.body, inlineCard);
        inlineCard.bind(model, actions, () -> {});
        inlineCard.registerRewardAnchors(rewardAnchors, model.task);
        row.bindGrain(inlineCard, controls);
    }

    private static void attach(LinearLayout parent, View view) {
        if (view.getParent() == parent) return;
        if (view.getParent() instanceof ViewGroup old) old.removeView(view);
        parent.addView(view, new LayoutParams(-1, -2));
    }

    private void applyHidden() {
        boolean show = hiddenExpanded && hiddenToggle.getVisibility() == VISIBLE;
        hiddenRows.setVisibility(show ? VISIBLE : GONE);
        hiddenRows.submit(new ViewportColumn.Rows() {
            public int size() { return show ? hiddenItems.size() : 0; }
            public String key(int i) { return hiddenItems.get(i).actionTarget.item.key(); }
            public View bind(int i, View previous) {
                TimelineTaskUiModel item = hiddenItems.get(i);
                TaskRow row = previous == null ? new TaskRow(true) : (TaskRow) previous;
                row.bind(item, palette, null, false);
                if (previous == null) row.setLayoutParams(rowLayout(row, i));
                return row;
            }
        }, null);
        hiddenToggle.setSelected(hiddenExpanded);
        hiddenToggle.setCompoundDrawablesWithIntrinsicBounds(0, 0,
                hiddenExpanded ? R.drawable.ic_expand_less : R.drawable.ic_expand_more, 0);
        hiddenToggle.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(palette.hint));
    }

    private TextView button(String label, int size) {
        TextView button = style.sans(label, size, 0, false);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(style.dp(48));
        AccessibilityRoles.button(button);
        return button;
    }

    private String dateAndSlot(java.time.LocalDate date, de.thonktank.autosecretary.domain.model.TaskSlot slot) {
        int[] slots = {R.string.slot_morning, R.string.slot_midday, R.string.slot_evening, R.string.slot_later};
        return (date == null ? "" : date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(
                java.time.format.FormatStyle.SHORT)) + " · ") + getContext().getString(slots[slot.ordinal()]);
    }

    private final class TaskRow extends LeafSurface {
        private final LinearLayout body;
        private final SwipeHeader header;
        private final LinearLayout titleTarget;
        private final TextView title;
        private final TextView progress;
        private final TextView restore;
        private final View divider;
        private final XpVesselView vessel;
        private final FlowChainStripView chains;
        private final boolean hidden;
        private int vesselLevel;
        private boolean expanded;
        private String summary;

        TaskRow(boolean hidden) {
            super(TodayOverviewView.this.getContext(), LEAF);
            this.hidden = hidden;
            body = column(getContext());
            front().addView(body, new android.widget.FrameLayout.LayoutParams(-1, -2));
            header = new SwipeHeader(getContext());
            header.moveSurface(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setMinimumHeight(style.dp(48));
            header.setPadding(style.dp(14), 0, style.dp(13), 0);
            body.addView(header, new LinearLayout.LayoutParams(-1, -2));
            divider = new View(getContext());
            LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(-1, style.dp(1));
            dividerParams.setMargins(style.dp(14), 0, style.dp(14), 0);
            divider.setVisibility(GONE);
            body.addView(divider, dividerParams);
            titleTarget = column(getContext());
            titleTarget.setGravity(Gravity.CENTER_VERTICAL);
            titleTarget.setMinimumHeight(style.dp(48));
            titleTarget.setPadding(0, style.dp(7), style.dp(6), style.dp(7));
            title = style.serif("", 18, 0, false, 400);
            title.setTypeface(android.graphics.Typeface.SERIF);
            progress = style.journalText("", 12);
            titleTarget.addView(title);
            titleTarget.addView(progress);
            header.addView(titleTarget, new LinearLayout.LayoutParams(0, -2, 1));
            restore = hidden ? button(getContext().getString(R.string.today_restore), 15) : null;
            if (hidden) header.addView(restore, new LinearLayout.LayoutParams(-2, -2));
            vessel = hidden ? null : new XpVesselView(getContext());
            chains = hidden ? null : new FlowChainStripView(getContext());
            if (!hidden) {
                chains.setGrainChanged(this::requestLayout);
                vessel.setCompact(true);
                header.addView(vessel, new LinearLayout.LayoutParams(-2, style.dp(48)));
                body.addView(chains, new LinearLayout.LayoutParams(-1, -2));
            }
            if (!hidden) {
                AccessibilityRoles.button(titleTarget);
                title.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                progress.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
        }

        void qualify(String qualifier) {
            if (!expanded && !hidden && summary != null && qualifier.length() < 17) {
                vessel.setSummary(qualifier + " · " + summary);
                titleTarget.setContentDescription(titleTarget.getContentDescription() + ", " + qualifier);
                return;
            }
            String previous = progress.getText().toString();
            progress.setText(previous.isEmpty() ? qualifier : qualifier + " · " + previous);
            progress.setVisibility(VISIBLE);
            titleTarget.setContentDescription(titleTarget.getContentDescription() + ", " + qualifier);
        }

        void bindTemplate(TaskListCatalog.Placement definition, DayPalette colors, TaskManagementActionSink sink) {
            bindSurface(colors, colors.leaf1, colors.leaf1Edge, 0f, 0f);
            var task = definition.task;
            title.setText(task.title);
            title.setTextColor(colors.ink);
            progress.setTextColor(colors.hint);
            String status = definition.archived ? getContext().getString(R.string.all_archived)
                    : getContext().getString(R.string.task_next_due, dateAndSlot(task.nextDueOn, definition.slot));
            progress.setText(status);
            progress.setVisibility(VISIBLE);
            vessel.setVisibility(GONE);
            chains.setVisibility(GONE);
            titleTarget.setContentDescription(task.title + ", " + status);
            titleTarget.setOnClickListener(v -> sink.emit(TaskManagementAction.editTask(task.id)));
            Runnable choose = () -> TaskListControls.choosePriority(getContext(), task.id, sink);
            titleTarget.setOnLongClickListener(v -> {
                if (!drag.begin(this, "template:" + definition.cardKey, choose)) choose.run();
                return true;
            });
        }

        void bind(TimelineTaskUiModel item, DayPalette palette, FocusTaskUiModel detail, boolean expanded) {
            this.expanded = expanded;
            int fill = palette.leaf1;
            int edge = palette.leaf1Edge;
            boolean narrow = getResources().getConfiguration().screenWidthDp < 365;
            title.setTextSize(expanded ? (narrow ? 21 : 24) : 18);
            header.setMinimumHeight(style.dp(expanded ? 73 : 48));
            header.setPadding(style.dp(expanded && narrow ? 12 : expanded ? 18 : 15), expanded ? style.dp(6) : 0,
                    style.dp(expanded ? 8 : 12), 0);
            bindSurface(palette, fill, edge, expanded ? 3f : 2f, .6f);
            if (expanded) {
                // The exposed lower sheet is part of the silhouette, including on software canvases.
                var stack = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                        shape().drawable(getContext(), palette.leaf3, edge, 1),
                        getBackground()});
                stack.setLayerInset(0, style.dp(3), style.dp(4), 0, 0);
                stack.setLayerInset(1, 0, 0, style.dp(4), style.dp(5));
                setBackground(stack);
            }
            setPadding(0, 0, expanded ? style.dp(4) : 0, expanded ? style.dp(5) : 0);
            divider.setVisibility(expanded ? VISIBLE : GONE);
            divider.setBackgroundColor(edge);
            title.setText(item.title);
            title.setTextColor(palette.ink);
            WoodGrainView.applyTextHalo(title, fill);
            int done = 0;
            for (var step : item.steps) if (step.done) done++;
            String status = item.steps.isEmpty() ? "" : getContext().getString(
                    R.string.today_progress, done, item.steps.size());
            if (item.overdue) {
                String overdue = getContext().getString(R.string.marker_overdue);
                status = status.isEmpty() ? overdue : overdue + " · " + status;
            }
            if (detail != null && detail.backlogCount > 0)
                status += (status.isEmpty() ? "" : " · ") + getContext().getString(
                        R.string.today_backlog_count, detail.backlogCount);
            boolean showStatus = expanded || item.overdue || (detail != null && detail.backlogCount > 0);
            progress.setText(showStatus ? status : "");
            progress.setTextColor(item.overdue ? palette.bad : palette.hint);
            progress.setVisibility(!hidden && showStatus && !status.isEmpty() ? VISIBLE : GONE);
            if (hidden) {
                restore.setTextColor(palette.hint);
                restore.setContentDescription(getContext().getString(R.string.today_restore_task, item.title));
                restore.setOnClickListener(view -> actions.emit(TodayAction.restoreTask(item.actionTarget)));
                return;
            }
            String description = getContext().getString(expanded
                    ? R.string.today_collapse_task : R.string.today_open_task, item.title);
            titleTarget.setContentDescription(status.isEmpty() ? description : description + ", " + status);
            titleTarget.setOnClickListener(view -> actions.emit(TodayAction.selectTask(item.actionTarget)));
            titleTarget.setOnLongClickListener(view -> drag.begin(this, item.actionTarget.item.key(), null));
            summary = item.steps.isEmpty() ? getContext().getString(R.string.journal_tau, item.reward.resultXp)
                    : getContext().getString(R.string.journal_fraction, done, item.steps.size());
            bindVessel(item, detail, palette);
            boolean flow = item.actionTarget.item.kind == TodayItemTarget.Kind.FLOW_TASK_SHEET;
            SwipeHeader.Action right = item.actionTarget.item.kind == TodayItemTarget.Kind.TASK ? null
                    : flow ? flowSwipe(item, detail, expanded)
                    : item.terminalCondition
                    ? new SwipeHeader.Action(R.string.condition_met, () -> actions.emit(TodayAction.requestClose(item.taskId, item.title)))
                    : item.steps.stream().allMatch(step -> step.done)
                    ? new SwipeHeader.Action(R.string.action_complete, () -> actions.emit(TodayAction.collectReady(item.itemId)))
                    : new SwipeHeader.Action(R.string.today_end_day, () -> actions.emit(TodayAction.requestEndDay(item.actionTarget)));
            var left = item.actionTarget.item.kind == TodayItemTarget.Kind.TASK ? null
                    : new SwipeHeader.Action(R.string.swipe_tomorrow, () -> actions.emit(TodayAction.tomorrow(item.actionTarget, null)));
            header.bind(item.actionTarget.item.key(), palette, right, left);
            accessibleSwipe(R.id.action_swipe_left, left);
            accessibleSwipe(R.id.action_swipe_right, right);
        }

        private void accessibleSwipe(int id, SwipeHeader.Action action) {
            if (action == null) { ViewCompat.removeAccessibilityAction(titleTarget, id); return; }
            ViewCompat.replaceAccessibilityAction(titleTarget,
                    new AccessibilityNodeInfoCompat.AccessibilityActionCompat(id, null),
                    getContext().getString(action.label()), (view, args) -> { action.perform().run(); return true; });
        }

        private SwipeHeader.Action flowSwipe(TimelineTaskUiModel item, FocusTaskUiModel detail, boolean expanded) {
            if (detail == null) return null;
            var choices = new java.util.ArrayList<SwipeHeader.Action>();
            for (var step : detail.steps) if (!step.done) {
                var action = step.activeAction;
                choices.add(new SwipeHeader.Action(FocusStepRowView.label(action),
                        () -> FocusStepRowView.emitExecution(getContext(), action, actions)));
            }
            for (var chain : detail.chains)
                if (chain.mode == de.thonktank.autosecretary.presentation.today.FlowChainUiModel.Mode.READY
                        && detail.steps.stream().noneMatch(step -> step.id.equals(chain.runId)))
                    choices.add(new SwipeHeader.Action(R.string.swipe_collect, () -> actions.emit(TodayAction.collectFlow(chain.runId))));
            if (choices.size() == 1) return choices.get(0);
            if (expanded) return null;
            return new SwipeHeader.Action(R.string.swipe_open_steps, () -> actions.emit(TodayAction.selectTask(item.actionTarget)));
        }

        private void bindGrain(FocusCardView card, TodayDetailControls controls) {
            setGrainInk(palette.light);
            List<GrainSpec.Anchor> anchors = new ArrayList<>(chains.anchors());
            if (vessel.getVisibility() == VISIBLE) anchors.add(GrainSpec.anchor(vessel, vesselLevel));
            List<GrainOcclusion> masks = new ArrayList<>(chains.occlusions());
            masks.add(GrainOcclusion.text(title));
            masks.add(GrainOcclusion.text(progress));
            if (card != null) {
                controls.appendGrainMasks(masks);
                card.appendStepGrain(anchors, masks);
            }
            setGrainSpec(GrainSpec.anchors(anchors, masks));
        }

        private void bindVessel(TimelineTaskUiModel item, FocusTaskUiModel detail, DayPalette palette) {
            boolean flow = item.actionTarget.item.kind == TodayItemTarget.Kind.FLOW_TASK_SHEET;
            vessel.setSummary(expanded ? null : summary);
            LinearLayout.LayoutParams vesselParams = (LinearLayout.LayoutParams) vessel.getLayoutParams();
            int width = expanded ? style.dp(48) : LayoutParams.WRAP_CONTENT;
            if (vesselParams.width != width) {
                vesselParams.width = width;
                vessel.setLayoutParams(vesselParams);
            }
            vessel.setVisibility(flow && expanded ? GONE : VISIBLE);
            chains.bind(expanded && detail != null ? detail.chains : List.of(), palette, actions);
            chains.registerRewardAnchors(rewardAnchors);
            vesselLevel = detail == null ? item.reward.comboStage : detail.grainLevel;
            if (!expanded) setGrainSpec(null);
            vessel.setPalette(palette);
            if (flow) {
                vessel.setContentDescription(getContext().getString(R.string.today_open_task, item.title));
                vessel.setOnClickListener(v -> actions.emit(TodayAction.selectTask(item.actionTarget)));
                return;
            }

            boolean hasSteps = !item.steps.isEmpty();
            boolean ready = hasSteps && item.steps.stream().allMatch(step -> step.done);
            vessel.bindAppearance(detail == null
                    ? de.thonktank.autosecretary.presentation.today.XpVesselUiModel.of(
                    item.reward, 0, item.steps.size(), false,
                    new de.thonktank.autosecretary.presentation.today.RewardTextFormatter(java.util.Locale.GERMANY))
                    : detail.vessel.withReady(ready));
            vessel.setEnabled(true);
            TodayAction tap = item.terminalCondition
                    ? TodayAction.requestClose(item.taskId, item.title)
                    : !hasSteps || ready ? TodayAction.collectReady(item.itemId)
                    : TodayAction.endDayHint(item.itemId);
            vessel.setOnClickListener(view -> actions.emit(tap));
            boolean canEnd = !item.terminalCondition && !ready
                    && item.actionTarget.item.kind == TodayItemTarget.Kind.OCCURRENCE;
            vessel.setOnLongClickListener(canEnd ? view -> {
                actions.emit(TodayAction.requestEndDay(item.actionTarget));
                return true;
            } : null);
            vessel.setLongClickable(canEnd);
            AccessibilityNodeInfoCompat.AccessibilityActionCompat longClick =
                    AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK;
            if (canEnd) ViewCompat.replaceAccessibilityAction(vessel, longClick,
                    getContext().getString(R.string.today_end_day), (view, args) -> view.performLongClick());
            else ViewCompat.removeAccessibilityAction(vessel, longClick.getId());
            vessel.setContentDescription(hasSteps
                    ? item.title + ", " + vessel.getContentDescription()
                    : getContext().getString(R.string.content_complete_task, item.title, item.reward.resultXp));
            RewardAnchorKey.Kind kind = item.terminalCondition ? RewardAnchorKey.Kind.TASK
                    : hasSteps ? RewardAnchorKey.Kind.VESSEL : RewardAnchorKey.Kind.OCCURRENCE;
            rewardAnchors.register(new RewardAnchorKey(kind, item.terminalCondition ? item.taskId : item.itemId), vessel);
        }
    }
}
