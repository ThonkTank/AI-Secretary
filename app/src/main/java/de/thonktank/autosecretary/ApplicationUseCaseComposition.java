package de.thonktank.autosecretary;

import de.thonktank.autosecretary.data.local.RoomCatalogRepository;
import de.thonktank.autosecretary.data.local.RoomFlowRepository;
import de.thonktank.autosecretary.data.local.RoomSetRest;
import de.thonktank.autosecretary.data.local.RoomStepEditRepository;
import de.thonktank.autosecretary.data.local.RoomStepRepository;
import de.thonktank.autosecretary.data.local.RoomTaskWriteReceipts;
import de.thonktank.autosecretary.data.local.RoomTodayMovementReader;
import de.thonktank.autosecretary.data.local.RoomTodayPlacementRepository;
import de.thonktank.autosecretary.data.local.RoomTodayRepository;
import de.thonktank.autosecretary.data.local.RoomTransactionRunner;
import de.thonktank.autosecretary.data.local.SqlFlowGraphDefinitionRepository;
import de.thonktank.autosecretary.data.local.SqlFlowGraphRunRepository;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository;
import de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository;
import de.thonktank.autosecretary.domain.repository.FlowRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.schedule.MoveScheduleEntry;
import de.thonktank.autosecretary.domain.schedule.MoveTaskPlacement;
import de.thonktank.autosecretary.domain.steps.MoveTaskStep;
import de.thonktank.autosecretary.domain.steps.SwapTaskSteps;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.usecase.AddTodayStep;
import de.thonktank.autosecretary.domain.usecase.ApplyAgentTaskChangeSet;
import de.thonktank.autosecretary.domain.usecase.ApplyComboDecay;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.CreateTask;
import de.thonktank.autosecretary.domain.usecase.DeleteTask;
import de.thonktank.autosecretary.domain.usecase.EditStep;
import de.thonktank.autosecretary.domain.usecase.EditStepNote;
import de.thonktank.autosecretary.domain.usecase.FlowUseCases;
import de.thonktank.autosecretary.domain.usecase.GraphFlowRuntime;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.LoadAgentTaskCatalog;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.usecase.LoadFlowGraph;
import de.thonktank.autosecretary.domain.usecase.LoadFlowRuns;
import de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets;
import de.thonktank.autosecretary.domain.usecase.LoadTaskCatalog;
import de.thonktank.autosecretary.domain.usecase.LoadTaskDetails;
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
import de.thonktank.autosecretary.domain.usecase.UpdateTask;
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
        StepRepository stepRepository = new RoomStepRepository(database, transactions);
        TodayRepository todayRepository = new RoomTodayRepository(database);
        var placements = new RoomTodayPlacementRepository(database.todayPlacements());
        FlowRepository flowRepository = new RoomFlowRepository(database);

        FlowGraphDefinitionRepository definitions =
                new SqlFlowGraphDefinitionRepository(
                        () -> database.getOpenHelper().getWritableDatabase(), stepRepository);
        FlowGraphRunRepository graphRuns =
                new SqlFlowGraphRunRepository(
                        () -> database.getOpenHelper().getWritableDatabase());
        var rewards = new RewardAccounting(catalogRepository, todayRepository, policies);
        GraphFlowRuntime flowRuntime =
                new GraphFlowRuntime(catalogRepository,
                        stepRepository, todayRepository, flowRepository, definitions, graphRuns,
                        transactions, clock, moments, ids, rewards);
        LoadGraphFlowSheets graphSheets =
                new LoadGraphFlowSheets(stepRepository, todayRepository, flowRepository, definitions, graphRuns);

        CreateTask create = new CreateTask(catalogRepository, stepRepository, todayRepository,
                transactions, clock, ids);
        UpdateTask update = new UpdateTask(catalogRepository, stepRepository, todayRepository,
                transactions, ids, clock);
        LoadTaskCatalog loadTaskCatalog = new LoadTaskCatalog(catalogRepository, stepRepository, transactions);
        LoadAgentTaskCatalog loadAgentTaskCatalog = new LoadAgentTaskCatalog(loadTaskCatalog::forIds);
        var receipts = new RoomTaskWriteReceipts(database.catalog());
        catalog = new CatalogUseCases(create, update,
                new MoveTaskPlacement(catalogRepository, todayRepository, transactions),
                new DeleteTask(catalogRepository, transactions),
                new LoadTaskDetails(catalogRepository, stepRepository, transactions),
                loadTaskCatalog,
                new MoveScheduleEntry(catalogRepository, todayRepository, transactions),
                new MoveTaskStep(catalogRepository, stepRepository, todayRepository, transactions),
                new SwapTaskSteps(catalogRepository, stepRepository, todayRepository, transactions),
                new SaveTaskConfiguration(transactions, create, update, receipts), loadAgentTaskCatalog,
                new ApplyAgentTaskChangeSet(catalogRepository, transactions, create, update,
                        loadAgentTaskCatalog, receipts));

        LoadDashboard dashboard = new LoadDashboard(catalogRepository, stepRepository, todayRepository, placements,
                transactions, graphSheets);
        StepExecutionService.RestPause restPause = timers == null
                ? StepExecutionService.RestPause.NONE
                : new RoomSetRest(database, roomTransactions, timers.sessionStarter(), restDefaultSeconds);
        var execution = new TodayExecution(catalogRepository, stepRepository, todayRepository,
                placements, transactions, clock, rewards, flowRuntime, restPause);
        var stepEdits = new RoomStepEditRepository(database);
        today = new TodayUseCases(execution,
                new MoveTodayStep(stepRepository, todayRepository, transactions),
                new ApplyComboDecay(todayRepository, transactions, clock, policies),
                new MaterializeDueOccurrences(catalogRepository, stepRepository, todayRepository, placements,
                        flowRepository, transactions, clock, moments, ids, definitions),
                dashboard, new MoveTodayItem(
                        placements, new RoomTodayMovementReader(database, graphSheets), transactions, clock),
                new EditStepNote(stepRepository, transactions),
                new EditStep(stepEdits, transactions),
                new AddTodayStep(
                        catalogRepository, stepRepository, todayRepository, transactions, ids, receipts),
                new RemoveTodayStep(catalogRepository, stepRepository, stepEdits, todayRepository, transactions));

        flows = new FlowUseCases(flowRuntime,
                new LoadFlowGraph(catalogRepository,
                        stepRepository, flowRepository, definitions, transactions),
                new SaveFlowGraph(catalogRepository,
                        stepRepository, flowRepository, definitions, transactions, create, ids),
                new LoadFlowRuns(graphRuns, catalogRepository, flowRepository, transactions));
    }

    CurrentDayPreparation currentDay(Runnable rescheduleWake) {
        return new CurrentDayPreparation(clock, today.loadDashboard, today.materializeDue,
                today.settlePreviousPartialOccurrences, today.applyComboDecay,
                flows.activateReadyFlows, rescheduleWake);
    }
}
