package de.thonktank.autosecretary.domain.repository;

import de.thonktank.autosecretary.domain.model.ComboDecayEvent;
import de.thonktank.autosecretary.domain.model.ComboObligation;
import de.thonktank.autosecretary.domain.model.ComboProgress;
import de.thonktank.autosecretary.domain.model.Occurrence;
import de.thonktank.autosecretary.domain.model.RewardBooking;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TaskSlot;

import java.time.LocalDate;
import java.util.List;

/** Occurrences, materialization state, rewards, combos and obligations. */
public interface TodayRepository {
    List<de.thonktank.autosecretary.domain.today.TaskResumption> resumptions();
    void putResumption(de.thonktank.autosecretary.domain.today.TaskResumption value, LocalDate day);
    java.util.List<de.thonktank.autosecretary.domain.model.TodayPlacement> todayPlacements();
    java.util.Set<String> hiddenToday(LocalDate day);
    void setTodayHidden(de.thonktank.autosecretary.domain.model.TodayPlacement.Kind kind,
                        String id, LocalDate day, boolean hidden);
    void putTodayPlacement(de.thonktank.autosecretary.domain.model.TodayPlacement placement);
    void deleteTodayPlacement(de.thonktank.autosecretary.domain.model.TodayPlacement.Kind kind, String id);
    void insertOccurrence(Occurrence occurrence);
    void updateOccurrence(Occurrence occurrence);
    void deleteOccurrence(String id);
    Occurrence findOccurrence(String id);
    Occurrence findOccurrence(TaskId taskId, LocalDate scheduledOn, TaskSlot slot);
    List<Occurrence> openOccurrences(TaskId taskId, LocalDate scheduledOn);
    List<Occurrence> openOccurrences(TaskId taskId);
    Occurrence openOccurrence(TaskId taskId, TaskSlot slot);
    Occurrence openOccurrence(TaskId taskId);
    List<Occurrence> openOccurrences();
    List<Occurrence> openOccurrences(TaskSlot slot);
    List<Occurrence> allOccurrences();
    /** Open rows, due-date collisions, same-day endings and the latest collapse candidate per slot. */
    List<Occurrence> planningOccurrences(LocalDate day);
    List<Occurrence> pendingAccumulatedCarries(LocalDate day);
    List<Occurrence> occurrences(TaskId taskId);
    Occurrence earliestOpenOccurrence(TaskId taskId);
    Occurrence latestCompletedOccurrence(TaskId taskId);
    List<Occurrence> completedOccurrences(LocalDate date);
    void assignRewardBookings(String occurrenceStepId, String occurrenceId);
    int xp();
    void setXp(int xp);
    ComboProgress combo(String ownerId);
    void putCombo(ComboProgress combo);
    List<ComboProgress> combos();
    long vesselXpForFlowStep(String runId, String ownerId);
    RewardBooking findRewardBooking(String id);
    boolean pruneTodayPlacements();
    void insertRewardBooking(RewardBooking booking);
    List<RewardBooking> rewardBookings(String occurrenceId);
    List<RewardBooking> rewardBookings(List<String> occurrenceIds);
    List<ComboObligation> openComboObligations();
    List<ComboObligation> openComboObligations(String ownerId, TaskSlot slot);
    List<ComboObligation> resolvedComboObligations(String ownerId, TaskSlot slot,
                                                  String occurrenceId, LocalDate resolvedOn);
    void insertComboObligations(List<ComboObligation> obligations);
    void updateComboObligation(ComboObligation obligation);
    ComboDecayEvent comboDecayEvent(String ownerId, LocalDate eventOn);
    void insertComboDecayEvent(ComboDecayEvent event);
}
