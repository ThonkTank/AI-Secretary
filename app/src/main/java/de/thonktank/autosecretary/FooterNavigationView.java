package de.thonktank.autosecretary;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

public final class FooterNavigationView extends LinearLayout {
    private final UiStyle style;

    public FooterNavigationView(Context context, Consumer<NavigationDestination> navigate) {
        super(context);
        style = new UiStyle(context);
        setGravity(Gravity.CENTER);
        setPadding(style.dp(4), 0, style.dp(4), 0);
        addTab(NavigationDestination.TODAY, R.id.navigation_today, R.string.task_list_name, R.drawable.nav_tasks, navigate);
        addTab(NavigationDestination.ASSISTANT, R.id.navigation_assistant, R.string.nav_assistant, R.drawable.nav_chat, navigate);
        addTab(NavigationDestination.OPTIONS, R.id.navigation_options, R.string.nav_options, R.drawable.nav_options, navigate);
    }

    private void addTab(NavigationDestination destination, int id, int name, int icon,
                        Consumer<NavigationDestination> navigate) {
        TextView tab = style.journalText(getContext().getString(name), 12);
        tab.setId(id);
        tab.setTag(destination);
        tab.setGravity(Gravity.CENTER);
        tab.setCompoundDrawablesWithIntrinsicBounds(0, icon, 0, 0);
        tab.setCompoundDrawablePadding(style.dp(2));
        tab.setPadding(0, style.dp(4), 0, style.dp(4));
        tab.setMinHeight(style.dp(48));
        AccessibilityRoles.toggleButton(tab, tab::isSelected);
        tab.setOnClickListener(view -> navigate.accept(destination));
        addView(tab, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }

    public void bind(NavigationDestination selected, DayPalette palette) {
        setBackgroundColor(selected.isTaskList() || selected == NavigationDestination.ASSISTANT
                ? JournalColors.paper(palette) : palette.leaf1);
        NavigationDestination active = selected.isTaskList() || selected == NavigationDestination.MANAGEMENT
                ? NavigationDestination.TODAY : selected;
        for (int index = 0; index < getChildCount(); index++) {
            TextView tab = (TextView) getChildAt(index);
            boolean current = tab.getTag() == active;
            tab.setSelected(current);
            tab.setTypeface(current ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
            int ink = current ? palette.ink : palette.ink2;
            tab.setTextColor(ink);
            tab.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(ink));
            tab.setBackground(current ? new android.graphics.drawable.InsetDrawable(
                    style.pill(palette.leaf2, 13), .16f, 0f, .16f, 0f) : null);
        }
    }
}
