package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.FlowProgression;
import de.thonktank.autosecretary.domain.usecase.StepExecutionService;
import de.thonktank.autosecretary.domain.usecase.TodayExecution;
import de.thonktank.autosecretary.data.local.RoomCatalogRepository;
import de.thonktank.autosecretary.data.local.RoomFlowRepository;
import de.thonktank.autosecretary.data.local.RoomStepRepository;
import de.thonktank.autosecretary.data.local.RoomTodayRepository;
import de.thonktank.autosecretary.data.local.RoomTodayPlacementRepository;
import de.thonktank.autosecretary.data.local.RoomTransactionRunner;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.FlowRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

/** Composes the real Room adapters for cross-slice integration tests. */
final class RoomRepositoryFixture {
    final CatalogRepository catalog;
    final StepRepository steps;
    final TodayRepository today;
    final TodayPlacementRepository placements;
    final FlowRepository flows;
    final TransactionRunner transactions;
    final de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository graphDefinitions;
    final de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository graphRuns;

    RoomRepositoryFixture(AppDatabase database) {
        transactions = new RoomTransactionRunner(database);
        catalog = new RoomCatalogRepository(database);
        steps = new RoomStepRepository(database, transactions);
        today = new RoomTodayRepository(database);
        placements = new RoomTodayPlacementRepository(database.todayPlacements());
        flows = new RoomFlowRepository(database);
        graphDefinitions = new de.thonktank.autosecretary.data.local.SqlFlowGraphDefinitionRepository(
                () -> database.getOpenHelper().getWritableDatabase(), steps);
        graphRuns = new de.thonktank.autosecretary.data.local.SqlFlowGraphRunRepository(
                () -> database.getOpenHelper().getWritableDatabase());
    }

    TodayExecution execution(Clock clock) {
        return execution(clock, ComboPolicySource.defaults());
    }

    TodayExecution execution(Clock clock, ComboPolicySource policies) {
        return new TodayExecution(catalog, steps, today, placements, transactions, clock,
                policies, FlowProgression.NONE, StepExecutionService.RestPause.NONE);
    }

    de.thonktank.autosecretary.domain.usecase.LoadDashboard dashboard() {
        return new de.thonktank.autosecretary.domain.usecase.LoadDashboard(catalog, steps, today, placements,
                transactions, new de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets(
                catalog, steps, today, flows, graphDefinitions, graphRuns, transactions));
    }
}
