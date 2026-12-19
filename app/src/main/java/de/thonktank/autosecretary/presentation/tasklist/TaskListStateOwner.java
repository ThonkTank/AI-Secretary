package de.thonktank.autosecretary.presentation.tasklist;

import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.lifecycle.SavedStateHandle;

import de.thonktank.autosecretary.NavigationDestination;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** Shared decisions for the Today/All execution list, including direct entry from the assistant. */
public final class TaskListStateOwner {
    private static final String SCOPE = "task_list_scope_all";
    private static final String CONTROLS = "task_list_controls";
    private static final String SELECTED = "today_selected_item";

    private final SavedStateHandle saved;
    private final Consumer<TodayUiModel> publish;
    private TodayUiModel overview = TodayUiModel.empty();
    private boolean loaded;
    private Boolean all;
    private String selected;
    private boolean awaitingRestoredScope;
    private TaskListFilter filter = TaskListFilter.defaults();
    private Boolean priorityOrder;
    private boolean activeOnly;
    private BiConsumer<TaskListFilter, Boolean> controlsChanged;

    public TaskListStateOwner(SavedStateHandle saved, Consumer<TodayUiModel> publish) {
        this.saved = saved;
        this.publish = publish;
        all = saved.get(SCOPE);
        selected = saved.get(SELECTED);
        awaitingRestoredScope = all == null && selected != null;
    }

    /** Read before bindControls rewrites the old shared checkpoint. */
    @Nullable public synchronized Integer legacyWeekday() {
        return TaskListSavedControls.legacyWeekday(saved.get(CONTROLS));
    }

    /** Restore shared filters from the original catalog checkpoint. */
    public synchronized void bindControls(TaskListFilter restored, Boolean order, boolean activeOnly,
                                          BiConsumer<TaskListFilter, Boolean> changed) {
        Bundle own = saved.get(CONTROLS);
        this.activeOnly = activeOnly;
        controlsChanged = changed;
        setControls(own == null ? restored : TaskListSavedControls.filter(own),
                own == null ? order : TaskListSavedControls.order(own));
    }

    public static boolean priorityFor(boolean all, @Nullable Boolean override) {
        return override == null ? all : override;
    }

    /** Applying the filter sheet publishes the query, status and order together. */
    public synchronized void setControls(TaskListFilter next, @Nullable Boolean order) {
        filter = activeOnly ? next.withStatus(TaskListFilter.Status.ACTIVE) : next;
        priorityOrder = order;
        saved.set(CONTROLS, TaskListSavedControls.encode(filter, priorityOrder));
        if (controlsChanged != null) controlsChanged.accept(filter, priorityOrder);
    }

    public synchronized void updateFilter(UnaryOperator<TaskListFilter> change) {
        setControls(change.apply(filter), priorityOrder);
    }

    public synchronized void setActiveOnly(boolean value) {
        activeOnly = value;
        if (activeOnly && filter.status != TaskListFilter.Status.ACTIVE)
            updateFilter(f -> f.withStatus(TaskListFilter.Status.ACTIVE));
    }

    public synchronized void restoreScope(NavigationDestination legacy) {
        if (all == null) showAll(legacy == NavigationDestination.ALL_TASKS);
    }

    public synchronized NavigationDestination destination() {
        return Boolean.TRUE.equals(all) ? NavigationDestination.ALL_TASKS : NavigationDestination.TODAY;
    }

    public synchronized void showAll(boolean show) {
        if (all != null && all == show) return;
        rememberScope(show);
        if (loaded) select(selected);
    }

    public synchronized void overviewChanged(TodayUiModel value) {
        overview = value;
        loaded = true;
        // An older saved execution may belong to All. Wait for the shell checkpoint.
        if (awaitingRestoredScope && all == null) publish.accept(value);
        else select(selected);
    }

    public synchronized void toggle(String key) {
        select(key.equals(selected) ? null : key);
    }

    public synchronized void select(@Nullable String key) {
        awaitingRestoredScope = false;
        TodayUiModel model = overview.select(key, Boolean.TRUE.equals(all));
        selected = model.focus == null ? null : key;
        saved.set(SELECTED, selected);
        publish.accept(model);
    }

    @Nullable public synchronized NavigationDestination openExecution(String key, TaskListCatalog catalog) {
        boolean inToday = contains(overview.openTasks, key);
        if (!inToday && !contains(overview.otherTasks, key)) return null;
        boolean targetAll = !inToday;
        if (catalog != null && catalog.filter.active() && TaskListProjection.rows(overview, catalog, targetAll, false).stream()
                .noneMatch(row -> row.entry() != null && row.entry().task != null
                        && row.entry().task.actionTarget.item.key().equals(key)))
            updateFilter(ignored -> TaskListFilter.defaults());
        if (all == null || all != targetAll || !key.equals(selected)) {
            rememberScope(targetAll);
            select(key);
        }
        return destination();
    }

    private void rememberScope(boolean showAll) {
        all = showAll;
        saved.set(SCOPE, showAll);
    }

    private static boolean contains(Iterable<TodayUiModel.OpenTask> entries, String key) {
        for (TodayUiModel.OpenTask entry : entries)
            if (entry.row.actionTarget.item.key().equals(key)) return true;
        return false;
    }
}
