package de.thonktank.autosecretary.ui.today;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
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

/** Step actions for the expanded leaf. Drafts and windows belong to the Today editor. */
public final class TodayDetailControls {
    private final Context context;
    private final UiStyle style;
    private final TodayActionSink actions;
    private final LinearLayout tools;
    private final TextView add;
    private boolean bound;
    private final TextView menu;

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
        add.setOnClickListener(occurrence ? view -> actions.emit(TodayAction.createStep(selected.itemId())) : null);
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
}
