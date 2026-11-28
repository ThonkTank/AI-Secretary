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
    private final TextView scope, sort, filter, manage;
    private final AllTasksActionSink actions;

    public TaskListControls(Context context, AllTasksActionSink actions) {
        super(context);
        this.actions = actions;
        style = new UiStyle(context);
        scope = button(R.string.task_list_today);
        scope.setId(R.id.navigation_all_tasks);
        sort = button(R.string.task_sort_day);
        filter = button(R.string.all_filter_action);
        manage = button(R.string.task_manage);
        manage.setId(R.id.task_list_management);
    }

    public static void choosePriority(Context context, de.thonktank.autosecretary.domain.model.TaskId task,
                                      AllTasksActionSink actions) {
        new AlertDialog.Builder(context).setTitle(R.string.task_priority)
                .setItems(R.array.task_priorities, (dialog, index) -> actions.emit(new AllTasksAction.SetPriority(
                        task, de.thonktank.autosecretary.domain.model.TaskPriority.values()[index]))).show();
    }

    private TextView button(int label) {
        TextView button = style.sans(getContext().getString(label), 16, 0, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(style.dp(48));
        button.setMinWidth(style.dp(48));
        AccessibilityRoles.button(button);
        addView(button, new LayoutParams(0, -2, 1));
        return button;
    }

    public void bind(boolean all, boolean priority, AllTasksUiState state, DayPalette palette,
                     Runnable switchScope, Runnable switchSort, Runnable openManagement) {
        for (TextView button : new TextView[]{scope, sort, filter, manage}) button.setTextColor(palette.ink2);
        scope.setText(all ? R.string.task_list_all : R.string.task_list_today);
        scope.setBackground(style.pill(palette.leaf2, 20));
        scope.setOnClickListener(v -> switchScope.run());
        sort.setText(priority ? R.string.task_priority : R.string.task_sort_day);
        sort.setOnClickListener(v -> switchSort.run());
        filter.setOnClickListener(v -> {
            PopupMenu menu = new PopupMenu(getContext(), filter);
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
                            if (status != AllTasksUiState.Status.ACTIVE && !all) switchScope.run();
                            actions.emit(AllTasksAction.statusChanged(status));
                            return true;
                        });
            menu.getMenu().add(R.string.all_filter_reset).setOnMenuItemClickListener(i -> {
                actions.emit(AllTasksAction.resetFilters());
                actions.emit(AllTasksAction.queryChanged(""));
                return true;
            });
            menu.show();
        });
        manage.setOnClickListener(v -> openManagement.run());
    }
}
