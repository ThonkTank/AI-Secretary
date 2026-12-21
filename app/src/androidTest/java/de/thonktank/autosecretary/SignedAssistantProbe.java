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
    private static final java.util.regex.Pattern READING = java.util.regex.Pattern.compile("Einlesen (\\d+) %");
    private SignedAssistantProbe() { }

    static long verify(Instrumentation runner) {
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
        long start = SystemClock.uptimeMillis();
        act(send, AccessibilityNodeInfo.ACTION_CLICK, null, "send message");
        long elapsed = awaitProposal(ui, start);
        // A bare title now needs a rhythm decision before the proposal is executable.
        await(ui, "missing recurrence", 15_000, node ->
                text(node.getText()).contains("Einmalig oder regelmäßig?"));
        act(awaitAction(ui, "Einmalig"), AccessibilityNodeInfo.ACTION_CLICK, null, "choose recurrence");
        awaitAction(ui, "Bestätigen");
        return elapsed;
    }

    // Keep the three-minute stall limit. Only visible changes in actual model input progress
    // grant additional time on a slow cold start. A spinner cannot extend the deadline.
    private static long awaitProposal(UiAutomation ui, long start) {
        long lastAdvance = start;
        int highest = 0;
        while (SystemClock.uptimeMillis() - start < 360_000 &&
                SystemClock.uptimeMillis() - lastAdvance < 180_000) {
            var root = ui.getRootInActiveWindow();
            if (find(root, node -> text(node.getText()).contains("Neu: Staubsaugen")) != null)
                return SystemClock.uptimeMillis() - start;
            var reading = find(root, node -> text(node.getText()).contains(" · Einlesen "));
            if (reading != null) {
                var match = READING.matcher(text(reading.getText()));
                if (match.find()) {
                    int percentage = Integer.parseInt(match.group(1));
                    if (percentage > highest && percentage < 100) {
                        highest = percentage;
                        lastAdvance = SystemClock.uptimeMillis();
                    }
                }
            }
            SystemClock.sleep(400);
        }
        throw new AssertionError("Missing local model proposal after " + (SystemClock.uptimeMillis() - start)
                + " ms, last visible input progress " + highest + "%");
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
