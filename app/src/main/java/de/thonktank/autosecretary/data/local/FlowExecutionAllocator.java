package de.thonktank.autosecretary.data.local;

import android.database.Cursor;
import androidx.sqlite.db.SupportSQLiteDatabase;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository.Allocation;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository.Demand;

import java.util.*;

/** One reservation per run, including old counters that lag behind retained occurrence history. */
final class FlowExecutionAllocator {
    private final SupportSQLiteDatabase db;

    FlowExecutionAllocator(SupportSQLiteDatabase db) { this.db = db; }

    Map<String, Allocation> reserve(Map<String, Demand> requests) {
        Map<String, Counter> counters = new LinkedHashMap<>();
        query("SELECT r.id,r.nextExecutionSequence,p.sortOrder,"
                + "(SELECT COALESCE(MAX(flowExecutionSequence),0) FROM occurrences WHERE flowRunId=r.id) "
                + "FROM step_flow_runs r LEFT JOIN flow_task_sheet_placements p ON p.taskId=r.taskId AND p.slot=r.slot "
                + "WHERE r.collected=0 AND r.cancelled=0 AND r.id IN ", new ArrayList<>(requests.keySet()), row -> {
            String id = row.getString(0);
            counters.put(id, new Counter(id, requests.get(id), row));
        });
        if (counters.size() != requests.size())
            throw new IllegalStateException("No active flow execution to attach an occurrence to");

        // A legacy key can disagree with its sequence column. Probe only proposed keys.
        // Each collision requires a replacement, preserving all free numbers in between.
        List<Counter> pending = new ArrayList<>(counters.values());
        while (!pending.isEmpty()) {
            List<String> keys = new ArrayList<>();
            for (Counter counter : pending) counter.propose(keys);
            Set<String> occupied = new HashSet<>();
            query("SELECT sourceKey FROM occurrences WHERE sourceKey IN ", keys, row -> occupied.add(row.getString(0)));
            pending.removeIf(counter -> counter.accept(occupied));
        }

        Map<String, Allocation> result = new HashMap<>();
        for (Counter counter : counters.values())
            result.put(counter.id, new Allocation(counter.order, counter.sequences));
        for (Counter counter : counters.values())
            db.execSQL("UPDATE step_flow_runs SET nextExecutionSequence=?,updatedAtEpochMillis=? WHERE id=?",
                    new Object[]{counter.next, counter.demand.now, counter.id});
        return result;
    }

    private void query(String prefix, List<String> ids, java.util.function.Consumer<Cursor> read) {
        for (int i = 0; i < ids.size(); i += RoomIdQueries.LIMIT) {
            var batch = ids.subList(i, Math.min(i + RoomIdQueries.LIMIT, ids.size()));
            String params = String.join(",", Collections.nCopies(batch.size(), "?"));
            try (Cursor rows = db.query(prefix + "(" + params + ")", batch.toArray())) {
                while (rows.moveToNext()) read.accept(rows);
            }
        }
    }

    private static final class Counter {
        final String id;
        final Demand demand;
        final Integer order;
        final List<Integer> sequences = new ArrayList<>();
        int next;

        Counter(String id, Demand demand, Cursor row) {
            this.id = id;
            this.demand = demand;
            order = row.isNull(2) ? null : row.getInt(2);
            int stored = Math.toIntExact(row.getLong(1));
            if (stored < 0) throw new IllegalArgumentException("Invalid flow execution counter");
            next = Math.max(stored, Math.addExact(Math.toIntExact(row.getLong(3)), 1));
        }

        void propose(List<String> keys) {
            int end = Math.addExact(next, demand.count - sequences.size());
            for (int n = next; n < end; n++) keys.add(Occurrence.flowStepKey(id, n));
        }

        boolean accept(Set<String> occupied) {
            int end = Math.addExact(next, demand.count - sequences.size());
            for (; next < end; next++)
                if (!occupied.contains(Occurrence.flowStepKey(id, next))) sequences.add(next);
            return sequences.size() == demand.count;
        }
    }
}
