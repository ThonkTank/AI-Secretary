package de.thonktank.autosecretary.presentation.today;

/** Exercises defensive rendering of a stale focus without reopening the overview constructor. */
public final class TodayOverviewFixtures {
    private TodayOverviewFixtures() { }

    public static TodayUiModel withFocus(TodayUiModel overview, FocusTaskUiModel focus) {
        return overview.withUpdatedFocus(focus);
    }
}
