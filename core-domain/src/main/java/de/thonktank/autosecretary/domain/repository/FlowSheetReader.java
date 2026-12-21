package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read the sheet inputs in the same transaction as the dashboard or compact agenda. */
public interface FlowSheetReader {
    /** Active flow definitions with a due start or active run. Dashboard extras include these too. */
    Map<TaskId, Task> actionableFlows(LocalDate day);
    /** Started, active runs in queue order, then frozen step position. One row per available
     * step or running wait, or a single collection row when every step is done. */
    List<FlowRow> flowRows();
    /** Pending starts due through this day for active flows, ordered by queue rank, creation time and ID. */
    List<FlowCandidate> dueCandidates(LocalDate day);
    /** Only current roots, indexed by globally unique template ID in the caller's transaction. */
    Map<String, FlowStart> startsFor(Set<String> seeds);
    List<FlowTaskSheetPlacement> flowTaskSheetPlacementsFor(Set<TaskId> taskIds);

    final class FlowRow {
        public final TaskId taskId;
        public final TaskSlot slot;
        public final String runId, seedTitle, stepId, stepTitle;
        public final Long readyAt;

        public FlowRow(TaskId taskId, TaskSlot slot, String runId, String seedTitle,
                       String stepId, String stepTitle, Long readyAt) {
            this.taskId = taskId;
            this.slot = slot;
            this.runId = runId;
            this.seedTitle = seedTitle;
            this.stepId = stepId;
            this.stepTitle = stepTitle;
            this.readyAt = readyAt;
        }

        public boolean collection() { return stepId == null; }
        public String targetId() { return collection() ? runId : stepId; }
    }
}
