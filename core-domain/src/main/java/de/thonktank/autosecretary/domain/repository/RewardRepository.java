package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.RewardSettlement;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Reward postings and attendance settlement inside the execution transaction. */
public interface RewardRepository extends RewardReader {
    /** Append ordered entries and apply the final projections inside the caller's transaction. */
    void settle(RewardSettlement settlement);
    ComboProgress combo(String ownerId);

    /** Follow each stored chain within the same task and date. Broken links and cycles have no entry. */
    Map<String, Occurrence> scheduledOrigins(List<String> occurrenceIds);
    /** Resolve open direct bindings and, only in COLLAPSE, the original slot's outstanding group. */
    void resolveAssignedObligations(List<String> owners, String occurrenceId, TaskSlot collapseSlot,
                                    LocalDate resolvedOn);
    /** Undo only direct bindings for this account and booking day, across placement changes. */
    void reopenObligations(String ownerId, String occurrenceId, LocalDate resolvedOn);
}
