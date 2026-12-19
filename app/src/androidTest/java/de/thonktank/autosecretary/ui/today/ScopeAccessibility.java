package de.thonktank.autosecretary.ui.today;

import static org.junit.Assert.*;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Build;
import android.view.accessibility.AccessibilityNodeInfo;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;
import de.thonktank.autosecretary.R;

/** The real Android checked-button contract shared by the existing preview journeys. */
public final class ScopeAccessibility {
    private ScopeAccessibility() {}

    private static String id(Context context, boolean all) {
        return all ? context.getPackageName() + ":id/navigation_all_tasks" : "today:scope:today";
    }

    private static String label(Context context, boolean all) {
        return context.getString(all ? R.string.task_list_all : R.string.task_list_today);
    }

    private static BySelector button(Context context, boolean all) {
        return By.res(id(context, all)).text(label(context, all)).clickable(true).checkable(true);
    }

    private static UiObject2 require(Instrumentation instrumentation, BySelector selector) {
        UiObject2 result = UiDevice.getInstance(instrumentation).wait(Until.findObject(selector), 12_000);
        if (result == null) fail("Missing " + selector + "\nScope accessibility nodes: " + diagnose(instrumentation));
        return result;
    }

    public static void select(Instrumentation instrumentation, boolean all) {
        Context context = instrumentation.getTargetContext();
        UiObject2 today = require(instrumentation, button(context, false));
        UiObject2 every = require(instrumentation, button(context, true));
        if (today.isChecked() == every.isChecked()) {
            fail("Exactly one scope must be checked before the tap: " + diagnose(instrumentation));
        }
        assertClickActions(instrumentation);
        (all ? every : today).click();
        assertScope(instrumentation, all);
    }

    public static void assertScope(Instrumentation instrumentation, boolean all) {
        Context context = instrumentation.getTargetContext();
        require(instrumentation, button(context, all).checked(true));
        require(instrumentation, button(context, !all).checked(false));
        assertClickActions(instrumentation);
    }

    private static void assertClickActions(Instrumentation instrumentation) {
        Context context = instrumentation.getTargetContext();
        AccessibilityNodeInfo root = instrumentation.getUiAutomation().getRootInActiveWindow();
        for (boolean all : new boolean[]{false, true}) {
            AccessibilityNodeInfo node = find(root, id(context, all), label(context, all));
            if (node == null) fail("Missing Android scope node: " + diagnose(instrumentation));
            assertTrue("Scope must expose ACTION_CLICK: " + describe(node),
                    node.getActionList().stream().anyMatch(action ->
                            action.getId() == AccessibilityNodeInfo.ACTION_CLICK));
        }
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node, String id, String label) {
        if (node == null) return null;
        if (id.equals(node.getViewIdResourceName()) && label.contentEquals(
                node.getText() == null ? "" : node.getText())) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo match = find(node.getChild(i), id, label);
            if (match != null) return match;
        }
        return null;
    }

    public static String diagnose(Instrumentation instrumentation) {
        try {
            var out = new StringBuilder();
            appendControls(instrumentation.getUiAutomation().getRootInActiveWindow(),
                    instrumentation.getTargetContext(), out, new int[]{0});
            return out.toString();
        } catch (Exception failure) {
            return "hierarchy unavailable: " + failure;
        }
    }

    private static void appendControls(AccessibilityNodeInfo node, Context context, StringBuilder out, int[] count) {
        if (node == null || count[0] >= 24) return;
        String id = node.getViewIdResourceName();
        CharSequence text = node.getText();
        if ((id != null && (id.contains("navigation_") || id.contains("task_list_filter")
                || id.contains("today:scope:") || id.equals("today:list")
                || id.contains("today_compose_host") || id.contains("dashboard_scroll")))
                || label(context, false).contentEquals(text == null ? "" : text)
                || label(context, true).contentEquals(text == null ? "" : text)) {
            out.append('\n').append(describe(node));
            count[0]++;
        }
        for (int i = 0; i < node.getChildCount() && count[0] < 24; i++) {
            appendControls(node.getChild(i), context, out, count);
        }
    }

    private static String describe(AccessibilityNodeInfo node) {
        var bounds = new android.graphics.Rect();
        node.getBoundsInScreen(bounds);
        return "id=" + node.getViewIdResourceName() + " text=" + node.getText()
                + " desc=" + node.getContentDescription() + " class=" + node.getClassName()
                + " clickable=" + node.isClickable() + " selected=" + node.isSelected()
                + " checkable=" + node.isCheckable() + " checked=" + node.isChecked()
                + " stateDescription=" + (Build.VERSION.SDK_INT >= 30 ? node.getStateDescription() : "")
                + " actions=" + node.getActionList() + " bounds=" + bounds;
    }
}
