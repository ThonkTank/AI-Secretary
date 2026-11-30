package de.thonktank.autosecretary;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.content.res.ColorStateList;
import androidx.core.graphics.ColorUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

public final class FooterNavigationView extends LinearLayout {
    private final UiStyle style;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int indicatorColor;
    private int dividerColor;

    public FooterNavigationView(Context context, Consumer<NavigationDestination> navigate) {
        super(context);
        style = new UiStyle(context);
        setWillNotDraw(false);
        setGravity(Gravity.CENTER);
        setBottomInset(0);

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
        tab.setPadding(0, style.dp(5), 0, style.dp(5));
        tab.setIncludeFontPadding(false);
        tab.setSingleLine();
        tab.setMinHeight(style.dp(48));
        AccessibilityRoles.toggleButton(tab, tab::isSelected);
        android.util.TypedValue selectable = new android.util.TypedValue();
        if (getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, selectable, true))
            tab.setForeground(getContext().getDrawable(selectable.resourceId));
        tab.setOnClickListener(view -> navigate.accept(destination));
        addView(tab, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }

    void setBottomInset(int inset) {
        setPadding(style.dp(4), 0, style.dp(4), inset);
        setMinimumHeight(getResources().getDimensionPixelSize(R.dimen.footer_height) + inset);
    }

    static void styleSystemBars(android.view.Window window, DayPalette palette) {
        var bars = new androidx.core.view.WindowInsetsControllerCompat(window, window.getDecorView());
        bars.setAppearanceLightStatusBars(false);
        bars.setAppearanceLightNavigationBars(ColorUtils.calculateLuminance(palette.leaf1) > .18);
        if (android.os.Build.VERSION.SDK_INT >= 29) window.setNavigationBarContrastEnforced(false);
        else window.setNavigationBarColor(palette.leaf1);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(dividerColor);
        canvas.drawRect(0, 0, getWidth(), 1, paint);
        for (int i = 0; i < getChildCount(); i++) {
            TextView tab = (TextView) getChildAt(i);
            if (!tab.isSelected()) continue;
            float center = (tab.getLeft() + tab.getRight()) * .5f;
            float width = Math.min(tab.getWidth(), Math.max(style.dp(72),
                    tab.getPaint().measureText(tab.getText().toString()) + style.dp(20)));
            paint.setColor(indicatorColor);
            float inset = style.dp(3);
            canvas.drawRoundRect(center - width / 2, tab.getTop() + inset,
                    center + width / 2, tab.getBottom() - inset, style.dp(13), style.dp(13), paint);
        }
    }

    public void bind(NavigationDestination selected, DayPalette palette) {
        setBackgroundColor(palette.leaf1);
        dividerColor = palette.leaf1Edge;
        indicatorColor = ColorUtils.blendARGB(palette.leaf1, palette.ink2, .12f);
        NavigationDestination active = selected.isTaskList() || selected == NavigationDestination.MANAGEMENT
                ? NavigationDestination.TODAY : selected;
        for (int index = 0; index < getChildCount(); index++) {
            TextView tab = (TextView) getChildAt(index);
            boolean current = tab.getTag() == active;
            tab.setSelected(current);
            tab.setTypeface(Typeface.create(current ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            int ink = current ? palette.ink : palette.ink2;
            tab.setTextColor(ink);
            tab.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
        }
        invalidate();
    }
}
