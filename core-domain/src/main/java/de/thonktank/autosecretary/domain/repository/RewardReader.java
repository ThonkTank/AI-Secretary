package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Signed balances and original bookings. Missing display and preview entries mean no bookings. */
public interface RewardReader {
    int xp();
    List<ComboProgress> combosFor(List<String> owners);

    /** Signed HEAD balances of closed executions, including partial harvests and reversals. */
    Map<String, Long> historyXp(List<String> occurrenceIds);

    /** Signed vessel totals and latest non-null display plans, keyed by effective occurrence. */
    Map<String, RewardLedger.Display> displayRewards(List<String> occurrenceIds);

    /** Only the offer's own vessel postings at its current occurrence, keyed by execution step. */
    Map<String, RewardLedger.StepPreview> stepPreviews(List<String> stepIds);

    /** Signed VESSEL totals keyed by run, for one selected source owner per run. */
    Map<String, Long> vesselXpForFlowSteps(Map<String, String> ownersByRun);
    default long vesselXpForFlowStep(String runId, String ownerId) {
        return vesselXpForFlowSteps(Collections.singletonMap(runId, ownerId)).get(runId);
    }
    RewardBooking findRewardBooking(String id);
    /** Scoped to the step's effective occurrence. Same order and reversal rules as RewardLedger. */
    RewardBooking activeStepOriginal(OccurrenceStep step);
    RewardLedger.StepBalance stepBalance(OccurrenceStep step);
    /** Raw signed vessel XP, before subtracting any partial harvest. */
    long vesselXp(String occurrenceId);
    /** One signed balance per execution and step. Missing executions have no postings. */
    Map<String, RewardLedger> completionLedgers(List<String> occurrenceIds);
    default RewardLedger completionLedger(String occurrenceId) {
        return completionLedgers(Collections.singletonList(occurrenceId))
                .getOrDefault(occurrenceId, RewardLedger.EMPTY);
    }
    RewardLedger.HarvestBalance harvestBalance(String occurrenceId);
}
