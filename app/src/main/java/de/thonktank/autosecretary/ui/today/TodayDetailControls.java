package de.thonktank.autosecretary.ui.today;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.text.InputFilter;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import de.thonktank.autosecretary.AccessibilityRoles;
import de.thonktank.autosecretary.DayPalette;
import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.UiStyle;
import de.thonktank.autosecretary.presentation.today.FocusStepUiModel;
import de.thonktank.autosecretary.presentation.today.FocusTaskUiModel;
import de.thonktank.autosecretary.presentation.today.TodayAction;
import de.thonktank.autosecretary.presentation.today.TodayActionSink;
import de.thonktank.autosecretary.presentation.today.TodayItemTarget;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.ui.leaf.LeafShape;
import de.thonktank.autosecretary.ui.leaf.GrainOcclusion;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Step tools for the expanded leaf and their editors. */
public final class TodayDetailControls {
    private final Context context;
    private final UiStyle style;
    private final TodayActionSink actions;
    private final LinearLayout tools;
    private final TextView stepsLabel;
    private final TextView edit;
    private final TextView menu;
    private AlertDialog openDialog;

    public TodayDetailControls(Context context, TodayActionSink actions) {
        this.context = context;
        this.actions = actions;
        style = new UiStyle(context);
        tools = bar();
        stepsLabel = style.journalText(context.getString(R.string.today_steps_label), 12);
        edit = button(R.string.today_edit_steps);
        edit.setId(R.id.today_edit_steps);
        edit.setCompoundDrawablesWithIntrinsicBounds(R.drawable.journal_pencil, 0, 0, 0);
        edit.setCompoundDrawablePadding(style.dp(6));
        menu = style.sans("⋮", 21, 0, true);
        menu.setGravity(Gravity.CENTER);
        menu.setMinHeight(style.dp(48));
        menu.setMinWidth(style.dp(48));
        menu.setContentDescription(context.getString(R.string.content_task_menu));
        AccessibilityRoles.button(menu);
        tools.addView(stepsLabel, new LinearLayout.LayoutParams(0, -2, 1));
        tools.addView(edit);
        tools.addView(menu);
        hide();
    }

    void placeMenu(LinearLayout header) {
        LinearLayout parent = header == null ? tools : header;
        if (menu.getParent() == parent) return;
        ((LinearLayout) menu.getParent()).removeView(menu);
        parent.addView(menu);
    }

    public View tools() { return tools; }

    void appendGrainMasks(List<GrainOcclusion> masks) {
        for (TextView text : List.of(stepsLabel, edit, menu))
            if (text.getVisibility() == View.VISIBLE) masks.add(GrainOcclusion.text(text));
    }

    public void hide() {
        tools.setVisibility(View.GONE);
        if (openDialog != null) openDialog.dismiss();
    }

    public void bind(TodayUiModel dashboard, DayPalette palette) {
        FocusTaskUiModel selected = dashboard.focus;
        if (selected == null) {
            hide();
            return;
        }
        tools.setVisibility(View.VISIBLE);
        boolean occurrence = selected.actionTarget.item.kind == TodayItemTarget.Kind.OCCURRENCE;
        stepsLabel.setTextColor(palette.hint);
        stepsLabel.setVisibility(selected.steps.isEmpty() ? View.INVISIBLE : View.VISIBLE);
        edit.setVisibility(occurrence ? View.VISIBLE : View.GONE);
        edit.setTextColor(palette.ink2);
        edit.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(palette.ink2));
        edit.setOnClickListener(view -> {
            PopupMenu popup = new PopupMenu(context, edit);
            popup.getMenu().add(R.string.step_add).setOnMenuItemClickListener(item -> {
                showAddStep(selected.itemId());
                return true;
            });
            if (selected.remainingSteps > 1) {
                popup.getMenu().add(R.string.today_sort_step_title).setOnMenuItemClickListener(item -> {
                    showSort(selected, palette);
                    return true;
                });
            }
            popup.show();
        });
        menu.setTextColor(palette.ink2);
        menu.setOnClickListener(view -> actions.emit(TodayAction.openTaskMenu(selected.actionTarget)));
    }

    private LinearLayout bar() {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(style.dp(14), 0, style.dp(9), 0);
        return row;
    }

    private void tint(LinearLayout row, DayPalette palette) {
        row.setBackground(new LeafShape(6, 24, 6, 24)
                .drawable(context, palette.leaf2, palette.leaf2Edge, 1));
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

    private void showSort(FocusTaskUiModel selected, DayPalette palette) {
        List<FocusStepUiModel> draft = new ArrayList<>();
        for (FocusStepUiModel step : selected.steps) if (!step.isDone()) draft.add(step);
        ScrollView scroll = new ScrollView(context);
        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(style.dp(12), 0, style.dp(12), 0);
        scroll.addView(list);
        EdgeAutoScroller autoScroll = new EdgeAutoScroller(new EdgeAutoScroller.AndroidScrollHost(scroll),
                android.os.SystemClock::uptimeMillis, style.dp(48), style.dp(300));
        populateSortRows(list, draft, palette);
        scroll.setOnDragListener((view, event) -> {
            if (!(event.getLocalState() instanceof FocusStepUiModel)) return false;
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_LOCATION:
                    autoScroll.update(event.getY(), scroll.getHeight());
                    break;
                case DragEvent.ACTION_DROP:
                    int from = draft.indexOf(event.getLocalState());
                    int to = 0;
                    float y = event.getY() + scroll.getScrollY();
                    while (to + 1 < list.getChildCount()) {
                        View row = list.getChildAt(to);
                        if (y < row.getTop() + row.getHeight() / 2f) break;
                        to++;
                    }
                    if (from >= 0 && from != to) {
                        draft.add(to, draft.remove(from));
                        populateSortRows(list, draft, palette);
                    }
                    autoScroll.stop();
                    break;
                case DragEvent.ACTION_DRAG_ENDED:
                case DragEvent.ACTION_DRAG_EXITED:
                    autoScroll.stop();
                    break;
                default:
                    break;
            }
            return true;
        });
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle(R.string.today_sort_step_title)
                .setView(scroll).setNegativeButton(R.string.today_cancel, null)
                .setPositiveButton(R.string.today_finish_sort, (closed, which) -> {
                    List<String> order = new ArrayList<>();
                    for (FocusStepUiModel step : draft) order.add(step.id);
                    actions.emit(TodayAction.sortTodaySteps(selected.itemId(), order));
                }).create();
        show(dialog, autoScroll::stop);
    }

    private void populateSortRows(LinearLayout list, List<FocusStepUiModel> draft, DayPalette palette) {
        list.removeAllViews();
        for (int i = 0; i < draft.size(); i++) {
            int index = i;
            FocusStepUiModel step = draft.get(i);
            LinearLayout row = bar();
            row.setPadding(0, 0, 0, 0);
            tint(row, palette);
            TextView grip = sortControl("⠿", step.title, palette.ink2);
            grip.setFocusable(false);
            grip.setContentDescription(context.getString(R.string.today_drag_step, step.title));
            grip.setOnTouchListener((view, event) -> {
                if (event.getActionMasked() != android.view.MotionEvent.ACTION_DOWN) return false;
                return grip.startDragAndDrop(ClipData.newPlainText("step", step.id),
                        new View.DragShadowBuilder(row), step, 0);
            });
            row.addView(grip);
            TextView label = style.sans(step.title, 17, palette.ink, false);
            row.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(sortArrow("↑", R.string.today_sort_step_up, list, draft, palette, index, -1));
            row.addView(sortArrow("↓", R.string.today_sort_step_down, list, draft, palette, index, 1));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.bottomMargin = style.dp(4);
            list.addView(row, params);
        }
    }

    private TextView sortArrow(String symbol, int description, LinearLayout list,
                               List<FocusStepUiModel> draft, DayPalette palette, int index, int delta) {
        String title = draft.get(index).title;
        TextView arrow = sortControl(symbol, context.getString(description, title), palette.ink2);
        int target = index + delta;
        boolean enabled = target >= 0 && target < draft.size();
        arrow.setEnabled(enabled);
        arrow.setAlpha(enabled ? 1f : .38f);
        arrow.setOnClickListener(view -> {
            Collections.swap(draft, index, target);
            populateSortRows(list, draft, palette);
            LinearLayout row = (LinearLayout) list.getChildAt(target);
            int next = target + delta;
            int directionButton = delta < 0 ? 2 : 3;
            row.getChildAt(next >= 0 && next < draft.size()
                    ? directionButton : 5 - directionButton).requestFocus();
        });
        return arrow;
    }

    private TextView sortControl(String glyph, String description, int color) {
        TextView value = style.sans(glyph, 21, color, false);
        value.setGravity(Gravity.CENTER);
        value.setMinWidth(style.dp(48));
        value.setMinHeight(style.dp(48));
        value.setContentDescription(description);
        AccessibilityRoles.button(value);
        return value;
    }

    private void show(AlertDialog dialog) {
        show(dialog, () -> { });
    }

    private void show(AlertDialog dialog, Runnable cleanup) {
        if (openDialog != null) openDialog.dismiss();
        openDialog = dialog;
        dialog.setOnDismissListener(closed -> {
            if (openDialog == dialog) openDialog = null;
            cleanup.run();
        });
        dialog.show();
    }
}
