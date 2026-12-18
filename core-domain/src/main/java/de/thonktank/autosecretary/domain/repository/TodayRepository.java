package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;
import de.thonktank.autosecretary.domain.model.ComboDecayEvent;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardPosting;
import de.thonktank.autosecretary.domain.model.SettlementCandidate;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Occurrences, materialization state, rewards, combos and obligations. */
public interface TodayRepository {
    void insertOccurrence(Occurrence occurrence);
    void updateOccurrence(Occurrence occurrence);
    void deleteOccurrence(String id);
    Occurrence findOccurrence(String id);
    Occurrence findOccurrence(TaskId taskId, LocalDate scheduledOn, TaskSlot slot);
    List<Occurrence> openOccurrences(TaskId taskId, LocalDate scheduledOn);
    List<Occurrence> openOccurrences(TaskId taskId);
    Occurrence openOccurrence(TaskId taskId, TaskSlot slot);
    Occurrence openOccurrence(TaskId taskId);
    boolean hasOpenOccurrenceIncludingFlow(TaskId taskId, TaskSlot slot);
    List<Occurrence> openOccurrences();
    /** Older open non-flow executions in settlement order that may require settlement or timer reconciliation. */
    List<SettlementCandidate> settlementCandidates(LocalDate day);
    List<Occurrence> openOccurrences(TaskSlot slot);
    /** Open rows, due-date collisions, same-day endings and the latest collapse candidate per slot. */
    List<Occurrence> planningOccurrences(LocalDate day);
    List<Occurrence> pendingAccumulatedCarries(LocalDate day);
    Occurrence earliestOpenOccurrence(TaskId taskId);
    Occurrence latestCompletedOccurrence(TaskId taskId);
    /** Most recent genuine task schedule date, including dates collapsed into one execution. */
    LocalDate lastPlannedOn(TaskId taskId);
    List<Occurrence> completedOccurrences(LocalDate date);
    void assignRewardBookings(String occurrenceStepId, String occurrenceId);
    int xp();
    /** Apply the booking and both account projections inside the caller's transaction. */
    void postReward(RewardPosting posting);
    ComboProgress combo(String ownerId);
    void putCombo(ComboProgress combo);
    List<ComboProgress> combosFor(List<String> owners);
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
    List<RewardBooking> rewardBookings(String occurrenceId);
    List<RewardBooking> rewardBookings(List<String> occurrenceIds);
    List<ComboObligation> openComboObligations();
    /** Direct bindings plus the original slot's outstanding carry group in COLLAPSE only. */
    List<ComboObligation> openAssignedObligations(List<String> owners, String occurrenceId, TaskSlot collapseSlot);
    List<ComboObligation> resolvedComboObligations(String ownerId, String occurrenceId, LocalDate resolvedOn);
    void insertComboObligations(List<ComboObligation> obligations);
    void updateComboObligation(ComboObligation obligation);
    /** Subtract receipts (also zero-point ones) from disjoint periods, preserving input and day order. */
    List<ComboDecayPeriod> pendingDecayPeriods(List<ComboDecayPeriod> candidates);
    ComboDecayEvent comboDecayEvent(String ownerId, LocalDate eventOn);
    /** Decay settles the account once per batch. A day without a deduction still gets a receipt. */
    void recordDecay(String ownerId, LocalDate eventOn, RewardBooking deduction);
}
