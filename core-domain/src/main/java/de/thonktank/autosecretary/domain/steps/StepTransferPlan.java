package de.thonktank.autosecretary.domain.steps;

import de.thonktank.autosecretary.domain.model.Recurrence;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder.Entry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static de.thonktank.autosecretary.domain.steps.StepTransferResult.*;

/** Pure decision over the pre-transfer state. No intermediate positions are persisted. */
final class StepTransferPlan {
    final StepTransferResult result;
    final List<TemplatePlacement> templates;
    final List<Change> positions;

    static final class Change {
        final String stepId;
        final String occurrenceId;
        final int position;
        final boolean transferred;

        Change(String stepId, String occurrenceId, int position, boolean transferred) {
            this.stepId = stepId;
            this.occurrenceId = occurrenceId;
            this.position = position;
            this.transferred = transferred;
        }
    }

    private StepTransferPlan(StepTransferResult result, List<TemplatePlacement> templates, List<Change> positions) {
        this.result = result;
        this.templates = templates;
        this.positions = positions;
    }

    private static StepTransferPlan unchanged(StepTransferResult result) {
        return new StepTransferPlan(result, List.of(), List.of());
    }

    static StepTransferPlan prepare(Task source, Task target, TemplatePlacement first,
                                    TemplatePlacement anchor, boolean swap,
                                    List<TemplatePlacement> templates, List<OpenStepOrder> orders) {
        Map<TaskId, List<TemplatePlacement>> groups = new HashMap<>();
        for (var step : templates)
            groups.computeIfAbsent(step.taskId, ignored -> new ArrayList<>()).add(step);
        boolean local = source.id.equals(target.id);
        var from = groups.get(source.id);
        var to = groups.computeIfAbsent(target.id, ignored -> new ArrayList<>());
        if (from == null || !canonical(from) || (!local && !canonical(to)) || !validOrders(orders))
            return unchanged(REJECTED_INVALID_POSITION_SEQUENCE);

        if (swap) {
            from.set(first.position, anchor);
            to.set(anchor.position, first);
        } else {
            from.remove(first.position);
            int index = anchor == null ? to.size() : anchor.position;
            if (local && anchor != null && first.position < index) index--;
            if (local && first.position == index) return unchanged(UNCHANGED);
            to.add(index, first);
        }

        List<TemplatePlacement> definitions = new ArrayList<>();
        var sourceRank = rank(source, from, definitions);
        var targetRank = local ? sourceRank : rank(target, to, definitions);
        List<Change> changes = new ArrayList<>();
        if (local) {
            for (OpenStepOrder order : orders)
                place(order, new ArrayList<>(order.steps), sourceRank, changes);
        } else if (!transfer(orders, source, first.id, swap ? anchor.id : null, sourceRank, targetRank, changes)) {
            return unchanged(REJECTED_OCCUPIED_TARGET);
        }
        StepTransferResult result = swap ? STEPS_SWAPPED
                : changes.isEmpty() ? DEFINITION_ONLY_FOR_FUTURE : DEFINITION_AND_TODAY_MOVED;
        return new StepTransferPlan(result, definitions, changes);
    }

    private static boolean canonical(List<TemplatePlacement> templates) {
        Set<String> ids = new HashSet<>();
        for (TemplatePlacement step : templates)
            if (step.position != ids.size() || !ids.add(step.id)) return false;
        return true;
    }

    private static boolean validOrders(List<OpenStepOrder> orders) {
        Set<String> ids = new HashSet<>();
        for (OpenStepOrder order : orders) {
            int position = 0;
            for (Entry entry : order.steps)
                if (entry.position != position++ || !ids.add(entry.id)) return false;
        }
        return true;
    }

    private static Map<String, Integer> rank(Task owner, List<TemplatePlacement> ordered,
                                             List<TemplatePlacement> changes) {
        Map<String, Integer> rank = new HashMap<>();
        boolean once = owner.calendar.recurrence == Recurrence.ONCE;
        for (int i = 0; i < ordered.size(); i++) {
            TemplatePlacement step = ordered.get(i);
            rank.put(step.id, i);
            int mask = once ? 0 : step.weekdayMask;
            int interval = once ? 0 : step.intervalDays;
            if (!owner.id.equals(step.taskId) || i != step.position
                    || step.weekdayMask != mask || step.intervalDays != interval)
                changes.add(new TemplatePlacement(step.id, owner.id, i, mask, interval));
        }
        return rank;
    }

    /** All sources in a slot address its oldest open target. A swap consumes each counterpart once. */
    private static boolean transfer(List<OpenStepOrder> orders, Task source, String moving, String swapWith,
                                    Map<String, Integer> sourceRank, Map<String, Integer> targetRank,
                                    List<Change> changes) {
        Map<TaskSlot, OpenStepOrder> targets = new EnumMap<>(TaskSlot.class);
        Map<TaskSlot, List<OpenStepOrder>> sources = new EnumMap<>(TaskSlot.class);
        for (OpenStepOrder order : orders) {
            if (order.taskId.equals(source.id))
                sources.computeIfAbsent(order.slot, ignored -> new ArrayList<>()).add(order);
            else targets.putIfAbsent(order.slot, order);
        }
        for (var group : sources.entrySet()) {
            OpenStepOrder target = targets.get(group.getKey());
            if (target == null) continue;
            Deque<Entry> counterparts = new ArrayDeque<>();
            for (Entry entry : target.steps) {
                if (swapWith == null && moving.equals(entry.templateId)) return false;
                if (swapWith != null && swapWith.equals(entry.templateId)) counterparts.add(entry);
            }
            List<Entry> incoming = new ArrayList<>();
            Set<String> outgoing = new HashSet<>();
            for (OpenStepOrder order : group.getValue()) {
                if (swapWith != null && counterparts.isEmpty()) break;
                Entry step = order.steps.stream().filter(e -> moving.equals(e.templateId)).findFirst().orElse(null);
                if (step == null) continue;
                List<Entry> remaining = new ArrayList<>(order.steps);
                remaining.remove(step);
                incoming.add(step);
                if (swapWith != null) {
                    Entry other = counterparts.remove();
                    outgoing.add(other.id);
                    remaining.add(other);
                }
                place(order, remaining, sourceRank, changes);
            }
            if (incoming.isEmpty()) continue;
            for (Entry entry : target.steps)
                if (!outgoing.contains(entry.id)) incoming.add(entry);
            place(target, incoming, targetRank, changes);
        }
        return true;
    }

    private static void place(OpenStepOrder order, List<Entry> desired, Map<String, Integer> rank,
                              List<Change> changes) {
        desired.sort(Comparator.comparingInt((Entry e) -> rank.getOrDefault(e.templateId, rank.size() + e.position))
                .thenComparingInt(e -> e.position).thenComparingLong(e -> e.tieOrder));
        for (int i = 0; i < desired.size(); i++) {
            Entry entry = desired.get(i);
            // The input was validated as dense and zero-based, so its original position is an index.
            boolean moved = entry.position >= order.steps.size() || !order.steps.get(entry.position).id.equals(entry.id);
            if (moved || entry.position != i) changes.add(new Change(entry.id, order.occurrenceId, i, moved));
        }
    }
}
