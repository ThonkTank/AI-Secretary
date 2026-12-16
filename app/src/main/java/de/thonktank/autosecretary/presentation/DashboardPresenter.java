package de.thonktank.autosecretary.presentation;

import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.CurrentDayPreparation;
import de.thonktank.autosecretary.presentation.today.DashboardProjection;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.model.Dashboard;

import java.time.LocalDate;

public final class DashboardPresenter {
    private final Clock clock;
    private final LoadDashboard loadDashboard;
    private final DashboardProjection mapper;
    private final CurrentDayPreparation currentDay;

    public DashboardPresenter(Clock clock, LoadDashboard loadDashboard,
                              DashboardProjection mapper, CurrentDayPreparation currentDay) {
        this.clock = clock;
        this.loadDashboard = loadDashboard;
        this.mapper = mapper;
        this.currentDay = currentDay;
    }

    public TodayUiModel load() {
        return load(clock.today());
    }

    public TodayUiModel load(LocalDate today) {
        return mapper.map(loadDomain(today), today);
    }

    public TodayUiModel loadOverview(LocalDate today) {
        return mapper.mapOverview(loadDomain(today), today);
    }

    public Dashboard loadDomain(LocalDate today) {
        return loadDashboard.execute(today);
    }

    public LocalDate prepareDate() { return currentDay.prepareDate(); }

    public boolean prepare() {
        return currentDay.prepare();
    }
}
