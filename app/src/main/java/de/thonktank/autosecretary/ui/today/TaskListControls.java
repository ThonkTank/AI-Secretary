package de.thonktank.autosecretary.ui.today;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import de.thonktank.autosecretary.*;
import de.thonktank.autosecretary.presentation.alltasks.*;
import java.util.function.Consumer;

public final class TaskListControls extends LinearLayout {
    private final UiStyle style;
    private final TextView today, allTasks, filter;
    private final AllTasksActionSink actions;

    public TaskListControls(Context context, AllTasksActionSink actions) {
        super(context);
        this.actions = actions;
        style = new UiStyle(context);
        setGravity(Gravity.CENTER_VERTICAL);
        today = button(R.string.task_list_today);
        allTasks = button(R.string.task_list_all);
        allTasks.setId(R.id.navigation_all_tasks);
        AccessibilityRoles.toggleButton(today, today::isSelected);
        AccessibilityRoles.toggleButton(allTasks, allTasks::isSelected);
        addView(new android.view.View(context), new LayoutParams(0, 1, 1));
        filter = button(R.string.task_list_filter);
        filter.setId(R.id.task_list_filter);
    }

    public static void choosePriority(Context context, de.thonktank.autosecretary.domain.model.TaskId task,
                                      AllTasksActionSink actions) {
        new AlertDialog.Builder(context).setTitle(R.string.task_priority)
                .setItems(R.array.task_priorities, (dialog, index) -> actions.emit(new AllTasksAction.SetPriority(
                        task, de.thonktank.autosecretary.domain.model.TaskPriority.values()[index]))).show();
    }

    private TextView button(int label) {
        TextView button = style.sans(getContext().getString(label), 16, 0, false);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(style.dp(48));
        button.setMinWidth(style.dp(48));
        AccessibilityRoles.button(button);
        button.setPadding(style.dp(12), 0, style.dp(12), 0);
        addView(button, new LayoutParams(-2, -2));
        return button;
    }

    public void bind(boolean all, boolean priority, AllTasksUiState state, DayPalette palette,
                     Consumer<Boolean> selectScope, Runnable openManagement) {
        int canopy = getContext().getColor(R.color.journal_canopy);
        int parchment = getContext().getColor(R.color.journal_parchment);
        setPadding(style.dp(4), style.dp(3), style.dp(4), style.dp(3));
        setBackground(style.pill(canopy, 14));
        for (TextView tab : new TextView[]{today, allTasks}) {
            boolean targetAll = tab == allTasks;
            boolean active = all == targetAll;
            tab.setSelected(active);
            tab.setTextColor(active ? canopy : parchment);
            tab.setBackground(active ? style.pill(parchment, 11) : null);
            tab.setOnClickListener(v -> {
                if (!targetAll && state.status != AllTasksUiState.Status.ACTIVE)
                    actions.emit(AllTasksAction.statusChanged(AllTasksUiState.Status.ACTIVE));
                if (!active) selectScope.accept(targetAll);
            });
        }
        filter.setTextColor(parchment);
        filter.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(getContext(), filter);
            for (boolean byPriority : new boolean[]{false, true}) {
                menu.getMenu().add(byPriority ? R.string.task_priority : R.string.task_sort_day)
                        .setCheckable(true).setChecked(byPriority == priority)
                        .setOnMenuItemClickListener(item -> {
                            actions.emit(new AllTasksAction.PriorityOrderChanged(byPriority));
                            return true;
                        });
            }
            menu.getMenu().add(R.string.all_search_hint).setOnMenuItemClickListener(i -> {
                EditText field = new EditText(getContext());
                field.setSingleLine(true);
                field.setText(state.query);
                new AlertDialog.Builder(getContext()).setTitle(R.string.all_search_hint).setView(field)
                        .setPositiveButton(R.string.okay, (d, w) -> actions.emit(AllTasksAction.queryChanged(field.getText().toString())))
                        .setNegativeButton(android.R.string.cancel, null).show();
                return true;
            });
            int[] labels = {R.string.all_status_active, R.string.all_status_archived, R.string.all_status_all};
            for (var status : AllTasksUiState.Status.values())
                menu.getMenu().add(labels[status.ordinal()]).setCheckable(true).setChecked(status == state.status)
                        .setOnMenuItemClickListener(i -> {
                            if (status != AllTasksUiState.Status.ACTIVE && !all) selectScope.accept(true);
                            actions.emit(AllTasksAction.statusChanged(status));
                            return true;
                        });
            menu.getMenu().add(R.string.all_filter_reset).setOnMenuItemClickListener(i -> {
                actions.emit(AllTasksAction.resetFilters());
                actions.emit(AllTasksAction.queryChanged(""));
                return true;
            });
            menu.getMenu().add(R.string.task_manage).setOnMenuItemClickListener(item -> {
                openManagement.run();
                return true;
            });
            menu.show();
        });
    }
}
