package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboDecayPeriod;
import de.thonktank.autosecretary.domain.model.ComboDecayEvent;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.OccurrenceStep;
import de.thonktank.autosecretary.domain.model.OpenWork;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.RewardLedger;
import de.thonktank.autosecretary.domain.model.RewardPosting;
import de.thonktank.autosecretary.domain.model.SettlementCandidate;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.schedule.ScheduleProjector;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Occurrences, materialization state, rewards, combos and obligations. */
public interface TodayRepository extends DashboardReader {
    void insertOccurrences(List<Occurrence> occurrences);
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
    /** Older open non-flow executions in settlement order that may require settlement or timer reconciliation. */
    List<SettlementCandidate> settlementCandidates(LocalDate day);
    List<Occurrence> openOccurrences(TaskSlot slot);
    /** Read in the same transaction as the planning candidates. */
    OpenWork openWork();
    /** Due collisions, today's endings and the latest open and latest overall collapse rows per slot. */
    List<Occurrence> planningOccurrences(LocalDate day);
    List<Occurrence> pendingAccumulatedCarries(LocalDate day);
    Occurrence earliestOpenOccurrence(TaskId taskId);
    /** Final non-flow state per task, latest harvest ordered by completion day then scheduled day. */
    Map<TaskId, ScheduleProjector.Input> scheduleInputs(List<TaskId> taskIds);
    /** Most recent genuine task schedule date, including dates collapsed into one execution. */
    Map<TaskId, LocalDate> lastPlannedOn(List<TaskId> taskIds);
    void assignRewardBookings(String occurrenceStepId, String occurrenceId);
    /** Apply the booking and both account projections inside the caller's transaction. */
    void postReward(RewardPosting posting);
    ComboProgress combo(String ownerId);
    void putCombo(ComboProgress combo);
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
    /** All open slots on each owner's first open day, only if that day precedes the cutoff. */
    List<ComboObligation> firstOpenObligations(LocalDate before);
    /** Distinct open dates in ascending order per account, through the inclusive cutoff. */
    Map<String, List<LocalDate>> openObligationDates(LocalDate through);
    void insertComboObligations(List<ComboObligation> obligations);
    /** Follow each stored chain within the same task and date. Broken links and cycles have no entry. */
    Map<String, Occurrence> scheduledOrigins(List<String> occurrenceIds);
    /** Resolve open direct bindings and, only in COLLAPSE, the original slot's outstanding group. */
    void resolveAssignedObligations(List<String> owners, String occurrenceId, TaskSlot collapseSlot,
                                    LocalDate resolvedOn);
    /** Undo only direct bindings for this account and booking day, across placement changes. */
    void reopenObligations(String ownerId, String occurrenceId, LocalDate resolvedOn);
    /** Subtract receipts (also zero-point ones) from disjoint periods, preserving input and day order. */
    List<ComboDecayPeriod> pendingDecayPeriods(List<ComboDecayPeriod> candidates);
    ComboDecayEvent comboDecayEvent(String ownerId, LocalDate eventOn);
    /** Decay settles the account once per batch. A day without a deduction still gets a receipt. */
    void recordDecay(String ownerId, LocalDate eventOn, RewardBooking deduction);
}
