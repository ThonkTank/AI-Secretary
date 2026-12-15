package de.thonktank.autosecretary;

import de.thonktank.autosecretary.data.local.RoomCatalogRepository;
import de.thonktank.autosecretary.data.local.RoomFlowRepository;
import de.thonktank.autosecretary.data.local.RoomStepRepository;
import de.thonktank.autosecretary.data.local.RoomTodayRepository;
import de.thonktank.autosecretary.data.local.RoomTodayPlacementRepository;
import de.thonktank.autosecretary.data.local.RoomTodayMovementReader;
import de.thonktank.autosecretary.data.local.RoomTransactionRunner;
import de.thonktank.autosecretary.data.local.RoomSetRest;
import de.thonktank.autosecretary.data.preferences.UiPreferences;
import java.util.function.IntSupplier;
import de.thonktank.autosecretary.domain.repository.CatalogRepository;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.repository.FlowRepository;
import de.thonktank.autosecretary.domain.repository.StepRepository;
import de.thonktank.autosecretary.domain.repository.TodayRepository;
import de.thonktank.autosecretary.domain.schedule.MoveScheduleEntry;
import de.thonktank.autosecretary.domain.schedule.MoveTaskPlacement;
import de.thonktank.autosecretary.domain.steps.MoveTaskStep;
import de.thonktank.autosecretary.domain.steps.SwapTaskSteps;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.domain.usecase.AdvanceTodayStep;
import de.thonktank.autosecretary.domain.usecase.ApplyComboDecay;
import de.thonktank.autosecretary.domain.usecase.CatalogUseCases;
import de.thonktank.autosecretary.domain.usecase.CloseOngoingTask;
import de.thonktank.autosecretary.domain.usecase.CompleteOccurrence;
import de.thonktank.autosecretary.domain.usecase.CompleteRemainingSteps;
import de.thonktank.autosecretary.domain.usecase.CorrectRepetitionResult;
import de.thonktank.autosecretary.domain.usecase.CorrectSetResult;
import de.thonktank.autosecretary.domain.usecase.CreateTask;
import de.thonktank.autosecretary.domain.usecase.DeleteTask;
import de.thonktank.autosecretary.domain.usecase.FinishStepForToday;
import de.thonktank.autosecretary.domain.usecase.FlowUseCases;
import de.thonktank.autosecretary.domain.usecase.HarvestOccurrence;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.LoadAgentTaskCatalog;
import de.thonktank.autosecretary.domain.usecase.LoadDashboard;
import de.thonktank.autosecretary.domain.usecase.LoadTaskCatalog;
import de.thonktank.autosecretary.domain.usecase.LoadTaskDetails;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.domain.usecase.MoveTodayStep;
import de.thonktank.autosecretary.domain.usecase.RecordRepetitionResult;
import de.thonktank.autosecretary.domain.usecase.RecordSetResult;
import de.thonktank.autosecretary.domain.usecase.StepExecutionService;
import de.thonktank.autosecretary.domain.usecase.SaveTaskConfiguration;
import de.thonktank.autosecretary.domain.usecase.SettlePreviousPartialOccurrences;
import de.thonktank.autosecretary.domain.usecase.TodayUseCases;
import de.thonktank.autosecretary.domain.usecase.ToggleStep;
import de.thonktank.autosecretary.domain.usecase.UndoOccurrence;
import de.thonktank.autosecretary.domain.usecase.UpdateTask;
import de.thonktank.autosecretary.domain.usecase.ApplyAgentTaskChangeSet;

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
                                  de.thonktank.autosecretary.timer.TimerManager timers) {
        this(database, clock, moments, ids, policies, timers,
                () -> UiPreferences.DEFAULT_REST_TIMER_SECONDS);
    }

    ApplicationUseCaseComposition(AppDatabase database, Clock clock, MomentSource moments,
                                  IdGenerator ids, ComboPolicySource policies,
                                  de.thonktank.autosecretary.timer.TimerManager timers,
                                  IntSupplier restDefaultSeconds) {
        this.clock = clock;
        RoomTransactionRunner roomTransactions = new RoomTransactionRunner(database, timers);
        transactions = roomTransactions;
        CatalogRepository catalogRepository = new RoomCatalogRepository(database);
        StepRepository stepRepository = new RoomStepRepository(database, transactions);
        TodayRepository todayRepository = new RoomTodayRepository(database);
        var placements = new RoomTodayPlacementRepository(database.todayPlacements());
        FlowRepository flowRepository = new RoomFlowRepository(database);

        de.thonktank.autosecretary.domain.repository.FlowGraphDefinitionRepository definitions =
                new de.thonktank.autosecretary.data.local.SqlFlowGraphDefinitionRepository(
                        () -> database.getOpenHelper().getWritableDatabase(), stepRepository);
        de.thonktank.autosecretary.domain.repository.FlowGraphRunRepository graphRuns =
                new de.thonktank.autosecretary.data.local.SqlFlowGraphRunRepository(
                        () -> database.getOpenHelper().getWritableDatabase());
        de.thonktank.autosecretary.domain.usecase.GraphFlowRuntime flowRuntime =
                new de.thonktank.autosecretary.domain.usecase.GraphFlowRuntime(catalogRepository,
                        stepRepository, todayRepository, flowRepository, definitions, graphRuns,
                        transactions, clock, moments, ids, policies);
        de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets graphSheets =
                new de.thonktank.autosecretary.domain.usecase.LoadGraphFlowSheets(catalogRepository,
                        stepRepository, todayRepository, flowRepository, definitions, graphRuns, transactions);

        CreateTask create = new CreateTask(catalogRepository, stepRepository, todayRepository,
                transactions, clock, ids);
        UpdateTask update = new UpdateTask(catalogRepository, stepRepository, todayRepository,
                transactions, ids, clock);
        LoadTaskCatalog loadTaskCatalog = new LoadTaskCatalog(catalogRepository, stepRepository, transactions);
        LoadAgentTaskCatalog loadAgentTaskCatalog = new LoadAgentTaskCatalog(loadTaskCatalog::forIds);
        var receipts = new de.thonktank.autosecretary.data.local.RoomTaskWriteReceipts(database.catalog());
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

        ToggleStep toggleStep = new ToggleStep(catalogRepository, stepRepository,
                todayRepository, transactions, clock, policies, flowRuntime);
        LoadDashboard dashboard = new LoadDashboard(catalogRepository, stepRepository, todayRepository, placements,
                transactions, graphSheets);
        StepExecutionService.RestPause restPause = timers == null
                ? StepExecutionService.RestPause.NONE
                : new RoomSetRest(database, roomTransactions, timers.sessionStarter(), restDefaultSeconds);
        StepExecutionService setExecution = new StepExecutionService(catalogRepository, stepRepository,
                todayRepository, transactions, clock, policies, flowRuntime, restPause);
        today = new TodayUseCases(toggleStep,
                new AdvanceTodayStep(catalogRepository, stepRepository, todayRepository,
                        transactions, clock, policies,
                        flowRuntime),
                new MoveTodayStep(stepRepository, todayRepository, transactions),
                new RecordRepetitionResult(setExecution),
                new CorrectRepetitionResult(catalogRepository, stepRepository, todayRepository,
                        transactions, clock, policies),
                new RecordSetResult(setExecution), new CorrectSetResult(setExecution),
                new FinishStepForToday(catalogRepository, stepRepository, todayRepository,
                        transactions, clock, policies, flowRuntime),
                new CompleteOccurrence(catalogRepository, stepRepository, todayRepository, placements,
                        transactions, clock, policies,
                        flowRuntime),
                new CompleteRemainingSteps(catalogRepository, stepRepository, todayRepository, placements,
                        transactions, clock, policies,
                        flowRuntime),
                new HarvestOccurrence(catalogRepository, stepRepository, todayRepository, placements,
                        transactions, clock, policies,
                        flowRuntime),
                new UndoOccurrence(catalogRepository, stepRepository, todayRepository, placements,
                        transactions, clock, policies,
                        flowRuntime),
                new ApplyComboDecay(todayRepository, transactions, clock, policies),
                new SettlePreviousPartialOccurrences(catalogRepository, stepRepository,
                        todayRepository, placements, transactions,
                        clock, policies),
                new CloseOngoingTask(catalogRepository, stepRepository, todayRepository, placements,
                        transactions, clock),
                new MaterializeDueOccurrences(catalogRepository, stepRepository, todayRepository, placements,
                        flowRepository, transactions, clock, moments, ids, definitions, graphRuns),
                dashboard, new de.thonktank.autosecretary.domain.usecase.MoveTodayItem(
                        placements, new RoomTodayMovementReader(database, graphSheets), transactions, clock),
                new de.thonktank.autosecretary.domain.usecase.EditStepNote(stepRepository, transactions),
                new de.thonktank.autosecretary.domain.usecase.EditStep(
                        new de.thonktank.autosecretary.data.local.RoomStepEditRepository(database), transactions),
                new de.thonktank.autosecretary.domain.usecase.AddTodayStep(
                        catalogRepository, stepRepository, todayRepository, transactions, ids, receipts),
                new de.thonktank.autosecretary.domain.usecase.RemoveTodayStep(
                        catalogRepository, stepRepository,
                        new de.thonktank.autosecretary.data.local.RoomStepEditRepository(database),
                        todayRepository, transactions));

        flows = new FlowUseCases(flowRuntime,
                new de.thonktank.autosecretary.domain.usecase.LoadFlowGraph(catalogRepository,
                        stepRepository, flowRepository, definitions, transactions),
                new de.thonktank.autosecretary.domain.usecase.SaveFlowGraph(catalogRepository,
                        stepRepository, flowRepository, definitions, transactions, create, ids),
                graphSheets, clock);
    }

    CurrentDayPreparation currentDay(Runnable rescheduleWake) {
        return new CurrentDayPreparation(clock, today.loadDashboard, today.materializeDue,
                today.settlePreviousPartialOccurrences, today.applyComboDecay,
                flows.activateReadyFlows, rescheduleWake);
    }
}
