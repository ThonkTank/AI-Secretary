package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.schedule.MoveScheduleEntry;
import de.thonktank.autosecretary.domain.steps.TransferTaskSteps;

/** Focused application commands and queries for reusable task definitions. */
public final class CatalogUseCases {
    public final TaskDefinitions definitions;
    public final LoadTaskCatalog loadTaskCatalog;
    public final LoadTaskHistory loadTaskHistory;
    public final MoveScheduleEntry moveScheduleEntry;
    public final TransferTaskSteps transferTaskSteps;
    public final SaveTaskConfiguration saveTaskConfiguration;
    public final LoadAgentTaskCatalog loadAgentTaskCatalog;
    public final ApplyAgentTaskChangeSet applyAgentTaskChangeSet;

    public CatalogUseCases(TaskDefinitions definitions,
                           LoadTaskCatalog loadTaskCatalog,
                           LoadTaskHistory loadTaskHistory,
                           MoveScheduleEntry moveScheduleEntry, TransferTaskSteps transferTaskSteps,
                           SaveTaskConfiguration saveTaskConfiguration,
                           LoadAgentTaskCatalog loadAgentTaskCatalog,
                           ApplyAgentTaskChangeSet applyAgentTaskChangeSet) {
        this.definitions = definitions;
        this.loadTaskCatalog = loadTaskCatalog;
        this.loadTaskHistory = loadTaskHistory;
        this.moveScheduleEntry = moveScheduleEntry;
        this.transferTaskSteps = transferTaskSteps;
        this.saveTaskConfiguration = saveTaskConfiguration;
        this.loadAgentTaskCatalog = loadAgentTaskCatalog;
        this.applyAgentTaskChangeSet = applyAgentTaskChangeSet;
    }
}
