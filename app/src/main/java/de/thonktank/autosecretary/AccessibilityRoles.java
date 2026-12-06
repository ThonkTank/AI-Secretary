package de.thonktank.autosecretary;

import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;

import java.util.function.BooleanSupplier;

/** Small accessibility contract for custom-drawn and text-backed controls. */
public final class AccessibilityRoles {
    private AccessibilityRoles() { }

    public static void button(View view) { toggleButton(view, null); }

    public static void button(View view, int minimumTouchTargetPx) {
        toggleButton(view, null, minimumTouchTargetPx);
    }

    public static void toggleButton(View view, BooleanSupplier checked) {
        toggleButton(view, checked, 0);
    }

    public static void toggleButton(View view, BooleanSupplier checked,
                                    int minimumTouchTargetPx) {
        view.setFocusable(true);
        view.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(
                    View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
                if (checked != null) {
                    info.setCheckable(true);
                    info.setChecked(checked.getAsBoolean());
                }
                if (minimumTouchTargetPx > 0 && host.getParent() instanceof ViewGroup) {
                    Rect bounds = new Rect();
                    host.getHitRect(bounds);
                    expandToMinimum(bounds, minimumTouchTargetPx);
                    info.setBoundsInParent(bounds);
                }
            }
        });
    }

    private static void expandToMinimum(Rect bounds, int minimumPx) {
        int missingWidth = Math.max(0, minimumPx - bounds.width());
        int missingHeight = Math.max(0, minimumPx - bounds.height());
        bounds.left -= missingWidth / 2;
        bounds.right += missingWidth - missingWidth / 2;
        bounds.top -= missingHeight / 2;
        bounds.bottom += missingHeight - missingHeight / 2;
    }
}
