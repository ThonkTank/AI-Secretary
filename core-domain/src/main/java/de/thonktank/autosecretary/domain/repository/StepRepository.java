package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskStepTemplate;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder;
import de.thonktank.autosecretary.domain.today.TodayStepOrder;
import de.thonktank.autosecretary.domain.today.TodayStepPositionUpdate;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reusable templates, materialized steps, ordering and their atomic set results. */
public interface StepRepository {
    void insertTemplates(List<TaskStepTemplate> steps);
    void updateTemplates(List<TaskStepTemplate> steps);
    /** Caller owns the transaction spanning all SQLite batches. */
    void deleteTemplates(List<String> ids);
    List<TaskStepTemplate> templates(TaskId taskId);
    TaskStepTemplate findTemplate(String id);
    List<TaskStepTemplate> allTemplates();
    List<TaskStepTemplate> templatesFor(List<TaskId> taskIds);
    /** All ordinary templates, flow roots only, plus interval violations for the anchor check. */
    List<TaskStepTemplate> planningTemplatesFor(List<TaskId> taskIds);
    Set<String> openFlowOfferIds(List<String> runtimeStepIds);
    Map<String, OccurrenceStep> openFlowOffers(List<String> runtimeStepIds);
    void insertOccurrenceSteps(List<OccurrenceStep> steps);
    OccurrenceStep findOccurrenceStep(String id);
    /** Canonical progress, including legacy complete result sets with a stale done flag. */
    boolean hasOpenSteps(String occurrenceId);
    TodayStepOrder stepOrder(String occurrenceId);
    String occurrenceIdForStep(String stepId);
    List<OccurrenceStep> occurrenceSteps(String occurrenceId);
    List<OccurrenceStep> occurrenceStepsFor(List<String> occurrenceIds);
    /** Only unfinished steps in position order. A step-free source has an empty list.
     * Sources with exclusively finished steps are absent. */
    Map<String, List<OccurrenceStep>> carrySources(List<String> occurrenceIds);
    /** Include finished and deferred steps when appending newly due templates. */
    Map<String, List<OpenStepOrder.Entry>> retainedStepOrders(List<String> occurrenceIds);
    /** Both snapshots must belong to the same step in the current execution transaction. */
    void updateExecutionProgress(OccurrenceStep before, OccurrenceStep step);
    /** Open non-flow executions, oldest first per slot, with steps in position order. */
    List<OpenStepOrder> openStepOrders(TaskId source, TaskId target);
    void relocateOccurrenceStep(String stepId, String occurrenceId, int position);
    void deleteOccurrenceStep(String id);
    void updateOccurrenceStepPositions(List<TodayStepPositionUpdate> updates);
    /** Caller owns the transaction. Preserve each group's own order; leave ambiguous positions alone. */
    void compactTemplatePositions(TaskId taskId);
    /** Normal execution only; never change a group containing a frozen flow step. */
    void compactOccurrenceStepPositions(String occurrenceId);
}
