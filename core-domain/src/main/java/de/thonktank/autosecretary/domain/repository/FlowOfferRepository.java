package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.FlowCandidate;
import de.thonktank.autosecretary.domain.model.FlowTaskSheetPlacement;

import java.util.List;
import java.util.Set;

/** Planning and admission of individual starts, independent of display visibility. */
public interface FlowOfferRepository {
    /** At most one pending candidate per task, seed step and slot. An existing offer wins. */
    boolean insertFlowCandidate(FlowCandidate candidate);
    FlowCandidate findFlowCandidate(String id);
    /** Pending candidates and all previously started runs, including completed and cancelled ones. */
    Set<String> existingFlowSources(List<String> sourceKeys);
    void deleteFlowCandidate(String id);
    void insertPlacementIfAbsent(FlowTaskSheetPlacement placement);
}
