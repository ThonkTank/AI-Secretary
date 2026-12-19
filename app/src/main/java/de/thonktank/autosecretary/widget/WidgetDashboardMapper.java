package de.thonktank.autosecretary.widget;

import java.util.ArrayList;
import java.util.List;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.today.TodayAgenda;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.presentation.StepTextFormatter;
import de.thonktank.autosecretary.presentation.UiTextProvider;

/** Maps the dated focus directly into the widget-owned presentation model. */
public final class WidgetDashboardMapper {
    private final UiTextProvider texts;
    private final StepTextFormatter stepTexts;

    public WidgetDashboardMapper(UiTextProvider texts) {
        this.texts = texts;
        this.stepTexts = new StepTextFormatter(texts);
    }

    public WidgetDashboardUiModel map(TodayAgenda.Focus focus) {
        var item = focus.first;
        if (item == null) return WidgetDashboardUiModel.empty();
        boolean flow = item.kind == TodayPlacement.Kind.FLOW_TASK_SHEET;
        List<WidgetStepUiModel> steps = new ArrayList<>();
        int remaining = 0;
        for (var step : item.steps) {
            if (!step.done) remaining++;
            String subtitle = stepTexts.format(step.amount, step.note);
            steps.add(!step.directlyToggleable ? WidgetStepUiModel.requiringApp(step.id, step.title, subtitle, step.done)
                    : WidgetStepUiModel.of(step.id, step.title, subtitle, step.done));
        }
        int action = item.terminal ? R.string.condition_met
                : steps.isEmpty() ? R.string.action_complete
                : remaining == 0 ? R.string.action_complete_all : R.string.action_complete_rest;
        var task = flow
                ? WidgetTaskUiModel.requiringApp(item.taskId.value, item.id, item.title, false, texts.text(action), steps)
                : WidgetTaskUiModel.of(item.taskId.value, item.kind == TodayPlacement.Kind.TASK ? "" : item.id,
                        item.title, item.overdue, item.terminal, texts.text(action), steps);
        return WidgetDashboardUiModel.of(task, focus.afterTitle);
    }
}
