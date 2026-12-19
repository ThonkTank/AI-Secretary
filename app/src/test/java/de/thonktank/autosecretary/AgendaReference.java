package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Set;

/** Independent reference from the complete dashboard, including history, backlogs and rewards. */
public final class AgendaReference {
    private AgendaReference() {}

    public static TodayAgenda all(Dashboard dashboard, LocalDate day) {
        return new TodayAgenda(day, TodayQueue.visible(dashboard, day).stream().map(row ->
                row.sheet == null ? TodayAgenda.Item.task(row, row.task.task, day, row.task.steps, Set.of())
                        : TodayAgenda.Item.flow(row, row.sheet.task,
                                row.sheet.entries.stream().map(AgendaReference::offer).toList())).toList());
    }

    private static TodayAgenda.Step offer(FlowTaskSheet.Entry entry) {
        return switch (entry.kind) {
            case COLLECTION -> TodayAgenda.Step.offer(entry.targetId, entry.title, StepAmount.none(), "");
            case CANDIDATE -> TodayAgenda.Step.offer(entry.targetId, entry.title,
                    entry.candidateTemplate.prescription.amount, entry.candidateTemplate.note);
            case RUN_STEP -> TodayAgenda.Step.offer(entry.targetId, entry.title,
                    entry.runStep.prescription.amount, entry.runStep.note);
        };
    }

    public static TodayAgenda.Focus focus(Dashboard dashboard, LocalDate day) {
        var rows = all(dashboard, day).items;
        Long next = dashboard.flowRuns.stream().map(run -> run.readyAtEpochMillis)
                .filter(Objects::nonNull).min(Long::compare).orElse(null);
        return new TodayAgenda.Focus(day, rows.isEmpty() ? null : rows.get(0),
                rows.size() > 1 ? rows.get(1).title : null, next);
    }
}
