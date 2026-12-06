package de.thonktank.autosecretary.ui.today;

import android.app.AlertDialog;
import android.content.Context;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import de.thonktank.autosecretary.AccessibilityRoles;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.UiStyle;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;
import de.thonktank.autosecretary.presentation.today.TodayItemTarget;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.ui.leaf.GrainOcclusion;

import java.util.List;

/** Step tools for the expanded leaf and their editors. */
public final class TodayDetailControls {
    private final Context context;
    private final UiStyle style;
    private final TodayActionSink actions;
    private final LinearLayout tools;
    private final TextView add;
    private boolean bound;
    private final TextView menu;
    private AlertDialog openDialog;

    public TodayDetailControls(Context context, TodayActionSink actions) {
        this.context = context;
        this.actions = actions;
        style = new UiStyle(context);
        tools = bar();
        add = button(R.string.today_add_step);
        add.setId(R.id.today_add_step);
        add.setContentDescription(context.getString(R.string.step_add));
        menu = style.sans("⋮", 21, 0, true);
        menu.setGravity(Gravity.CENTER);
        menu.setMinHeight(style.dp(48));
        menu.setMinWidth(style.dp(48));
        menu.setContentDescription(context.getString(R.string.content_task_menu));
        AccessibilityRoles.button(menu);
        tools.addView(menu);
        tools.addView(add);
        hide();
    }

    void placeMenu(LinearLayout header) {
        LinearLayout parent = header == null ? tools : header;
        if (menu.getParent() != parent) {
            ((LinearLayout) menu.getParent()).removeView(menu);
            if (parent == tools) parent.addView(menu, 0);
            else parent.addView(menu);
        }
        updateToolsVisibility();
    }

    public View tools() { return tools; }

    void appendGrainMasks(List<GrainOcclusion> masks) {
        for (TextView text : List.of(add, menu))
            if (text.getVisibility() == View.VISIBLE) masks.add(GrainOcclusion.text(text));
    }

    public void hide() {
        bound = false;
        tools.setVisibility(View.GONE);
        if (openDialog != null) openDialog.dismiss();
    }

    public void bind(TodayUiModel dashboard, DayPalette palette) {
        FocusTaskUiModel selected = dashboard.focus;
        if (selected == null) {
            hide();
            return;
        }
        bound = true;
        boolean occurrence = selected.actionTarget.item.kind == TodayItemTarget.Kind.OCCURRENCE;
        add.setVisibility(occurrence ? View.VISIBLE : View.GONE);
        add.setTextColor(palette.ink2);
        add.setOnClickListener(occurrence ? view -> showAddStep(selected.itemId()) : null);
        updateToolsVisibility();
        menu.setTextColor(palette.ink2);
        menu.setOnClickListener(view -> actions.emit(TodayAction.openTaskMenu(selected.actionTarget)));
    }

    private void updateToolsVisibility() {
        tools.setVisibility(bound && (add.getVisibility() == View.VISIBLE
                || menu.getParent() == tools) ? View.VISIBLE : View.GONE);
    }

    private LinearLayout bar() {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.setPadding(style.dp(14), 0, style.dp(9), 0);
        return row;
    }

    private TextView button(int label) {
        TextView view = style.journalText(context.getString(label), 13);
        view.setMinHeight(style.dp(48));
        view.setMinWidth(style.dp(48));
        view.setPadding(style.dp(8), 0, style.dp(8), 0);
        view.setGravity(Gravity.CENTER);
        AccessibilityRoles.button(view);
        return view;
    }

    private void showAddStep(String occurrenceId) {
        LinearLayout fieldBox = new LinearLayout(context);
        fieldBox.setPadding(style.dp(24), style.dp(4), style.dp(24), 0);
        EditText field = new EditText(context);
        field.setId(R.id.today_step_name_field);
        field.setSingleLine(true);
        field.setHint(R.string.today_step_name);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        fieldBox.addView(field, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle(R.string.step_add)
                .setView(fieldBox).setNegativeButton(R.string.today_cancel, null)
                .setPositiveButton(R.string.today_step_submit, null).create();
        field.requestFocus();
        show(dialog);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        Runnable submit = () -> {
            String title = field.getText().toString().trim();
            if (title.isEmpty()) {
                field.setError(context.getString(R.string.today_step_name));
            } else {
                dialog.dismiss();
                actions.emit(TodayAction.addTodayStep(occurrenceId, title));
            }
        };
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> submit.run());
        field.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            submit.run();
            return true;
        });
    }

    private void show(AlertDialog dialog) {
        if (openDialog != null) openDialog.dismiss();
        openDialog = dialog;
        dialog.setOnDismissListener(closed -> {
            if (openDialog == dialog) openDialog = null;
        });
        dialog.show();
    }
}
