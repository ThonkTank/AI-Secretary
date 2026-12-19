package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import java.time.LocalDate;
import java.util.Objects;

/** Independent reference from the complete dashboard, including history, backlogs and rewards. */
public final class AgendaReference {
    private AgendaReference() {}

    public static TodayAgenda all(Dashboard dashboard, LocalDate day) {
        return new TodayAgenda(day, TodayQueue.visible(dashboard, day).stream().map(row ->
                new TodayAgenda.Item(row, day, row.task == null ? java.util.List.of() : row.task.steps)).toList());
    }

    public static TodayAgenda.Focus focus(Dashboard dashboard, LocalDate day) {
        var rows = all(dashboard, day).items;
        Long next = dashboard.flowRuns.stream().map(run -> run.readyAtEpochMillis)
                .filter(Objects::nonNull).min(Long::compare).orElse(null);
        return new TodayAgenda.Focus(day, rows.isEmpty() ? null : rows.get(0),
                rows.size() > 1 ? rows.get(1).title : null, next);
    }
}
