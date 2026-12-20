package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ExecutionStepReader;
import de.thonktank.autosecretary.domain.repository.TodayQueueReader.FlowRow;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.today.TodayQueue;

import java.util.*;

/** Queue identities first. Only the selected, unheld runtime actions need execution details. */
final class FlowAgenda {
    final Map<String, Sheet> sheets = new LinkedHashMap<>();
    private Long nextDeadline;

    Long nextDeadline() { return nextDeadline; }

    void includeWait(long deadline) {
        if (nextDeadline == null || deadline < nextDeadline) nextDeadline = deadline;
    }

    Sheet sheet(Task task, FlowTaskSheetPlacement placement) {
        return sheets.computeIfAbsent(placement.id, ignored -> new Sheet(task, placement));
    }

    Map<String, OccurrenceStep> details(List<TodayQueue.Position> rows, TodayQueue.Selection selection,
                                        ExecutionStepReader steps) {
        List<String> ids = new ArrayList<>();
        for (var row : rows) if (row.kind == TodayPlacement.Kind.FLOW_TASK_SHEET) {
            var held = selection.heldSteps(row);
            for (var action : sheets.get(row.id).running)
                if (!action.collection() && !held.contains(action.stepId)) ids.add(action.stepId);
        }
        return ids.isEmpty() ? Collections.emptyMap() : steps.openFlowOffers(ids);
    }

    static final class Sheet {
        final Task task;
        final FlowTaskSheetPlacement placement;
        private final List<FlowRow> running = new ArrayList<>();
        private final Map<String, TaskStepTemplate> starts = new LinkedHashMap<>();

        Sheet(Task task, FlowTaskSheetPlacement placement) {
            this.task = task;
            this.placement = placement;
        }

        void add(FlowRow action) { running.add(action); }

        void add(FlowCandidate candidate, TaskStepTemplate template) {
            starts.put(candidate.id, template);
        }

        List<String> ids() {
            List<String> result = new ArrayList<>();
            for (var action : running) result.add(action.targetId());
            result.addAll(starts.keySet());
            return result;
        }

        TodayAgenda.Item item(TodayQueue.Position row, Set<String> held, Map<String, OccurrenceStep> offers) {
            List<TodayAgenda.Step> result = new ArrayList<>();
            for (var action : running) {
                if (held.contains(action.targetId())) continue;
                if (action.collection()) {
                    result.add(TodayAgenda.Step.offer(action.runId,
                            FlowTaskSheet.Entry.collectionTitle(action.seedTitle), StepAmount.none(), ""));
                } else {
                    OccurrenceStep offer = offers.get(action.stepId);
                    result.add(TodayAgenda.Step.offer(action.stepId,
                            FlowTaskSheet.Entry.actionTitle(action.seedTitle, action.stepTitle),
                            offer.prescription.amount, offer.note));
                }
            }
            starts.forEach((id, template) -> {
                if (!held.contains(id))
                    result.add(TodayAgenda.Step.offer(id, template.text, template.prescription.amount, template.note));
            });
            return TodayAgenda.Item.flow(row, task, result);
        }
    }
}
