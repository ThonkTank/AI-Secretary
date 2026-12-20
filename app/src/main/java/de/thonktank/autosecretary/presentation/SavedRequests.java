package de.thonktank.autosecretary.presentation;

import android.os.Bundle;
import androidx.lifecycle.SavedStateHandle;

import java.util.ArrayList;
import java.util.List;

/** Per-screen process state. The ViewModel serializes ID allocation and publication. */
public abstract class SavedRequests<R extends HostRequest<R>> {
    private static final String ITEMS = "items";
    private static final String ID = "id";
    private final SavedStateHandle state;
    private final String queueKey;
    private final String sequenceKey;
    private final String prefix;
    private long sequence;

    protected SavedRequests(SavedStateHandle state, String queueKey, String sequenceKey, String prefix) {
        this.state = state;
        this.queueKey = queueKey;
        this.sequenceKey = sequenceKey;
        this.prefix = prefix;
        Long saved = state.get(sequenceKey);
        sequence = saved == null ? 0L : saved;
    }

    protected abstract void write(Bundle item, R request);
    protected abstract R read(String id, Bundle item);

    public final String nextId() {
        state.set(sequenceKey, ++sequence);
        return prefix + sequence;
    }

    public final void save(List<R> requests) {
        ArrayList<Bundle> items = new ArrayList<>(requests.size());
        for (R request : requests) {
            Bundle item = new Bundle();
            item.putString(ID, request.id);
            write(item, request);
            items.add(item);
        }
        Bundle result = new Bundle();
        result.putParcelableArrayList(ITEMS, items);
        state.set(queueKey, result);
    }

    @SuppressWarnings("deprecation")
    public final PendingRequests<R> restore() {
        Bundle saved = state.get(queueKey);
        ArrayList<?> items = saved == null ? null : saved.getParcelableArrayList(ITEMS);
        ArrayList<R> result = new ArrayList<>();
        long previous = sequence;
        if (items == null) return PendingRequests.copyOf(result);
        for (Object value : items) {
            if (!(value instanceof Bundle item)) continue;
            String id = item.getString(ID);
            try {
                result.add(read(id, item));
            } catch (IllegalArgumentException | NullPointerException ignored) {
                // A malformed or obsolete item must not hide the rest of the queue.
                continue;
            }
            if (id.startsWith(prefix)) {
                try {
                    sequence = Math.max(sequence, Long.parseLong(id.substring(prefix.length())));
                } catch (NumberFormatException ignored) {
                    // Opaque legacy IDs still name valid work but cannot advance the counter.
                }
            }
        }
        // An acknowledgement may erase the last evidence of this ID before the next save.
        if (sequence > previous) state.set(sequenceKey, sequence);
        return PendingRequests.copyOf(result);
    }
}
