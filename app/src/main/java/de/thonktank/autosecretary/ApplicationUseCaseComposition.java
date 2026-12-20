package de.thonktank.autosecretary;

import de.thonktank.autosecretary.data.local.RoomCatalogRepository;
import de.thonktank.autosecretary.data.local.RoomFlowOfferRepository;
import de.thonktank.autosecretary.data.local.RoomCapacityCatalog;
import de.thonktank.autosecretary.data.local.RoomSetRest;
import de.thonktank.autosecretary.data.local.RoomStepEditRepository;
import de.thonktank.autosecretary.data.local.RoomExecutionStepRepository;
import de.thonktank.autosecretary.data.local.RoomStepTemplateRepository;
import de.thonktank.autosecretary.data.local.RoomStepTransferRepository;
import de.thonktank.autosecretary.data.local.RoomTaskWriteReceipts;
import de.thonktank.autosecretary.data.local.RoomTodayQueueReader;
import de.thonktank.autosecretary.data.local.RoomTodayPlacementRepository;
import de.thonktank.autosecretary.data.local.RoomOccurrenceRepository;
import de.thonktank.autosecretary.data.local.RoomRewardRepository;
import de.thonktank.autosecretary.data.local.RoomTransactionRunner;
import de.thonktank.autosecretary.data.local.RoomFlowGraphDefinitionRepository;
import de.thonktank.autosecretary.data.local.RoomFlowGraphRunRepository;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository;
import de.thonktank.autosecretary.domain.repository.FlowOfferRepository;
import de.thonktank.autosecretary.domain.schedule.MoveScheduleEntry;
import de.thonktank.autosecretary.domain.steps.TransferTaskSteps;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.usecase.AddTodayStep;
import de.thonktank.autosecretary.domain.usecase.ApplyAgentTaskChangeSet;
import de.thonktank.autosecretary.domain.usecase.ApplyComboDecay;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.TaskDefinitions;
import de.thonktank.autosecretary.domain.usecase.EditStep;
import de.thonktank.autosecretary.domain.usecase.EditStepNote;
import de.thonktank.autosecretary.domain.usecase.FlowUseCases;
import de.thonktank.autosecretary.domain.usecase.GraphFlowRuntime;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.LoadAgentTaskCatalog;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.usecase.LoadTodayQueue;
import de.thonktank.autosecretary.domain.usecase.LoadFlowGraph;
import de.thonktank.autosecretary.domain.usecase.LoadFlowRuns;
import de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets;
import de.thonktank.autosecretary.domain.usecase.LoadTaskCatalog;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.domain.usecase.MoveTodayItem;
import de.thonktank.autosecretary.domain.usecase.MoveTodayStep;
import de.thonktank.autosecretary.domain.usecase.RemoveTodayStep;
import de.thonktank.autosecretary.domain.usecase.SaveFlowGraph;
import de.thonktank.autosecretary.domain.usecase.SaveTaskConfiguration;
import de.thonktank.autosecretary.domain.usecase.RewardAccounting;
import de.thonktank.autosecretary.domain.usecase.StepExecutionService;
import de.thonktank.autosecretary.domain.usecase.TodayExecution;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.timer.TimerManager;
import java.util.function.IntSupplier;

/** Concrete composition root for the four focused application slices. */
final class ApplicationUseCaseComposition {
    final TransactionRunner transactions;
    private final Clock clock;
    final CatalogUseCases catalog;
    final TodayUseCases today;
    final FlowUseCases flows;

    ApplicationUseCaseComposition(AppDatabase database, Clock clock, IdGenerator ids,
                                  ComboPolicySource policies) {
        this(database, clock, new SystemMomentSource(), ids, policies);
    }

    ApplicationUseCaseComposition(AppDatabase database, Clock clock,
                                  MomentSource moments, IdGenerator ids,
                                  ComboPolicySource policies) {
        this(database, clock, moments, ids, policies, null);
    }

    ApplicationUseCaseComposition(AppDatabase database, Clock clock, MomentSource moments,
                                  IdGenerator ids, ComboPolicySource policies,
                                  TimerManager timers) {
        this(database, clock, moments, ids, policies, timers,
                () -> UiPreferences.DEFAULT_REST_TIMER_SECONDS);
    }

    ApplicationUseCaseComposition(AppDatabase database, Clock clock, MomentSource moments,
                                  IdGenerator ids, ComboPolicySource policies,
                                  TimerManager timers,
                                  IntSupplier restDefaultSeconds) {
        this.clock = clock;
        RoomTransactionRunner roomTransactions = new RoomTransactionRunner(database, timers);
        transactions = roomTransactions;
        CatalogRepository catalogRepository = new RoomCatalogRepository(database);
        var steps = new RoomExecutionStepRepository(database, transactions);
        var templates = new RoomStepTemplateRepository(database);
        var occurrenceRepository = new RoomOccurrenceRepository(database);
        var rewardRepository = new RoomRewardRepository(database);
        var placements = new RoomTodayPlacementRepository(database.todayPlacements());
        var capacities = new RoomCapacityCatalog(database);
        FlowOfferRepository flowOffers = new RoomFlowOfferRepository(database);

        FlowGraphDefinitionRepository definitions =
                new RoomFlowGraphDefinitionRepository(database, templates);
        FlowGraphRunRepository graphRuns =
                new RoomFlowGraphRunRepository(database);
        var rewards = new RewardAccounting(catalogRepository, rewardRepository, policies);
        GraphFlowRuntime flowRuntime =
                new GraphFlowRuntime(catalogRepository,
                        steps, occurrenceRepository, flowOffers, capacities, definitions, graphRuns,
                        transactions, clock, moments, ids, rewards);
        LoadGraphFlowSheets graphSheets =
                new LoadGraphFlowSheets(steps, rewardRepository, flowOffers, capacities, graphRuns);

        var taskDefinitions = new TaskDefinitions(catalogRepository, templates, occurrenceRepository,
                transactions, clock, ids);
        LoadTaskCatalog loadTaskCatalog = new LoadTaskCatalog(catalogRepository, templates, transactions);
        LoadAgentTaskCatalog loadAgentTaskCatalog = new LoadAgentTaskCatalog(loadTaskCatalog::forIds);
        var receipts = new RoomTaskWriteReceipts(database.catalog());
        catalog = new CatalogUseCases(taskDefinitions,
                loadTaskCatalog,
                new MoveScheduleEntry(catalogRepository, occurrenceRepository, transactions),
                new TransferTaskSteps(catalogRepository::findTask, new RoomStepTransferRepository(database),
                        rewardRepository, transactions),
                new SaveTaskConfiguration(taskDefinitions, receipts), loadAgentTaskCatalog,
                new ApplyAgentTaskChangeSet(taskDefinitions,
                        loadAgentTaskCatalog, receipts));

        var queue = new LoadTodayQueue(new RoomTodayQueueReader(database), placements, graphSheets);
        LoadDashboard dashboard = new LoadDashboard(catalogRepository, steps, occurrenceRepository,
                rewardRepository, placements,
                transactions, graphSheets, queue);
        StepExecutionService.RestPause restPause = timers == null
                ? StepExecutionService.RestPause.NONE
                : new RoomSetRest(database, roomTransactions, timers.sessionStarter(), restDefaultSeconds);
        var execution = new TodayExecution(catalogRepository, steps, occurrenceRepository,
                placements, transactions, clock, rewards, flowRuntime, restPause);
        var stepEdits = new RoomStepEditRepository(database);
        today = new TodayUseCases(execution,
                new MoveTodayStep(steps, occurrenceRepository, transactions),
                new ApplyComboDecay(rewardRepository, transactions, clock, policies),
                new MaterializeDueOccurrences(catalogRepository, steps, occurrenceRepository, placements,
                        flowOffers, transactions, clock, moments, ids),
                dashboard, new MoveTodayItem(
                        placements, queue, transactions, clock),
                new EditStepNote(stepEdits, transactions),
                new EditStep(stepEdits, transactions),
                new AddTodayStep(
                        catalogRepository, templates, steps, occurrenceRepository, transactions, ids, receipts),
                new RemoveTodayStep(templates, steps, stepEdits, transactions));

        flows = new FlowUseCases(flowRuntime,
                new LoadFlowGraph(catalogRepository,
                        templates, capacities, definitions, transactions),
                new SaveFlowGraph(catalogRepository,
                        templates, capacities, definitions, taskDefinitions, ids),
                new LoadFlowRuns(graphRuns, catalogRepository, capacities, transactions));
    }

    CurrentDayPreparation currentDay(Runnable rescheduleWake) {
        return new CurrentDayPreparation(clock, today.loadDashboard, today.materializeDue,
                today.settlePreviousPartialOccurrences, today.applyComboDecay,
                flows.activateReadyFlows, rescheduleWake);
    }
}
