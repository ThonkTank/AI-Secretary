package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.RewardLedger;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Read inside the dashboard transaction. Missing display and preview entries mean no bookings. */
public interface DashboardReader {
    List<Occurrence> openOccurrences();
    List<Occurrence> completedOccurrences(LocalDate date);
    int xp();
    List<ComboProgress> combosFor(List<String> owners);

    /** Signed totals and latest non-null display plans, keyed by effective occurrence. */
    Map<String, RewardLedger.Display> displayRewards(List<String> occurrenceIds);

    /** Only the offer's own vessel postings at its current occurrence, keyed by execution step. */
    Map<String, RewardLedger.StepPreview> stepPreviews(List<String> stepIds);

    /** Signed VESSEL totals keyed by run, for one selected source owner per run. */
    Map<String, Long> vesselXpForFlowSteps(Map<String, String> ownersByRun);
}
