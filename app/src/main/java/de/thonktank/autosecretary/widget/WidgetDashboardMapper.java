package de.thonktank.autosecretary.widget;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.model.Dashboard;
import de.thonktank.autosecretary.domain.model.DashboardTask;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardPolicy;
import de.thonktank.autosecretary.domain.model.Task;
import de.thonktank.autosecretary.domain.model.FlowTaskSheet;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.presentation.StepTextFormatter;
import de.thonktank.autosecretary.presentation.UiTextProvider;

/** Maps domain dashboard data directly into the widget-owned presentation model. */
public final class WidgetDashboardMapper {
    private final UiTextProvider texts;
    private final StepTextFormatter stepTexts;

    public WidgetDashboardMapper(UiTextProvider texts) {
        this.texts = texts;
        this.stepTexts = new StepTextFormatter(texts);
    }

    public WidgetDashboardUiModel map(Dashboard dashboard, LocalDate today) {
        List<TodayQueue.Entry> visible = TodayQueue.visible(dashboard, today);
        if (visible.isEmpty()) return WidgetDashboardUiModel.empty();
        TodayQueue.Entry focus = visible.get(0);
        String afterTitle = visible.size() > 1 ? visible.get(1).title() : null;
        return WidgetDashboardUiModel.of(focus.sheet == null
                ? task(focus.task, today) : task(focus.sheet), afterTitle);
    }

    private WidgetTaskUiModel task(DashboardTask item, LocalDate today) {
        Task task = item.task;
        List<WidgetStepUiModel> steps = new ArrayList<>();
        int remaining = 0;
        for (OccurrenceStep step : item.steps) {
            boolean done = item.done || step.done;
            if (!done) remaining++;
            steps.add(WidgetStepUiModel.of(step.id, step.text,
                    stepTexts.format(step.prescription.amount, step.note), done));
        }
        boolean overdue = !item.done && RewardPolicy.lateDays(task, item.occurrence, today) > 0;
        boolean terminal = !task.conditionText.isEmpty();
        int action = terminal ? R.string.condition_met
                : steps.isEmpty() ? R.string.action_complete
                : remaining == 0 ? R.string.action_complete_all : R.string.action_complete_rest;
        return WidgetTaskUiModel.of(task.id.value, item.occurrence == null ? ""
                : item.occurrence.id, task.title, overdue, terminal, texts.text(action), steps);
    }

    private WidgetTaskUiModel task(FlowTaskSheet sheet) {
        List<WidgetStepUiModel> steps = new ArrayList<>();
        for (FlowTaskSheet.Entry entry : sheet.entries) {
            if (entry.kind == FlowTaskSheet.Entry.Kind.COLLECTION) {
                steps.add(WidgetStepUiModel.requiringApp(entry.targetId, entry.title, "", false));
                continue;
            }
            de.thonktank.autosecretary.domain.model.StepPrescription prescription =
                    entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE
                            ? entry.candidateTemplate.prescription : entry.runStep.prescription;
            String note = entry.kind == FlowTaskSheet.Entry.Kind.CANDIDATE
                    ? entry.candidateTemplate.note : entry.runStep.note;
            steps.add(WidgetStepUiModel.requiringApp(entry.targetId, entry.title,
                    stepTexts.format(prescription.amount, note), false));
        }
        return WidgetTaskUiModel.requiringApp(sheet.task.id.value, sheet.placement.id,
                sheet.task.title, false, texts.text(R.string.action_complete_rest), steps);
    }
}
