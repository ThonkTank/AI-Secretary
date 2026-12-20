package de.thonktank.autosecretary;

import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.TaskDefinitions;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets;
import de.thonktank.autosecretary.domain.usecase.LoadTodayQueue;
import de.thonktank.autosecretary.data.local.RoomTodayQueueReader;
import de.thonktank.autosecretary.domain.model.CapacityResource;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import de.thonktank.autosecretary.data.local.TaskEntityMapper;
import de.thonktank.autosecretary.data.local.StepTemplateDao;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.data.local.OccurrenceDao;
import de.thonktank.autosecretary.data.local.RewardDao;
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
import de.thonktank.autosecretary.data.local.RoomFlowOfferRepository;
import de.thonktank.autosecretary.data.local.RoomCapacityCatalog;
import de.thonktank.autosecretary.data.local.RoomExecutionStepRepository;
import de.thonktank.autosecretary.data.local.RoomStepTemplateRepository;
import de.thonktank.autosecretary.data.local.RoomStepTransferRepository;
import de.thonktank.autosecretary.data.local.RoomOccurrenceRepository;
import de.thonktank.autosecretary.data.local.RoomRewardRepository;
import de.thonktank.autosecretary.data.local.RoomTodayPlacementRepository;
import de.thonktank.autosecretary.data.local.RoomTransactionRunner;
import de.thonktank.autosecretary.domain.repository.CapacityCatalog;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.FlowOfferRepository;
import de.thonktank.autosecretary.domain.repository.ExecutionStepRepository;
import de.thonktank.autosecretary.domain.repository.StepTemplateRepository;
import de.thonktank.autosecretary.domain.repository.TodayPlacementRepository;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;

import java.time.LocalDate;
import java.util.List;

/** Composes the real Room adapters for cross-slice integration tests. */
final class RoomRepositoryFixture {
    final CatalogRepository catalog;
    final ExecutionStepRepository steps;
    final StepTemplateRepository stepTemplates;
    final RoomStepTransferRepository transfers;
    final RoomOccurrenceRepository today;
    final RoomRewardRepository rewards;
    final TodayPlacementRepository placements;
    final FlowOfferRepository flows;
    final CapacityCatalog capacities;
    final TransactionRunner transactions;
    final de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository graphDefinitions;
    final de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository graphRuns;

    private final StepTemplateDao templates;
    private final OccurrenceDao history;
    private final RewardDao bookings;
    private final RoomTodayQueueReader queue;

    RoomRepositoryFixture(AppDatabase database) {
        queue = new RoomTodayQueueReader(database);
        templates = database.stepTemplates();
        history = database.occurrences();
        bookings = database.rewards();
        transactions = new RoomTransactionRunner(database);
        catalog = new RoomCatalogRepository(database);
        steps = new RoomExecutionStepRepository(database, transactions);
        stepTemplates = new RoomStepTemplateRepository(database);
        transfers = new RoomStepTransferRepository(database);
        today = new RoomOccurrenceRepository(database);
        rewards = new RoomRewardRepository(database);
        placements = new RoomTodayPlacementRepository(database.todayPlacements());
        flows = new RoomFlowOfferRepository(database);
        capacities = new RoomCapacityCatalog(database);
        graphDefinitions = new de.thonktank.autosecretary.data.local.RoomFlowGraphDefinitionRepository(database, stepTemplates);
        graphRuns = new de.thonktank.autosecretary.data.local.RoomFlowGraphRunRepository(database);
    }

    /** Seed historical evidence independently of the current balance. */
    void insertBookingRow(RewardBooking booking) {
        bookings.insertRewardBooking(RewardBookingEntity.fromDomain(booking));
    }

    TaskStepTemplate findTemplate(String id) {
        var row = templates.template(id);
        return row == null ? null : new TaskEntityMapper().toDomain(row);
    }

    void putCapacityResource(CapacityResource value) {
        transactions.inTransaction(() -> {
            capacities.save(List.of(new CapacityCatalog.Change(findCapacityResource(value.id), value)));
            return null;
        });
    }

    CapacityResource findCapacityResource(String id) {
        return capacities.capacityResourcesFor(java.util.Set.of(id)).stream().findFirst().orElse(null);
    }

    List<Occurrence> allOccurrences() {
        return history.allOccurrences().stream().map(new TaskEntityMapper()::toDomain).toList();
    }

    List<ComboObligation> openComboObligations(String owner, TaskSlot slot) {
        return rewards.openComboObligations().stream()
                .filter(row -> row.ownerId.equals(owner) && row.slot == slot).toList();
    }

    List<ComboObligation> resolvedComboObligations(String owner, TaskSlot slot, String occurrenceId, LocalDate day) {
        return bookings.resolvedComboObligations(owner, List.of(slot.storageCode), occurrenceId, day.toString())
                .stream().map(row -> row.toDomain()).toList();
    }

    Occurrence findOccurrence(TaskId task, LocalDate day, TaskSlot slot) {
        return occurrences(task).stream()
                .filter(row -> row.slot == slot && row.scheduledOn.equals(day))
                .findFirst().orElse(null);
    }

    List<Occurrence> occurrences(TaskId task) {
        return history.occurrencesForTask(task.value).stream().map(new TaskEntityMapper()::toDomain).toList();
    }

    TaskDefinitions definitions(Clock clock, IdGenerator ids) {
        return new TaskDefinitions(catalog, stepTemplates, today, transactions, clock, ids);
    }

    TodayExecution execution(Clock clock) {
        return execution(clock, ComboPolicySource.defaults());
    }

    TodayExecution execution(Clock clock, ComboPolicySource policies) {
        return new TodayExecution(catalog, steps, today, placements, transactions, clock,
                new RewardAccounting(catalog, rewards, policies), FlowProgression.NONE, StepExecutionService.RestPause.NONE);
    }

    LoadDashboard dashboard() {
        var graph = new LoadGraphFlowSheets(
                steps, rewards, flows, capacities, graphRuns);
        return new LoadDashboard(catalog, steps, today, rewards, placements,
                transactions, graph, new LoadTodayQueue(queue, placements, graph));
    }
}
