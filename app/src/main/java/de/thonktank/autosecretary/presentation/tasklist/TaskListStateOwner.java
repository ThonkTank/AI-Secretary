package de.thonktank.autosecretary.presentation.tasklist;

import android.os.Bundle;
import androidx.annotation.Nullable;
import androidx.lifecycle.SavedStateHandle;

import de.thonktank.autosecretary.presentation.today.TaskListScope;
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
    private TodayUiModel overview;
    private TaskListScope scope;
    private String selected;
    private TaskListFilter filter = TaskListFilter.defaults();
    private Boolean priorityOrder;
    private boolean activeOnly;
    private BiConsumer<TaskListFilter, Boolean> controlsChanged;

    public TaskListStateOwner(SavedStateHandle saved, Consumer<TodayUiModel> publish) {
        this.saved = saved;
        this.publish = publish;
        scope = restoredScope(saved);
        selected = saved.get(SELECTED);
    }

    /** Import the old shell choice before the first read can discard an All-only selection. */
    public static void restoreLegacyScope(SavedStateHandle saved, boolean legacyAll) {
        if (!saved.contains(SCOPE)) saved.set(SCOPE, legacyAll);
    }

    public static TaskListScope restoredScope(SavedStateHandle saved) {
        return Boolean.TRUE.equals(saved.get(SCOPE)) ? TaskListScope.ALL : TaskListScope.TODAY;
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

    public synchronized void chooseScope(TaskListScope next) {
        if (scope == next) return;
        select(selected, next);
    }

    public synchronized void overviewChanged(TodayUiModel value) {
        overview = value;
        select(selected, scope);
    }

    public synchronized void toggle(String key) {
        select(key.equals(selected) ? null : key, scope);
    }

    public synchronized void collapse() {
        select(null, scope);
    }

    private void select(@Nullable String key, TaskListScope next) {
        if (scope != next) {
            scope = next;
            saved.set(SCOPE, scope == TaskListScope.ALL);
        }
        // While loading, publish the controls but keep the pending key for the first real snapshot.
        TodayUiModel model = (overview == null ? TodayUiModel.empty() : overview).select(key, scope);
        selected = overview != null && model.focus == null ? null : key;
        saved.set(SELECTED, selected);
        publish.accept(model);
    }

    public synchronized boolean openExecution(String key, TaskListCatalog catalog) {
        if (overview == null) return false;
        var execution = overview.execution(key, TaskListScope.TODAY);
        var target = execution == null ? TaskListScope.ALL : TaskListScope.TODAY;
        if (execution == null) execution = overview.execution(key, target);
        if (execution == null) return false;
        if (catalog != null && !catalog.includes(catalog.definition(execution.row.actionTarget)))
            updateFilter(ignored -> TaskListFilter.defaults());
        if (scope != target || !key.equals(selected)) select(key, target);
        return true;
    }
}
