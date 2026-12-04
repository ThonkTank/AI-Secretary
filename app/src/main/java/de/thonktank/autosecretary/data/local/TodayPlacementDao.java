package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface TodayPlacementDao {
    @Query("SELECT r.* FROM task_resumptions r WHERE "
            + "(r.kind='OCCURRENCE' AND EXISTS (SELECT 1 FROM occurrences o WHERE o.id=r.ownerId AND o.state='OPEN')) "
            + "OR r.kind='FLOW_TASK_SHEET'")
    List<TaskResumptionEntity> resumptions();

    @Query("SELECT EXISTS(SELECT 1 FROM task_resumptions WHERE kind='OCCURRENCE' AND ownerId=:occurrenceId)")
    boolean preservesOccurrence(String occurrenceId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putResumption(TaskResumptionEntity value);

    @Query("DELETE FROM task_resumptions WHERE "
            + "(kind='OCCURRENCE' AND NOT EXISTS (SELECT 1 FROM occurrences o WHERE o.id=ownerId "
            + "AND (o.state='OPEN' OR o.completedOn>=:day))) OR (kind='FLOW_TASK_SHEET' AND "
            + "(resumeOn<=:day OR NOT EXISTS (SELECT 1 FROM flow_task_sheet_placements p WHERE p.id=ownerId)))")
    void pruneResumptions(String day);
    String STALE_PLACEMENT = "(kind = 'OCCURRENCE' AND NOT EXISTS (SELECT 1 FROM occurrences o JOIN tasks t "
            + "ON t.id=o.taskId WHERE o.id=today_placements.id AND o.state='OPEN' "
            + "AND t.archived=0 AND t.conditionDone=0)) OR "
            + "(kind = 'TASK' AND NOT EXISTS (SELECT 1 FROM tasks t WHERE t.id=today_placements.id "
            + "AND t.archived=0 AND t.conditionDone=0)) OR "
            + "(kind = 'FLOW_TASK_SHEET' AND NOT EXISTS (SELECT 1 FROM flow_task_sheet_placements p "
            + "JOIN tasks t ON t.id=p.taskId WHERE p.id=today_placements.id AND t.archived=0 "
            + "AND t.conditionDone=0 AND (EXISTS (SELECT 1 FROM flow_candidates c "
            + "WHERE c.taskId=p.taskId AND c.slot=p.slot) OR EXISTS (SELECT 1 FROM step_flow_runs r "
            + "WHERE r.taskId=p.taskId AND r.slot=p.slot AND r.collected=0 AND r.cancelled=0))))";
    @Query("DELETE FROM today_placements WHERE " + STALE_PLACEMENT)
    void pruneTodayPlacements();
    @Query("SELECT * FROM today_placements WHERE NOT (" + STALE_PLACEMENT + ")")
    List<TodayPlacementEntity> matchingTodayPlacements();
    @Query("SELECT EXISTS(SELECT 1 FROM today_placements)")
    boolean hasTodayPlacements();
    @androidx.room.Transaction
    default List<TodayPlacementEntity> activeTodayPlacements() {
        return hasTodayPlacements() ? matchingTodayPlacements() : java.util.Collections.emptyList();
    }
    @Query("SELECT kind || ':' || id FROM today_hidden_items WHERE hiddenOn = :date")
    List<String> hiddenToday(String date);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void putHiddenItem(TodayHiddenItemEntity item);

    @Query("DELETE FROM today_hidden_items WHERE hiddenOn < :date")
    void deleteExpiredHiddenItems(String date);

    @Query("DELETE FROM today_hidden_items WHERE kind = :kind AND id = :id AND hiddenOn = :date")
    void restoreHiddenItem(String kind, String id, String date);

    @Query("SELECT * FROM today_placements") List<TodayPlacementEntity> todayPlacements();
    @Insert(onConflict = OnConflictStrategy.REPLACE) void putTodayPlacement(TodayPlacementEntity value);
}
