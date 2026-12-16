package de.thonktank.autosecretary.presentation;

import de.thonktank.autosecretary.R;
import de.thonktank.autosecretary.domain.model.StepAmount;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.presentation.today.DashboardProjection;

/** Resolves Today labels against the app's current resources. */
public final class DashboardTexts implements DashboardProjection.Labels {
    private final UiTextProvider texts;
    private final StepTextFormatter steps;

    public DashboardTexts(UiTextProvider texts) {
        this.texts = texts;
        steps = new StepTextFormatter(texts);
    }

    public static DashboardProjection projection(UiTextProvider texts) {
        return new DashboardProjection(new DashboardTexts(texts));
    }

    @Override public String markDone() { return texts.text(R.string.next_mark_done); }
    @Override public String allDone() { return texts.text(R.string.next_all_done); }
    @Override public String tomorrow() { return texts.text(R.string.task_tomorrow); }
    @Override public String compactAmount(StepAmount amount) { return steps.compactAmount(amount); }
    @Override public String tau(int xp) { return texts.text(R.string.journal_tau, xp); }

    @Override public String placement(TaskSlot slot) {
        int label = switch (slot) {
            case MORNING -> R.string.slot_morning;
            case MIDDAY -> R.string.slot_midday;
            case EVENING -> R.string.slot_evening;
            case LATER -> R.string.slot_later;
        };
        return texts.text(R.string.today_placement_label, texts.text(label));
    }

    @Override public String softTime(TaskSlot slot, boolean ongoing) {
        if (ongoing) return texts.text(R.string.soft_time_ongoing);
        if (slot == TaskSlot.MORNING) return texts.text(R.string.soft_time_morning);
        if (slot == TaskSlot.MIDDAY) return texts.text(R.string.soft_time_midday);
        if (slot == TaskSlot.EVENING) return texts.text(R.string.soft_time_evening);
        return texts.text(R.string.soft_time_later);
    }
}
