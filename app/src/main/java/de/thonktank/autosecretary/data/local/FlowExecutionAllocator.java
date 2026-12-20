package de.thonktank.autosecretary.data.local;

import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository.Allocation;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository.Demand;

import java.util.*;

/** One reservation per run, including old counters that lag behind retained occurrence history. */
final class FlowExecutionAllocator {
    private final FlowRunDao dao;
    private final RoomIdQueries ids;

    FlowExecutionAllocator(FlowRunDao dao, RoomIdQueries ids) {
        this.dao = dao;
        this.ids = ids;
    }

    Map<String, Allocation> reserve(Map<String, Demand> requests) {
        List<Counter> counters = new ArrayList<>();
        for (var row : ids.byId(new ArrayList<>(requests.keySet()), dao::counters))
            counters.add(new Counter(row, requests.get(row.id)));
        if (counters.size() != requests.size())
            throw new IllegalStateException("No active flow execution to attach an occurrence to");

        // A legacy key can disagree with its sequence column. Probe only proposed keys.
        // Each collision requires a replacement, preserving all free numbers in between.
        List<Counter> pending = new ArrayList<>(counters);
        while (!pending.isEmpty()) {
            List<String> keys = new ArrayList<>();
            for (Counter counter : pending) counter.propose(keys);
            Set<String> occupied = new HashSet<>(ids.byId(keys, dao::occupiedKeys));
            pending.removeIf(counter -> counter.accept(occupied));
        }

        Map<String, Allocation> result = new HashMap<>();
        for (Counter counter : counters)
            result.put(counter.id, new Allocation(counter.order, counter.sequences));
        for (Counter counter : counters)
            if (dao.advanceCounter(counter.id, counter.next, counter.demand.now) != 1)
                throw new IllegalStateException("Execution disappeared during allocation");
        return result;
    }

    private static final class Counter {
        final String id;
        final Demand demand;
        final Integer order;
        final List<Integer> sequences = new ArrayList<>();
        int next;

        Counter(FlowRunDao.Counter row, Demand demand) {
            id = row.id;
            this.demand = demand;
            order = row.sortOrder;
            int stored = Math.toIntExact(row.nextExecutionSequence);
            if (stored < 0) throw new IllegalArgumentException("Invalid flow execution counter");
            next = Math.max(stored, Math.addExact(Math.toIntExact(row.highestUsed), 1));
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
