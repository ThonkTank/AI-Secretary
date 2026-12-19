package de.thonktank.autosecretary;

import java.util.List;
import java.time.LocalDate;
import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import de.thonktank.autosecretary.data.local.TaskEntityMapper;
import de.thonktank.autosecretary.data.local.TodayDao;
import de.thonktank.autosecretary.data.local.RewardBookingEntity;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.FlowProgression;
import de.thonktank.autosecretary.domain.usecase.RewardAccounting;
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

    private final TodayDao history;

    RoomRepositoryFixture(AppDatabase database) {
        history = database.today();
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

    /** Seed historical evidence independently of the current balance. */
    void insertBookingRow(RewardBooking booking) {
        history.insertRewardBooking(RewardBookingEntity.fromDomain(booking));
    }

    CapacityResource findCapacityResource(String id) {
        return flows.capacityResourcesFor(List.of(id)).stream().findFirst().orElse(null);
    }

    List<Occurrence> allOccurrences() {
        return history.allOccurrences().stream().map(new TaskEntityMapper()::toDomain).toList();
    }

    List<ComboObligation> openComboObligations(String owner, TaskSlot slot) {
        return today.openComboObligations().stream()
                .filter(row -> row.ownerId.equals(owner) && row.slot == slot).toList();
    }

    List<ComboObligation> resolvedComboObligations(String owner, TaskSlot slot, String occurrenceId, LocalDate day) {
        return history.resolvedComboObligations(owner, List.of(slot.storageCode), occurrenceId, day.toString())
                .stream().map(row -> row.toDomain()).toList();
    }

    List<Occurrence> occurrences(TaskId task) {
        return history.occurrencesForTask(task.value).stream().map(new TaskEntityMapper()::toDomain).toList();
    }

    TodayExecution execution(Clock clock) {
        return execution(clock, ComboPolicySource.defaults());
    }

    TodayExecution execution(Clock clock, ComboPolicySource policies) {
        return new TodayExecution(catalog, steps, today, placements, transactions, clock,
                new RewardAccounting(catalog, today, policies), FlowProgression.NONE, StepExecutionService.RestPause.NONE);
    }

    de.thonktank.autosecretary.domain.usecase.LoadDashboard dashboard() {
        return new de.thonktank.autosecretary.domain.usecase.LoadDashboard(catalog, steps, today, placements,
                transactions, new de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets(
                steps, today, flows, graphDefinitions, graphRuns));
    }
}
