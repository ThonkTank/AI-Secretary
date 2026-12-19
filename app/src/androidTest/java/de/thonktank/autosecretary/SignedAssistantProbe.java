package de.thonktank.autosecretary;

import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.function.Predicate;

/** Exercises the user-visible model path against the exact release APK using platform APIs. */
final class SignedAssistantProbe {
    private SignedAssistantProbe() { }

    static void verify(Instrumentation runner) {
        var app = runner.getTargetContext();
        Intent launch = app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
        if (launch == null) throw new AssertionError("Candidate has no launch intent");
        runner.startActivitySync(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        UiAutomation ui = runner.getUiAutomation();
        var tab = await(ui, "assistant tab", 15_000, node -> node.isClickable()
                && "Assistent".contentEquals(text(node.getText())));
        act(tab, AccessibilityNodeInfo.ACTION_CLICK, null, "open assistant");
        var input = await(ui, "message input", 15_000, AccessibilityNodeInfo::isEditable);
        Bundle message = new Bundle();
        message.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                "Lege eine Aufgabe Staubsaugen an.");
        act(input, AccessibilityNodeInfo.ACTION_SET_TEXT, message, "enter message");
        var send = awaitAction(ui, "Senden");
        act(send, AccessibilityNodeInfo.ACTION_CLICK, null, "send message");
        await(ui, "local model proposal", 180_000, node ->
                text(node.getText()).contains("Neu: Staubsaugen"));
        // A bare title now needs a rhythm decision before the proposal is executable.
        await(ui, "missing recurrence", 15_000, node ->
                text(node.getText()).contains("Einmalig oder regelmäßig?"));
        act(awaitAction(ui, "Einmalig"), AccessibilityNodeInfo.ACTION_CLICK, null, "choose recurrence");
        awaitAction(ui, "Bestätigen");
    }

    private static AccessibilityNodeInfo awaitAction(UiAutomation ui, String label) {
        // Compose exposes the action on the parent of the node carrying its description.
        var labeled = await(ui, label, 15_000, node -> label.equals(text(node.getContentDescription()))
                && clickableParent(node) != null);
        return clickableParent(labeled);
    }

    private static AccessibilityNodeInfo clickableParent(AccessibilityNodeInfo node) {
        for (var current = node; current != null; current = current.getParent()) {
            if (current.isClickable()) return current.isEnabled() ? current : null;
        }
        return null;
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString();
    }

    private static void act(AccessibilityNodeInfo node, int action, Bundle args, String description) {
        if (!node.performAction(action, args)) throw new AssertionError("Unable to " + description);
    }

    private static AccessibilityNodeInfo await(UiAutomation ui, String expected, long timeoutMs,
                                               Predicate<AccessibilityNodeInfo> match) {
        long deadline = SystemClock.uptimeMillis() + timeoutMs;
        do {
            var node = find(ui.getRootInActiveWindow(), match);
            if (node != null) return node;
            SystemClock.sleep(150);
        } while (SystemClock.uptimeMillis() < deadline);
        throw new AssertionError("Missing " + expected);
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node, Predicate<AccessibilityNodeInfo> match) {
        if (node == null || !node.isVisibleToUser()) return null;
        if (match.test(node)) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            var child = find(node.getChild(i), match);
            if (child != null) return child;
        }
        return null;
    }
}
