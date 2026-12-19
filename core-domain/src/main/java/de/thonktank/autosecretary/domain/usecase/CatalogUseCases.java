package de.thonktank.autosecretary.domain.usecase;

import de.thonktank.autosecretary.domain.repository.TaskCatalogQuery;
import de.thonktank.autosecretary.domain.schedule.MoveScheduleEntry;
import de.thonktank.autosecretary.domain.schedule.MoveTaskPlacement;
import de.thonktank.autosecretary.domain.steps.TransferTaskSteps;

/** Focused application commands and queries for reusable task definitions. */
public final class CatalogUseCases {
    public final CreateTask create;
    public final UpdateTask update;
    public final MoveTaskPlacement moveTaskPlacement;
    public final DeleteTask delete;
    public final LoadTaskDetails loadTaskDetails;
    public final TaskCatalogQuery loadTaskCatalog;
    public final MoveScheduleEntry moveScheduleEntry;
    public final TransferTaskSteps transferTaskSteps;
    public final SaveTaskConfiguration saveTaskConfiguration;
    public final LoadAgentTaskCatalog loadAgentTaskCatalog;
    public final ApplyAgentTaskChangeSet applyAgentTaskChangeSet;

    public CatalogUseCases(CreateTask create, UpdateTask update,
                           MoveTaskPlacement moveTaskPlacement, DeleteTask delete,
                           LoadTaskDetails loadTaskDetails, TaskCatalogQuery loadTaskCatalog,
                           MoveScheduleEntry moveScheduleEntry, TransferTaskSteps transferTaskSteps,
                           SaveTaskConfiguration saveTaskConfiguration,
                           LoadAgentTaskCatalog loadAgentTaskCatalog,
                           ApplyAgentTaskChangeSet applyAgentTaskChangeSet) {
        this.create = create;
        this.update = update;
        this.moveTaskPlacement = moveTaskPlacement;
        this.delete = delete;
        this.loadTaskDetails = loadTaskDetails;
        this.loadTaskCatalog = loadTaskCatalog;
        this.moveScheduleEntry = moveScheduleEntry;
        this.transferTaskSteps = transferTaskSteps;
        this.saveTaskConfiguration = saveTaskConfiguration;
        this.loadAgentTaskCatalog = loadAgentTaskCatalog;
        this.applyAgentTaskChangeSet = applyAgentTaskChangeSet;
    }
}
