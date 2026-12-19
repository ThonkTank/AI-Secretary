package de.thonktank.autosecretary.presentation;

import androidx.lifecycle.SavedStateHandle;

/** Reconciles the saved request counter with IDs still present in the screen's queue. */
public final class RequestSequence {
    private RequestSequence() {}

    public static long number(String prefix, String id) {
        if (id == null || !id.startsWith(prefix)) return 0L;
        try {
            return Long.parseLong(id.substring(prefix.length()));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    /** An acknowledgement can remove the last evidence of this ID before the next checkpoint. */
    public static void checkpoint(SavedStateHandle state, String key, long sequence) {
        Long previous = state.get(key);
        if (sequence > (previous == null ? 0L : previous)) state.set(key, sequence);
    }
}
