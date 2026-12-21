package de.thonktank.autosecretary.presentation;

import de.thonktank.autosecretary.CurrentDayPreparation;
import de.thonktank.autosecretary.presentation.today.DashboardProjection;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;

import java.time.LocalDate;

public final class DashboardPresenter {
    private final LoadDashboard loadDashboard;
    private final DashboardProjection mapper;
    private final CurrentDayPreparation currentDay;

    public DashboardPresenter(LoadDashboard loadDashboard,
                              DashboardProjection mapper, CurrentDayPreparation currentDay) {
        this.loadDashboard = loadDashboard;
        this.mapper = mapper;
        this.currentDay = currentDay;
    }

    public TodayUiModel loadOverview(LocalDate today) {
        return mapper.mapOverview(loadDashboard.execute(today), today);
    }

    public LocalDate prepareDate() { return currentDay.prepareDate(); }

    public boolean prepare() {
        return currentDay.prepare();
    }
}
