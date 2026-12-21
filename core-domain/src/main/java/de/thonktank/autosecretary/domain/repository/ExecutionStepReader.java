package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.steps.OpenStepOrder;
import de.thonktank.autosecretary.domain.today.TodayStepOrder;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Materialized steps with their own order, frozen values and recorded results. */
public interface ExecutionStepReader {
    Set<String> openFlowOfferIds(List<String> runtimeStepIds);
    Map<String, OccurrenceStep> openFlowOffers(List<String> runtimeStepIds);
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
}
