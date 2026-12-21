package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.Occurrence;

import java.util.List;

/** A scheduled execution and its original attendance obligations are created together. */
public interface OccurrenceRepository extends OccurrenceReader {
    void insertOccurrences(List<Occurrence> occurrences);
    void insertOccurrence(Occurrence occurrence);
    /** Only state and completion day change. */
    void updateOccurrenceState(Occurrence occurrence);
    /** Expired open executions selected during rollover. */
    void markMissed(List<String> ids);
    /** Harvesting a condition may also convert a scheduled execution to its condition identity. */
    void harvestCondition(Occurrence occurrence);
    void insertComboObligations(List<ComboObligation> obligations);
}
