package de.thonktank.autosecretary.ui.today;

import de.thonktank.autosecretary.presentation.tasklist.TaskListFilter;

import android.app.AlertDialog;
import android.content.Context;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ArrayAdapter;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.view.WindowManager;
import android.view.ContextThemeWrapper;
import android.widget.TextView;
import de.thonktank.autosecretary.*;
import de.thonktank.autosecretary.presentation.management.*;
import java.util.function.Consumer;
import java.util.function.BiConsumer;
import de.thonktank.autosecretary.presentation.today.TaskListScope;

public final class TaskListControls extends LinearLayout {
    private final UiStyle style;
    private final TextView today, allTasks, filter;
    private final BiConsumer<TaskListFilter, Boolean> apply;

    public TaskListControls(Context context, BiConsumer<TaskListFilter, Boolean> apply) {
        super(context);
        this.apply = apply;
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
        filter.setCompoundDrawablesWithIntrinsicBounds(R.drawable.nav_options, 0, 0, 0);
        filter.setCompoundDrawablePadding(style.dp(5));
    }

    public static void choosePriority(Context context, de.thonktank.autosecretary.domain.model.TaskId task,
                                      TaskManagementActionSink actions) {
        new AlertDialog.Builder(context).setTitle(R.string.task_priority)
                .setItems(R.array.task_priorities, (dialog, index) -> actions.emit(new TaskManagementAction.SetPriority(
                        task, de.thonktank.autosecretary.domain.model.TaskPriority.values()[index]))).show();
    }

    public static String dateAndSlot(Context context, java.time.LocalDate date,
                                     de.thonktank.autosecretary.domain.model.TaskSlot slot) {
        int[] slots = {R.string.slot_morning, R.string.slot_midday, R.string.slot_evening, R.string.slot_later};
        return (date == null ? "" : date.format(java.time.format.DateTimeFormatter.ofLocalizedDate(
                java.time.format.FormatStyle.SHORT)) + " · ") + context.getString(slots[slot.ordinal()]);
    }

    private TextView button(int label) {
        TextView button = style.journalText(getContext().getString(label), 13);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(style.dp(48));
        button.setMinWidth(style.dp(58));
        AccessibilityRoles.button(button);
        button.setPadding(style.dp(12), 0, style.dp(12), 0);
        addView(button, new LayoutParams(-2, -2));
        return button;
    }

    public void bind(TaskListScope scope, Boolean orderOverride, TaskListFilter state, DayPalette palette,
                     Consumer<TaskListScope> selectScope, Runnable openManagement) {
        boolean priority = scope.priorityFor(orderOverride);
        boolean all = scope == TaskListScope.ALL;
        setGravity(Gravity.BOTTOM);
        filter.setBackground(new android.graphics.drawable.InsetDrawable(style.pill(getContext().getColor(R.color.journal_canopy_surface), 12), 0, style.dp(5), 0, style.dp(5)));
        for (TextView tab : new TextView[]{today, allTasks}) {
            boolean targetAll = tab == allTasks;
            boolean active = all == targetAll;
            tab.setSelected(active);
            tab.setTypeface(active ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            tab.setTextColor(active ? palette.ink : getContext().getColor(R.color.journal_canopy_ink));
            tab.setBackground(active ? new android.graphics.drawable.InsetDrawable(new de.thonktank.autosecretary.ui.leaf.LeafShape(8, 8, 0, 0)
                    .drawable(getContext(), palette.leaf1, palette.leaf1Edge, 0), 0, style.dp(9), 0, 0) : null);
            tab.setPadding(style.dp(12), style.dp(9), style.dp(12), 0);
            tab.setOnClickListener(v -> select(targetAll ? TaskListScope.ALL : TaskListScope.TODAY,
                    scope, state, orderOverride, apply, selectScope));
        }
        filter.setPadding(style.dp(12), 0, style.dp(12), 0);
        filter.setTextColor(getContext().getColor(R.color.journal_canopy_ink));
        filter.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(getContext().getColor(R.color.journal_canopy_ink)));
        boolean filtered = state.active() || priority != all;
        filter.setText(filtered ? R.string.journal_filter_active : R.string.task_list_filter);
        filter.setOnClickListener(v -> showFilter(getContext(), scope, orderOverride, state, palette,
                apply, selectScope, openManagement));
    }

    public static void select(TaskListScope next, TaskListScope current, TaskListFilter filter,
                              Boolean order, BiConsumer<TaskListFilter, Boolean> apply,
                              Consumer<TaskListScope> selectScope) {
        if (next == TaskListScope.TODAY && filter.status != TaskListFilter.Status.ACTIVE)
            apply.accept(filter.withStatus(TaskListFilter.Status.ACTIVE), order);
        if (next != current) selectScope.accept(next);
    }

    public static void showFilter(Context context, TaskListScope scope, Boolean orderOverride,
                                  TaskListFilter state, DayPalette palette,
                                  BiConsumer<TaskListFilter, Boolean> apply,
                                  Consumer<TaskListScope> selectScope, Runnable openManagement) {
        UiStyle style = new UiStyle(context);
        boolean priority = scope.priorityFor(orderOverride);
        boolean all = scope == TaskListScope.ALL;
        Context theme = new ContextThemeWrapper(context, android.graphics.Color.luminance(palette.leaf1) < .25
                ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert);
        LinearLayout form = new LinearLayout(theme);
        form.setOrientation(VERTICAL);
        form.setPadding(style.dp(20), style.dp(12), style.dp(20), 0);
        form.setFocusableInTouchMode(true);
        ScrollView scroll = new ScrollView(theme);
        scroll.addView(form);
        Spinner order = choice(form, R.id.task_filter_order, R.string.journal_order, priority ? 1 : 0,
                R.string.task_sort_day, R.string.task_priority);
        EditText search = new EditText(theme);
        search.setId(R.id.task_filter_query);
        search.setSingleLine(true);
        search.setHint(R.string.all_search_hint);
        search.setText(state.query);
        form.addView(search, new LayoutParams(-1, -2));
        Spinner status = choice(form, R.id.task_filter_status, R.string.journal_status, state.status.ordinal(),
                R.string.all_status_active, R.string.all_status_archived, R.string.all_status_all);
        TextView manage = style.sans(theme.getString(R.string.task_manage), 16, palette.ink, true);
        manage.setGravity(Gravity.CENTER_VERTICAL);
        manage.setMinHeight(style.dp(48));
        AccessibilityRoles.button(manage);
        form.addView(manage);
        AlertDialog dialog = new AlertDialog.Builder(theme).setTitle(R.string.all_filter_sheet_title)
                .setView(scroll).setNegativeButton(android.R.string.cancel, null)
                .setNeutralButton(R.string.all_filter_reset, (d, w) -> apply.accept(TaskListFilter.defaults(), null))
                .setPositiveButton(R.string.step_apply, (d, w) -> {
                    var selected = TaskListFilter.Status.values()[status.getSelectedItemPosition()];
                    if (!all && selected != TaskListFilter.Status.ACTIVE) selectScope.accept(TaskListScope.ALL);
                    var next = state.withStatus(selected).withQuery(search.getText().toString());
                    boolean byPriority = order.getSelectedItemPosition() == 1;
                    Boolean nextOrder = byPriority == priority ? orderOverride : Boolean.valueOf(byPriority);
                    if (!next.equals(state) || !java.util.Objects.equals(nextOrder, orderOverride))
                        apply.accept(next, nextOrder);
                }).create();
        manage.setOnClickListener(v -> { dialog.dismiss(); openManagement.run(); });
        dialog.getWindow().setGravity(Gravity.BOTTOM);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(new de.thonktank.autosecretary.ui.leaf.LeafShape(18, 18, 0, 0)
                .drawable(theme, palette.leaf1, palette.leaf1Edge, 1));
        dialog.getWindow().setLayout(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    }

    private static Spinner choice(LinearLayout form, int id, int label, int selected, int... options) {
        Context theme = form.getContext();
        TextView title = new TextView(theme);
        title.setText(label);
        form.addView(title);
        String[] values = new String[options.length];
        for (int i = 0; i < options.length; i++) values[i] = theme.getString(options[i]);
        ArrayAdapter<String> choices = new ArrayAdapter<>(theme, android.R.layout.simple_spinner_item, values);
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        Spinner field = new Spinner(theme);
        field.setId(id);
        title.setLabelFor(field.getId());
        field.setAdapter(choices);
        field.setSelection(selected);
        field.setMinimumHeight(new UiStyle(theme).dp(48));
        form.addView(field, new LayoutParams(-1, -2));
        return field;
    }
}
