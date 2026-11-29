package de.thonktank.autosecretary.data.local;

import android.database.Cursor;
import android.util.Log;

import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import de.thonktank.autosecretary.DatabaseContract;

import java.util.ArrayList;
import java.util.List;

public final class DatabaseMigrations {
    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE tasks ADD COLUMN routineStreakWeeks INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE tasks ADD COLUMN lastStreakWeek TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE tasks ADD COLUMN displayOrder INTEGER NOT NULL DEFAULT 0");
            database.execSQL("UPDATE tasks SET routineStreakWeeks = CASE WHEN routineStreak > 0 THEN 1 ELSE 0 END, "
                    + "lastStreakWeek = lastCompletedOn, displayOrder = "
                    + "(CASE slot WHEN 'Morgen' THEN 1000000 WHEN 'Mittag' THEN 2000000 WHEN 'Abend' THEN 3000000 ELSE 4000000 END) + rowid");
        }
    };

    public static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("UPDATE tasks SET slot = CASE slot "
                    + "WHEN 'Morgen' THEN 'MORNING' WHEN 'Mittag' THEN 'MIDDAY' "
                    + "WHEN 'Abend' THEN 'EVENING' WHEN 'Später' THEN 'LATER' "
                    + "WHEN 'MORNING' THEN 'MORNING' WHEN 'MIDDAY' THEN 'MIDDAY' "
                    + "WHEN 'EVENING' THEN 'EVENING' WHEN 'LATER' THEN 'LATER' ELSE 'LATER' END");
            database.execSQL("CREATE INDEX IF NOT EXISTS index_tasks_archived_conditionDone_displayOrder "
                    + "ON tasks (archived, conditionDone, displayOrder)");
            database.execSQL("CREATE INDEX IF NOT EXISTS index_occurrences_state_completedOn "
                    + "ON occurrences (state, completedOn)");
        }
    };

    public static final Migration MIGRATION_3_4 = new Migration(3, 4) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE tasks ADD COLUMN estimatedMinutes INTEGER");
            database.execSQL("ALTER TABLE tasks ADD COLUMN timeOfDayMask INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE tasks ADD COLUMN boundKind TEXT NOT NULL DEFAULT 'FOREVER'");
            database.execSQL("ALTER TABLE tasks ADD COLUMN boundUntilOn TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE tasks ADD COLUMN boundWeeks INTEGER");
            database.execSQL("ALTER TABLE tasks ADD COLUMN remainingCount INTEGER");
            database.execSQL("ALTER TABLE tasks ADD COLUMN deadlineOn TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE tasks ADD COLUMN note TEXT NOT NULL DEFAULT ''");
            database.execSQL("UPDATE tasks SET timeOfDayMask = CASE WHEN recurrence = 'ONCE' THEN 0 "
                    + "WHEN slot = 'MORNING' THEN 1 WHEN slot = 'MIDDAY' THEN 2 "
                    + "WHEN slot = 'EVENING' THEN 4 ELSE 8 END");
            database.execSQL("UPDATE tasks SET note = CASE WHEN ongoing = 1 AND conditionText <> '' "
                    + "THEN 'Erledigt, wenn: ' || conditionText ELSE note END");
            database.execSQL("UPDATE tasks SET recurrence = 'ONCE', intervalDays = 1, "
                    + "weekdayMask = 0, timeOfDayMask = 0, ongoing = 0, conditionText = '' "
                    + "WHERE ongoing = 1");

            database.execSQL("ALTER TABLE task_steps ADD COLUMN weekdayMask INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN amountKind TEXT NOT NULL DEFAULT 'NONE'");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN plannedSets INTEGER");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN plannedReps INTEGER");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN plannedDurationSeconds INTEGER");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN note TEXT NOT NULL DEFAULT ''");

            database.execSQL("ALTER TABLE occurrences ADD COLUMN slot TEXT NOT NULL DEFAULT 'MORNING'");
            database.execSQL("UPDATE occurrences SET slot = COALESCE((SELECT tasks.slot FROM tasks "
                    + "WHERE tasks.id = occurrences.taskId), 'MORNING')");
            database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_occurrences_taskId_scheduledOn_slot "
                    + "ON occurrences (taskId, scheduledOn, slot)");

            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN amountKind TEXT NOT NULL DEFAULT 'NONE'");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN plannedSets INTEGER");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN plannedReps INTEGER");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN plannedDurationSeconds INTEGER");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN note TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN actualRepetitions TEXT NOT NULL DEFAULT ''");
        }
    };

    public static final Migration MIGRATION_4_5 = new Migration(4, 5) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE occurrences ADD COLUMN awardedXp INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE occurrences ADD COLUMN comboPointDelta INTEGER NOT NULL DEFAULT 0");
            database.execSQL("UPDATE occurrences SET awardedXp = 10 WHERE state = 'COMPLETED'");

            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN comboOwnerId TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN earnedXp INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN comboPointDelta INTEGER NOT NULL DEFAULT 0");
            database.execSQL("UPDATE occurrence_steps SET comboOwnerId = 'step:' || COALESCE(("
                    + "SELECT task_steps.id FROM task_steps JOIN occurrences ON occurrences.taskId = task_steps.taskId "
                    + "WHERE occurrences.id = occurrence_steps.occurrenceId AND task_steps.position = occurrence_steps.position LIMIT 1"
                    + "), occurrence_steps.id)");
            database.execSQL("UPDATE occurrence_steps SET earnedXp = 10 WHERE done = 1 AND occurrenceId IN "
                    + "(SELECT id FROM occurrences WHERE state = 'OPEN')");

            database.execSQL("CREATE TABLE IF NOT EXISTS combo_progress (ownerId TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, kind TEXT NOT NULL, points INTEGER NOT NULL, "
                    + "settledThroughOn TEXT NOT NULL, PRIMARY KEY(ownerId), FOREIGN KEY(taskId) "
                    + "REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX IF NOT EXISTS index_combo_progress_taskId ON combo_progress(taskId)");
            database.execSQL("INSERT OR IGNORE INTO combo_progress(ownerId,taskId,kind,points,settledThroughOn) "
                    + "SELECT 'task:' || id,id,'TASK',0,'' FROM tasks");
            database.execSQL("INSERT OR IGNORE INTO combo_progress(ownerId,taskId,kind,points,settledThroughOn) "
                    + "SELECT 'step:' || id,taskId,'STEP',0,'' FROM task_steps");
            database.execSQL("INSERT OR IGNORE INTO combo_progress(ownerId,taskId,kind,points,settledThroughOn) "
                    + "SELECT occurrence_steps.comboOwnerId,occurrences.taskId,'STEP',0,'' FROM occurrence_steps "
                    + "JOIN occurrences ON occurrences.id = occurrence_steps.occurrenceId");
        }
    };

    /** Rebuilds the task aggregate without obsolete streak columns and adds stable step origin. */
    public static final Migration MIGRATION_5_6 = new Migration(5, 6) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE _m_tasks AS SELECT id,title,slot,recurrence,"
                    + "intervalDays,weekdayMask,ongoing,conditionText,conditionDone,archived,"
                    + "nextDueOn,lastScheduledOn,lastCompletedOn,displayOrder,"
                    + "hasCompletedOccurrence,estimatedMinutes,timeOfDayMask,boundKind,"
                    + "boundUntilOn,boundWeeks,remainingCount,deadlineOn,note FROM tasks");
            database.execSQL("CREATE TABLE _m_task_steps AS SELECT * FROM task_steps");
            database.execSQL("CREATE TABLE _m_occurrences AS SELECT * FROM occurrences");
            database.execSQL("CREATE TABLE _m_occurrence_steps AS SELECT * FROM occurrence_steps");
            database.execSQL("CREATE TABLE _m_combo_progress AS SELECT * FROM combo_progress");

            database.execSQL("DROP TABLE occurrence_steps");
            database.execSQL("DROP TABLE combo_progress");
            database.execSQL("DROP TABLE occurrences");
            database.execSQL("DROP TABLE task_steps");
            database.execSQL("DROP TABLE tasks");

            database.execSQL("CREATE TABLE tasks (id TEXT NOT NULL, title TEXT NOT NULL, "
                    + "slot TEXT NOT NULL, recurrence TEXT NOT NULL, intervalDays INTEGER NOT NULL, "
                    + "weekdayMask INTEGER NOT NULL, ongoing INTEGER NOT NULL, conditionText TEXT NOT NULL, "
                    + "conditionDone INTEGER NOT NULL, archived INTEGER NOT NULL, nextDueOn TEXT NOT NULL, "
                    + "lastScheduledOn TEXT NOT NULL, lastCompletedOn TEXT NOT NULL, "
                    + "displayOrder INTEGER NOT NULL, hasCompletedOccurrence INTEGER NOT NULL, "
                    + "estimatedMinutes INTEGER, timeOfDayMask INTEGER NOT NULL, boundKind TEXT NOT NULL, "
                    + "boundUntilOn TEXT NOT NULL, boundWeeks INTEGER, remainingCount INTEGER, "
                    + "deadlineOn TEXT NOT NULL, note TEXT NOT NULL, PRIMARY KEY(id))");
            database.execSQL("INSERT INTO tasks(id,title,slot,recurrence,intervalDays,weekdayMask,"
                    + "ongoing,conditionText,conditionDone,archived,nextDueOn,lastScheduledOn,"
                    + "lastCompletedOn,displayOrder,hasCompletedOccurrence,estimatedMinutes,"
                    + "timeOfDayMask,boundKind,boundUntilOn,boundWeeks,remainingCount,deadlineOn,"
                    + "note) SELECT id,title,slot,recurrence,intervalDays,weekdayMask,ongoing,"
                    + "conditionText,conditionDone,archived,nextDueOn,lastScheduledOn,"
                    + "lastCompletedOn,displayOrder,hasCompletedOccurrence,estimatedMinutes,"
                    + "timeOfDayMask,boundKind,boundUntilOn,boundWeeks,remainingCount,deadlineOn,"
                    + "note FROM _m_tasks");
            database.execSQL("CREATE INDEX index_tasks_archived_conditionDone_displayOrder "
                    + "ON tasks (archived,conditionDone,displayOrder)");

            database.execSQL("CREATE TABLE task_steps (id TEXT NOT NULL, taskId TEXT NOT NULL, "
                    + "position INTEGER NOT NULL, text TEXT NOT NULL, weekdayMask INTEGER NOT NULL, "
                    + "amountKind TEXT NOT NULL, plannedSets INTEGER, plannedReps INTEGER, "
                    + "plannedDurationSeconds INTEGER, note TEXT NOT NULL, PRIMARY KEY(id), "
                    + "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO task_steps(id,taskId,position,text,weekdayMask,"
                    + "amountKind,plannedSets,plannedReps,plannedDurationSeconds,note) "
                    + "SELECT id,taskId,position,text,weekdayMask,amountKind,plannedSets,"
                    + "plannedReps,plannedDurationSeconds,note FROM _m_task_steps");
            database.execSQL("CREATE INDEX index_task_steps_taskId ON task_steps(taskId)");

            database.execSQL("CREATE TABLE occurrences (id TEXT NOT NULL, taskId TEXT NOT NULL, "
                    + "scheduledOn TEXT NOT NULL, state TEXT NOT NULL, sortOrder INTEGER NOT NULL, "
                    + "completedOn TEXT NOT NULL, slot TEXT NOT NULL, awardedXp INTEGER NOT NULL, "
                    + "comboPointDelta INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(taskId) "
                    + "REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO occurrences(id,taskId,scheduledOn,state,sortOrder,"
                    + "completedOn,slot,awardedXp,comboPointDelta) SELECT id,taskId,scheduledOn,"
                    + "state,sortOrder,completedOn,slot,awardedXp,comboPointDelta "
                    + "FROM _m_occurrences");
            database.execSQL("CREATE INDEX index_occurrences_taskId ON occurrences(taskId)");
            database.execSQL("CREATE INDEX index_occurrences_state_completedOn "
                    + "ON occurrences(state,completedOn)");
            database.execSQL("CREATE UNIQUE INDEX index_occurrences_taskId_scheduledOn_slot "
                    + "ON occurrences(taskId,scheduledOn,slot)");

            database.execSQL("CREATE TABLE occurrence_steps (id TEXT NOT NULL, "
                    + "occurrenceId TEXT NOT NULL, position INTEGER NOT NULL, text TEXT NOT NULL, "
                    + "done INTEGER NOT NULL, amountKind TEXT NOT NULL, plannedSets INTEGER, "
                    + "plannedReps INTEGER, plannedDurationSeconds INTEGER, note TEXT NOT NULL, "
                    + "actualRepetitions TEXT NOT NULL, sourceTemplateId TEXT, "
                    + "comboOwnerId TEXT NOT NULL, earnedXp INTEGER NOT NULL, "
                    + "comboPointDelta INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(occurrenceId) "
                    + "REFERENCES occurrences(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO occurrence_steps SELECT os.id,os.occurrenceId,os.position,"
                    + "os.text,os.done,os.amountKind,os.plannedSets,os.plannedReps,"
                    + "os.plannedDurationSeconds,os.note,os.actualRepetitions,(SELECT ts.id FROM "
                    + "_m_task_steps ts JOIN _m_occurrences o ON o.taskId=ts.taskId "
                    + "WHERE o.id=os.occurrenceId AND ('step:' || ts.id)=os.comboOwnerId "
                    + "GROUP BY ts.id HAVING COUNT(*)=1),os.comboOwnerId,os.earnedXp,"
                    + "os.comboPointDelta FROM _m_occurrence_steps os");
            database.execSQL("CREATE INDEX index_occurrence_steps_occurrenceId "
                    + "ON occurrence_steps(occurrenceId)");

            database.execSQL("CREATE TABLE combo_progress (ownerId TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, kind TEXT NOT NULL, points INTEGER NOT NULL, "
                    + "settledThroughOn TEXT NOT NULL, PRIMARY KEY(ownerId), FOREIGN KEY(taskId) "
                    + "REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO combo_progress(ownerId,taskId,kind,points,"
                    + "settledThroughOn) SELECT ownerId,taskId,kind,points,settledThroughOn "
                    + "FROM _m_combo_progress");
            database.execSQL("CREATE INDEX index_combo_progress_taskId ON combo_progress(taskId)");

            database.execSQL("DROP TABLE _m_occurrence_steps");
            database.execSQL("DROP TABLE _m_combo_progress");
            database.execSQL("DROP TABLE _m_occurrences");
            database.execSQL("DROP TABLE _m_task_steps");
            database.execSQL("DROP TABLE _m_tasks");
        }
    };

    /** Moves mutable reward snapshots into an immutable signed booking ledger. */
    public static final Migration MIGRATION_6_7 = new Migration(6, 7) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE _m_occurrences AS SELECT * FROM occurrences");
            database.execSQL("CREATE TABLE _m_occurrence_steps AS SELECT * FROM occurrence_steps");
            database.execSQL("DROP TABLE occurrence_steps");
            database.execSQL("DROP TABLE occurrences");

            database.execSQL("CREATE TABLE occurrences (id TEXT NOT NULL, taskId TEXT NOT NULL, "
                    + "scheduledOn TEXT NOT NULL, state TEXT NOT NULL, sortOrder INTEGER NOT NULL, "
                    + "completedOn TEXT NOT NULL, slot TEXT NOT NULL, PRIMARY KEY(id), "
                    + "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO occurrences SELECT id,taskId,scheduledOn,state,sortOrder,"
                    + "completedOn,slot FROM _m_occurrences");
            database.execSQL("CREATE INDEX index_occurrences_taskId ON occurrences(taskId)");
            database.execSQL("CREATE INDEX index_occurrences_state_completedOn "
                    + "ON occurrences(state,completedOn)");
            database.execSQL("CREATE UNIQUE INDEX index_occurrences_taskId_scheduledOn_slot "
                    + "ON occurrences(taskId,scheduledOn,slot)");

            database.execSQL("CREATE TABLE occurrence_steps (id TEXT NOT NULL, "
                    + "occurrenceId TEXT NOT NULL, position INTEGER NOT NULL, text TEXT NOT NULL, "
                    + "done INTEGER NOT NULL, amountKind TEXT NOT NULL, plannedSets INTEGER, "
                    + "plannedReps INTEGER, plannedDurationSeconds INTEGER, note TEXT NOT NULL, "
                    + "actualRepetitions TEXT NOT NULL, sourceTemplateId TEXT, "
                    + "comboOwnerId TEXT NOT NULL, PRIMARY KEY(id), FOREIGN KEY(occurrenceId) "
                    + "REFERENCES occurrences(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO occurrence_steps SELECT id,occurrenceId,position,text,done,"
                    + "amountKind,plannedSets,plannedReps,plannedDurationSeconds,note,"
                    + "actualRepetitions,sourceTemplateId,comboOwnerId FROM _m_occurrence_steps");
            database.execSQL("CREATE INDEX index_occurrence_steps_occurrenceId "
                    + "ON occurrence_steps(occurrenceId)");

            database.execSQL("CREATE TABLE reward_bookings (id TEXT NOT NULL, "
                    + "transactionId TEXT NOT NULL, occurrenceId TEXT NOT NULL, "
                    + "occurrenceStepId TEXT, ownerId TEXT NOT NULL, kind TEXT NOT NULL, "
                    + "target TEXT NOT NULL, xpDelta INTEGER NOT NULL, "
                    + "comboPointDelta INTEGER NOT NULL, bookedOn TEXT NOT NULL, "
                    + "reversesBookingId TEXT, PRIMARY KEY(id), FOREIGN KEY(occurrenceId) "
                    + "REFERENCES occurrences(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(occurrenceStepId) REFERENCES occurrence_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO reward_bookings SELECT 'legacy-step-reward:' || os.id,"
                    + "'legacy-step-reward:' || os.id,os.occurrenceId,os.id,os.comboOwnerId,"
                    + "'LEGACY_STEP','VESSEL',os.earnedXp,os.comboPointDelta,o.scheduledOn,NULL "
                    + "FROM _m_occurrence_steps os JOIN _m_occurrences o ON o.id=os.occurrenceId "
                    + "WHERE os.earnedXp != 0 OR os.comboPointDelta != 0");
            database.execSQL("INSERT INTO reward_bookings SELECT 'legacy-occurrence-reward:' || o.id,"
                    + "'legacy-occurrence-reward:' || o.id,o.id,NULL,'task:' || o.taskId,"
                    + "'LEGACY_COMPLETION','HEAD',o.awardedXp,o.comboPointDelta,"
                    + "CASE WHEN o.completedOn='' THEN o.scheduledOn ELSE o.completedOn END,NULL "
                    + "FROM _m_occurrences o WHERE o.awardedXp != 0 OR o.comboPointDelta != 0");
            database.execSQL("CREATE INDEX index_reward_bookings_transactionId "
                    + "ON reward_bookings(transactionId)");
            database.execSQL("CREATE INDEX index_reward_bookings_occurrenceId "
                    + "ON reward_bookings(occurrenceId)");
            database.execSQL("CREATE INDEX index_reward_bookings_occurrenceStepId "
                    + "ON reward_bookings(occurrenceStepId)");
            database.execSQL("CREATE INDEX index_reward_bookings_ownerId "
                    + "ON reward_bookings(ownerId)");
            database.execSQL("CREATE UNIQUE INDEX index_reward_bookings_reversesBookingId "
                    + "ON reward_bookings(reversesBookingId)");

            database.execSQL("DROP TABLE _m_occurrence_steps");
            database.execSQL("DROP TABLE _m_occurrences");
        }
    };

    /** Normalizes the transitional comma payload into addressable per-slot result rows. */
    public static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS repetition_results ("
                    + "stepId TEXT NOT NULL, slotIndex INTEGER NOT NULL, "
                    + "actualRepetitions INTEGER NOT NULL, PRIMARY KEY(stepId,slotIndex), "
                    + "FOREIGN KEY(stepId) REFERENCES occurrence_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX IF NOT EXISTS index_repetition_results_stepId "
                    + "ON repetition_results(stepId)");
            try (Cursor cursor = database.query("SELECT id,actualRepetitions "
                    + "FROM occurrence_steps WHERE actualRepetitions <> ''")) {
                while (cursor.moveToNext()) {
                    String stepId = cursor.getString(0);
                    String legacy = cursor.getString(1);
                    List<Integer> values = parseLegacyRepetitions(stepId, legacy);
                    if (values == null) continue;
                    for (int index = 0; index < values.size(); index++)
                        database.execSQL("INSERT OR REPLACE INTO repetition_results"
                                        + "(stepId,slotIndex,actualRepetitions) VALUES (?,?,?)",
                                new Object[]{stepId, index, values.get(index)});
                }
            }
        }
    };

    /** Persists carry-forward provenance and enforces one open occurrence per task and slot. */
    public static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN originOccurrenceId TEXT");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN carryForwardReason TEXT "
                    + "NOT NULL DEFAULT 'NONE'");
            database.execSQL("CREATE TRIGGER IF NOT EXISTS occurrence_one_open_insert "
                    + "BEFORE INSERT ON occurrences WHEN NEW.state = 'OPEN' AND EXISTS "
                    + "(SELECT 1 FROM occurrences WHERE taskId = NEW.taskId AND slot = NEW.slot "
                    + "AND state = 'OPEN') BEGIN SELECT RAISE(ABORT, "
                    + "'one open occurrence per task and slot'); END");
            database.execSQL("CREATE TRIGGER IF NOT EXISTS occurrence_one_open_update "
                    + "BEFORE UPDATE OF taskId,slot,state ON occurrences "
                    + "WHEN NEW.state = 'OPEN' AND EXISTS (SELECT 1 FROM occurrences WHERE "
                    + "taskId = NEW.taskId AND slot = NEW.slot AND state = 'OPEN' AND id <> NEW.id) "
                    + "BEGIN SELECT RAISE(ABORT, 'one open occurrence per task and slot'); END");
        }
    };

    /** Replaces the empty completion-date sentinel with a real nullable column. */
    public static final Migration MIGRATION_9_10 = new Migration(9, 10) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE _m_occurrences_nullable AS SELECT * FROM occurrences");
            database.execSQL("DROP TABLE occurrences");
            database.execSQL("CREATE TABLE occurrences (id TEXT NOT NULL, taskId TEXT NOT NULL, "
                    + "scheduledOn TEXT NOT NULL, state TEXT NOT NULL, sortOrder INTEGER NOT NULL, "
                    + "completedOn TEXT, slot TEXT NOT NULL, PRIMARY KEY(id), FOREIGN KEY(taskId) "
                    + "REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO occurrences SELECT id,taskId,scheduledOn,state,sortOrder,"
                    + "CASE WHEN completedOn = '' THEN NULL ELSE completedOn END,slot "
                    + "FROM _m_occurrences_nullable");
            database.execSQL("CREATE INDEX index_occurrences_taskId ON occurrences(taskId)");
            database.execSQL("CREATE INDEX index_occurrences_state_completedOn "
                    + "ON occurrences(state,completedOn)");
            database.execSQL("CREATE UNIQUE INDEX index_occurrences_taskId_scheduledOn_slot "
                    + "ON occurrences(taskId,scheduledOn,slot)");
            database.execSQL("CREATE TRIGGER occurrence_one_open_insert "
                    + "BEFORE INSERT ON occurrences WHEN NEW.state = 'OPEN' AND EXISTS "
                    + "(SELECT 1 FROM occurrences WHERE taskId = NEW.taskId AND slot = NEW.slot "
                    + "AND state = 'OPEN') BEGIN SELECT RAISE(ABORT, "
                    + "'one open occurrence per task and slot'); END");
            database.execSQL("CREATE TRIGGER occurrence_one_open_update "
                    + "BEFORE UPDATE OF taskId,slot,state ON occurrences "
                    + "WHEN NEW.state = 'OPEN' AND EXISTS (SELECT 1 FROM occurrences WHERE "
                    + "taskId = NEW.taskId AND slot = NEW.slot AND state = 'OPEN' AND id <> NEW.id) "
                    + "BEGIN SELECT RAISE(ABORT, 'one open occurrence per task and slot'); END");
            database.execSQL("DROP TABLE _m_occurrences_nullable");
        }
    };

    /** Replaces optional task-date sentinels with real nullable columns. */
    public static final Migration MIGRATION_10_11 = new Migration(10, 11) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE _m_tasks_nullable AS SELECT * FROM tasks");
            database.execSQL("DROP TABLE tasks");
            database.execSQL("CREATE TABLE tasks (id TEXT NOT NULL, title TEXT NOT NULL, "
                    + "slot TEXT NOT NULL, recurrence TEXT NOT NULL, intervalDays INTEGER NOT NULL, "
                    + "weekdayMask INTEGER NOT NULL, ongoing INTEGER NOT NULL, conditionText TEXT NOT NULL, "
                    + "conditionDone INTEGER NOT NULL, archived INTEGER NOT NULL, nextDueOn TEXT NOT NULL, "
                    + "lastScheduledOn TEXT, lastCompletedOn TEXT, displayOrder INTEGER NOT NULL, "
                    + "hasCompletedOccurrence INTEGER NOT NULL, estimatedMinutes INTEGER, "
                    + "timeOfDayMask INTEGER NOT NULL, boundKind TEXT NOT NULL, boundUntilOn TEXT, "
                    + "boundWeeks INTEGER, remainingCount INTEGER, deadlineOn TEXT, note TEXT NOT NULL, "
                    + "PRIMARY KEY(id))");
            database.execSQL("INSERT INTO tasks SELECT id,title,slot,recurrence,intervalDays,weekdayMask,"
                    + "ongoing,conditionText,conditionDone,archived,nextDueOn,"
                    + "NULLIF(lastScheduledOn,''),NULLIF(lastCompletedOn,''),displayOrder,"
                    + "hasCompletedOccurrence,estimatedMinutes,timeOfDayMask,boundKind,"
                    + "NULLIF(boundUntilOn,''),boundWeeks,remainingCount,NULLIF(deadlineOn,''),note "
                    + "FROM _m_tasks_nullable");
            database.execSQL("CREATE INDEX index_tasks_archived_conditionDone_displayOrder "
                    + "ON tasks (archived,conditionDone,displayOrder)");
            database.execSQL("DROP TABLE _m_tasks_nullable");
        }
    };

    /** Normalizes independently sortable task placements for each configured time of day. */
    public static final Migration MIGRATION_11_12 = new Migration(11, 12) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE task_schedule_entries (id TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, slot TEXT NOT NULL, displayOrder INTEGER NOT NULL, "
                    + "PRIMARY KEY(id), FOREIGN KEY(taskId) REFERENCES tasks(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_task_schedule_entries_taskId "
                    + "ON task_schedule_entries(taskId)");
            database.execSQL("CREATE UNIQUE INDEX index_task_schedule_entries_taskId_slot "
                    + "ON task_schedule_entries(taskId,slot)");
            database.execSQL("CREATE INDEX index_task_schedule_entries_slot_displayOrder "
                    + "ON task_schedule_entries(slot,displayOrder)");
            database.execSQL("INSERT INTO task_schedule_entries(id,taskId,slot,displayOrder) "
                    + "SELECT 'schedule:' || id || ':' || slot,id,slot,displayOrder FROM tasks "
                    + "WHERE recurrence='ONCE'");
            insertScheduleBit(database, 1, "MORNING");
            insertScheduleBit(database, 2, "MIDDAY");
            insertScheduleBit(database, 4, "EVENING");
            insertScheduleBit(database, 8, "LATER");
            database.execSQL("INSERT OR IGNORE INTO task_schedule_entries"
                    + "(id,taskId,slot,displayOrder) SELECT 'schedule:' || id || ':' || slot,"
                    + "id,slot,displayOrder FROM tasks WHERE recurrence<>'ONCE' "
                    + "AND (timeOfDayMask & 15)=0");
        }

        private void insertScheduleBit(SupportSQLiteDatabase database, int bit, String slot) {
            database.execSQL("INSERT INTO task_schedule_entries(id,taskId,slot,displayOrder) "
                    + "SELECT 'schedule:' || id || ':" + slot + "',id,'" + slot
                    + "',displayOrder FROM tasks WHERE recurrence<>'ONCE' "
                    + "AND (timeOfDayMask & " + bit + ")<>0");
        }
    };

    /** Makes normalized schedule placements the only persisted time-of-day truth. */
    public static final Migration MIGRATION_12_13 = new Migration(12, 13) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE task_schedule_entries "
                    + "RENAME TO _m_task_schedule_entries");
            database.execSQL("DROP INDEX index_task_schedule_entries_taskId");
            database.execSQL("DROP INDEX index_task_schedule_entries_taskId_slot");
            database.execSQL("DROP INDEX index_task_schedule_entries_slot_displayOrder");
            database.execSQL("ALTER TABLE tasks RENAME TO _m_tasks_schedule_projection");
            database.execSQL("CREATE TABLE tasks (id TEXT NOT NULL, title TEXT NOT NULL, "
                    + "recurrence TEXT NOT NULL, intervalDays INTEGER NOT NULL, "
                    + "weekdayMask INTEGER NOT NULL, ongoing INTEGER NOT NULL, "
                    + "conditionText TEXT NOT NULL, conditionDone INTEGER NOT NULL, "
                    + "archived INTEGER NOT NULL, nextDueOn TEXT NOT NULL, "
                    + "lastScheduledOn TEXT, lastCompletedOn TEXT, catalogOrder INTEGER NOT NULL, "
                    + "hasCompletedOccurrence INTEGER NOT NULL, estimatedMinutes INTEGER, "
                    + "boundKind TEXT NOT NULL, boundUntilOn TEXT, boundWeeks INTEGER, "
                    + "remainingCount INTEGER, deadlineOn TEXT, note TEXT NOT NULL, "
                    + "PRIMARY KEY(id))");
            database.execSQL("INSERT INTO tasks(id,title,recurrence,intervalDays,weekdayMask,"
                    + "ongoing,conditionText,conditionDone,archived,nextDueOn,lastScheduledOn,"
                    + "lastCompletedOn,catalogOrder,hasCompletedOccurrence,estimatedMinutes,"
                    + "boundKind,boundUntilOn,boundWeeks,remainingCount,deadlineOn,note) "
                    + "SELECT id,title,recurrence,intervalDays,weekdayMask,ongoing,conditionText,"
                    + "conditionDone,archived,nextDueOn,lastScheduledOn,lastCompletedOn,"
                    + "displayOrder,hasCompletedOccurrence,estimatedMinutes,boundKind,"
                    + "boundUntilOn,boundWeeks,remainingCount,deadlineOn,note "
                    + "FROM _m_tasks_schedule_projection");
            database.execSQL("CREATE INDEX index_tasks_archived_conditionDone_catalogOrder "
                    + "ON tasks(archived,conditionDone,catalogOrder)");
            database.execSQL("CREATE TABLE task_schedule_entries (id TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, slot TEXT NOT NULL, displayOrder INTEGER NOT NULL, "
                    + "PRIMARY KEY(id), FOREIGN KEY(taskId) REFERENCES tasks(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO task_schedule_entries(id,taskId,slot,displayOrder) "
                    + "SELECT id,taskId,slot,displayOrder FROM _m_task_schedule_entries");
            database.execSQL("CREATE INDEX index_task_schedule_entries_taskId "
                    + "ON task_schedule_entries(taskId)");
            database.execSQL("CREATE UNIQUE INDEX index_task_schedule_entries_taskId_slot "
                    + "ON task_schedule_entries(taskId,slot)");
            database.execSQL("CREATE INDEX index_task_schedule_entries_slot_displayOrder "
                    + "ON task_schedule_entries(slot,displayOrder)");
            database.execSQL("DROP TABLE _m_task_schedule_entries");
            database.execSQL("DROP TABLE _m_tasks_schedule_projection");
        }
    };

    /** Keeps reward ledger rows immutable while allowing their current UI assignment to move. */
    public static final Migration MIGRATION_13_14 = new Migration(13, 14) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE reward_assignments (bookingId TEXT NOT NULL, "
                    + "occurrenceId TEXT NOT NULL, PRIMARY KEY(bookingId), "
                    + "FOREIGN KEY(bookingId) REFERENCES reward_bookings(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(occurrenceId) REFERENCES occurrences(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_reward_assignments_occurrenceId "
                    + "ON reward_assignments(occurrenceId)");
        }
    };

    /** Adds optional calendar-day cadence to reusable step templates. */
    public static final Migration MIGRATION_14_15 = new Migration(14, 15) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE task_steps ADD COLUMN intervalDays "
                    + "INTEGER NOT NULL DEFAULT 0");
        }
    };

    /** Persists the immutable first due date used by calendar-day step cadences. */
    public static final Migration MIGRATION_15_16 = new Migration(15, 16) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE tasks ADD COLUMN cadenceAnchorOn TEXT");
            database.execSQL("UPDATE tasks SET cadenceAnchorOn = ("
                    + "SELECT MIN(occurrences.scheduledOn) FROM occurrences "
                    + "WHERE occurrences.taskId = tasks.id)");
            database.execSQL("UPDATE tasks SET cadenceAnchorOn = NULLIF(nextDueOn, '') "
                    + "WHERE cadenceAnchorOn IS NULL");
        }
    };

    /** Adds per-step rest policies and durable user-started countdown sessions. */
    public static final Migration MIGRATION_16_17 = new Migration(16, 17) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE task_steps ADD COLUMN restTimerMode "
                    + "TEXT NOT NULL DEFAULT 'INHERIT'");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN restTimerSeconds INTEGER");
            database.execSQL("UPDATE task_steps SET restTimerMode = 'OFF' "
                    + "WHERE amountKind <> 'SETS_REPS'");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN restTimerMode "
                    + "TEXT NOT NULL DEFAULT 'INHERIT'");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN restTimerSeconds INTEGER");
            database.execSQL("UPDATE occurrence_steps SET restTimerMode = 'OFF' "
                    + "WHERE amountKind <> 'SETS_REPS'");
            database.execSQL("CREATE TABLE timer_sessions (id TEXT NOT NULL, stepId TEXT NOT NULL, "
                    + "title TEXT NOT NULL, kind TEXT NOT NULL, state TEXT NOT NULL, "
                    + "totalSeconds INTEGER NOT NULL, remainingMillis INTEGER NOT NULL, "
                    + "targetElapsedRealtime INTEGER NOT NULL, targetEpochMillis INTEGER NOT NULL, "
                    + "notificationId INTEGER NOT NULL, completionObserved INTEGER NOT NULL, "
                    + "PRIMARY KEY(id), FOREIGN KEY(stepId) REFERENCES occurrence_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_timer_sessions_stepId ON timer_sessions(stepId)");
        }
    };

    /** Adds genuine scheduled combo obligations and idempotent decay evaluation events. */
    public static final Migration MIGRATION_17_18 = new Migration(17, 18) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE tasks ADD COLUMN missedOccurrenceMode TEXT "
                    + "NOT NULL DEFAULT 'COLLAPSE'");
            database.execSQL("DROP TRIGGER IF EXISTS occurrence_one_open_insert");
            database.execSQL("DROP TRIGGER IF EXISTS occurrence_one_open_update");
            database.execSQL("CREATE TABLE combo_obligations (id TEXT NOT NULL, "
                    + "ownerId TEXT NOT NULL, taskId TEXT NOT NULL, kind TEXT NOT NULL, "
                    + "slot TEXT NOT NULL, scheduledOn TEXT NOT NULL, occurrenceId TEXT NOT NULL, "
                    + "state TEXT NOT NULL, resolvedOn TEXT, PRIMARY KEY(id), "
                    + "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(occurrenceId) REFERENCES occurrences(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_combo_obligations_taskId "
                    + "ON combo_obligations(taskId)");
            database.execSQL("CREATE INDEX index_combo_obligations_occurrenceId "
                    + "ON combo_obligations(occurrenceId)");
            database.execSQL("CREATE INDEX index_combo_obligations_ownerId_state_scheduledOn "
                    + "ON combo_obligations(ownerId,state,scheduledOn)");
            database.execSQL("CREATE TABLE combo_decay_events (ownerId TEXT NOT NULL, "
                    + "eventOn TEXT NOT NULL, bookingId TEXT, PRIMARY KEY(ownerId,eventOn))");
            database.execSQL("CREATE INDEX index_combo_decay_events_bookingId "
                    + "ON combo_decay_events(bookingId)");
            database.execSQL("INSERT OR IGNORE INTO combo_obligations "
                    + "SELECT 'task:' || o.taskId || '|' || o.slot || '|' || o.scheduledOn, "
                    + "'task:' || o.taskId,o.taskId,'TASK',o.slot,o.scheduledOn,o.id,'OPEN',NULL "
                    + "FROM occurrences o WHERE o.state='OPEN'");
            database.execSQL("INSERT OR IGNORE INTO combo_obligations "
                    + "SELECT os.comboOwnerId || '|' || o.slot || '|' || o.scheduledOn, "
                    + "os.comboOwnerId,o.taskId,'STEP',o.slot,o.scheduledOn,o.id,"
                    + "CASE WHEN os.done=1 THEN 'RESOLVED' ELSE 'OPEN' END,"
                    + "CASE WHEN os.done=1 THEN o.scheduledOn ELSE NULL END "
                    + "FROM occurrence_steps os JOIN occurrences o ON o.id=os.occurrenceId "
                    + "WHERE o.state='OPEN'");
        }
    };

    /** Freezes the full planned step XP on the first quantitative ledger booking. */
    public static final Migration MIGRATION_18_19 = new Migration(18, 19) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE reward_bookings ADD COLUMN plannedXp INTEGER");
        }
    };

    /** Adds generic step-flow definitions, capacity leases and durable runtime snapshots. */
    public static final Migration MIGRATION_19_20 = new Migration(19, 20) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE task_steps ADD COLUMN activationKind TEXT "
                    + "NOT NULL DEFAULT 'SCHEDULED'");

            database.execSQL("ALTER TABLE occurrences ADD COLUMN kind TEXT "
                    + "NOT NULL DEFAULT 'SCHEDULED'");
            database.execSQL("ALTER TABLE occurrences ADD COLUMN sourceKey TEXT "
                    + "NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE occurrences ADD COLUMN flowRunId TEXT");
            database.execSQL("ALTER TABLE occurrences ADD COLUMN flowSheetSequence INTEGER "
                    + "NOT NULL DEFAULT 0");
            database.execSQL("UPDATE occurrences SET kind = CASE WHEN id LIKE 'condition:%' "
                    + "THEN 'CONDITION' ELSE 'SCHEDULED' END");
            database.execSQL("UPDATE occurrences SET sourceKey = CASE WHEN kind='CONDITION' "
                    + "THEN 'condition:' || taskId ELSE 'scheduled:' || taskId || ':' || "
                    + "scheduledOn || ':' || slot END");
            database.execSQL("DROP INDEX index_occurrences_taskId_scheduledOn_slot");
            database.execSQL("CREATE UNIQUE INDEX index_occurrences_sourceKey "
                    + "ON occurrences(sourceKey)");
            database.execSQL("CREATE INDEX index_occurrences_flowRunId "
                    + "ON occurrences(flowRunId)");

            database.execSQL("CREATE TABLE capacity_resources (id TEXT NOT NULL, "
                    + "name TEXT NOT NULL, normalizedName TEXT NOT NULL, capacity INTEGER NOT NULL, "
                    + "PRIMARY KEY(id))");
            database.execSQL("CREATE UNIQUE INDEX index_capacity_resources_normalizedName "
                    + "ON capacity_resources(normalizedName)");

            database.execSQL("CREATE TABLE step_transitions (sourceStepId TEXT NOT NULL, "
                    + "targetStepId TEXT NOT NULL, delayMode TEXT NOT NULL, "
                    + "defaultDelayMillis INTEGER NOT NULL, lastUsedDelayMillis INTEGER, "
                    + "PRIMARY KEY(sourceStepId), FOREIGN KEY(sourceStepId) REFERENCES "
                    + "task_steps(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(targetStepId) REFERENCES task_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_step_transitions_targetStepId "
                    + "ON step_transitions(targetStepId)");

            database.execSQL("CREATE TABLE step_resource_leases (id TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, acquireStepId TEXT NOT NULL, releaseStepId TEXT NOT NULL, "
                    + "resourceId TEXT NOT NULL, units INTEGER NOT NULL, PRIMARY KEY(id), "
                    + "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(acquireStepId) REFERENCES task_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(releaseStepId) "
                    + "REFERENCES task_steps(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(resourceId) REFERENCES capacity_resources(id) "
                    + "ON UPDATE NO ACTION ON DELETE RESTRICT)");
            database.execSQL("CREATE INDEX index_step_resource_leases_taskId "
                    + "ON step_resource_leases(taskId)");
            database.execSQL("CREATE INDEX index_step_resource_leases_acquireStepId "
                    + "ON step_resource_leases(acquireStepId)");
            database.execSQL("CREATE INDEX index_step_resource_leases_releaseStepId "
                    + "ON step_resource_leases(releaseStepId)");
            database.execSQL("CREATE INDEX index_step_resource_leases_resourceId "
                    + "ON step_resource_leases(resourceId)");

            database.execSQL("CREATE TABLE step_flow_runs (id TEXT NOT NULL, taskId TEXT NOT NULL, "
                    + "seedStepId TEXT NOT NULL, sourceKey TEXT NOT NULL, scheduledOn TEXT NOT NULL, "
                    + "slot TEXT NOT NULL, state TEXT NOT NULL, currentPosition INTEGER NOT NULL, "
                    + "readyAtEpochMillis INTEGER, currentSheetOccurrenceId TEXT, "
                    + "queueOrder INTEGER NOT NULL, nextSheetSequence INTEGER NOT NULL, "
                    + "createdAtEpochMillis INTEGER NOT NULL, updatedAtEpochMillis INTEGER NOT NULL, "
                    + "PRIMARY KEY(id), FOREIGN KEY(taskId) REFERENCES tasks(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_step_flow_runs_taskId ON step_flow_runs(taskId)");
            database.execSQL("CREATE INDEX index_step_flow_runs_seedStepId "
                    + "ON step_flow_runs(seedStepId)");
            database.execSQL("CREATE UNIQUE INDEX index_step_flow_runs_sourceKey "
                    + "ON step_flow_runs(sourceKey)");
            database.execSQL("CREATE INDEX index_step_flow_runs_state_readyAtEpochMillis "
                    + "ON step_flow_runs(state,readyAtEpochMillis)");
            database.execSQL("CREATE INDEX index_step_flow_runs_state_queueOrder_createdAtEpochMillis "
                    + "ON step_flow_runs(state,queueOrder,createdAtEpochMillis)");

            database.execSQL("CREATE TABLE flow_run_steps (id TEXT NOT NULL, runId TEXT NOT NULL, "
                    + "position INTEGER NOT NULL, sourceTemplateId TEXT NOT NULL, text TEXT NOT NULL, "
                    + "amountKind TEXT NOT NULL, plannedSets INTEGER, plannedReps INTEGER, "
                    + "plannedDurationSeconds INTEGER, restTimerMode TEXT NOT NULL, "
                    + "restTimerSeconds INTEGER, note TEXT NOT NULL, delayMode TEXT, "
                    + "defaultDelayMillis INTEGER, lastUsedDelayMillis INTEGER, "
                    + "chosenDelayMillis INTEGER, PRIMARY KEY(id), FOREIGN KEY(runId) "
                    + "REFERENCES step_flow_runs(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_flow_run_steps_runId ON flow_run_steps(runId)");
            database.execSQL("CREATE UNIQUE INDEX index_flow_run_steps_runId_position "
                    + "ON flow_run_steps(runId,position)");
            database.execSQL("CREATE INDEX index_flow_run_steps_sourceTemplateId "
                    + "ON flow_run_steps(sourceTemplateId)");

            database.execSQL("CREATE TABLE flow_run_resources (id TEXT NOT NULL, "
                    + "runId TEXT NOT NULL, sourceLeaseId TEXT NOT NULL, resourceId TEXT NOT NULL, "
                    + "resourceName TEXT NOT NULL, capacityAtCreation INTEGER NOT NULL, "
                    + "units INTEGER NOT NULL, acquirePosition INTEGER NOT NULL, "
                    + "releasePosition INTEGER NOT NULL, state TEXT NOT NULL, "
                    + "reservedAtEpochMillis INTEGER, activatedAtEpochMillis INTEGER, "
                    + "releasedAtEpochMillis INTEGER, PRIMARY KEY(id), FOREIGN KEY(runId) "
                    + "REFERENCES step_flow_runs(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_flow_run_resources_runId "
                    + "ON flow_run_resources(runId)");
            database.execSQL("CREATE INDEX index_flow_run_resources_resourceId_state "
                    + "ON flow_run_resources(resourceId,state)");
            database.execSQL("CREATE INDEX index_flow_run_resources_runId_acquirePosition "
                    + "ON flow_run_resources(runId,acquirePosition)");
        }
    };

    /** Adds explainable per-step training prescriptions, set effort logs and adjustment audit. */
    public static final Migration MIGRATION_20_21 = new Migration(20, 21) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantEnabled "
                    + "INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantMinSets "
                    + "INTEGER NOT NULL DEFAULT 2");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantMaxSets "
                    + "INTEGER NOT NULL DEFAULT 3");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantMinReps "
                    + "INTEGER NOT NULL DEFAULT 8");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantMaxReps "
                    + "INTEGER NOT NULL DEFAULT 12");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantTargetRir "
                    + "INTEGER NOT NULL DEFAULT 2");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantLoadIncrementMilli "
                    + "INTEGER NOT NULL DEFAULT 2500");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantWeeklySetCeiling "
                    + "INTEGER NOT NULL DEFAULT 10");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN plannedLoadMode "
                    + "TEXT NOT NULL DEFAULT 'UNSPECIFIED'");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN plannedLoadUnit "
                    + "TEXT NOT NULL DEFAULT 'NONE'");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN plannedLoadMilli INTEGER");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN primaryMuscle TEXT");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN secondaryMuscles "
                    + "TEXT NOT NULL DEFAULT ''");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantStatus "
                    + "TEXT NOT NULL DEFAULT 'DISABLED'");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantObservations "
                    + "INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantReadyStreak "
                    + "INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE task_steps ADD COLUMN assistantHardStreak "
                    + "INTEGER NOT NULL DEFAULT 0");

            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN plannedLoadMode "
                    + "TEXT NOT NULL DEFAULT 'UNSPECIFIED'");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN plannedLoadUnit "
                    + "TEXT NOT NULL DEFAULT 'NONE'");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN plannedLoadMilli INTEGER");
            database.execSQL("ALTER TABLE occurrence_steps ADD COLUMN targetRir "
                    + "INTEGER NOT NULL DEFAULT 2");

            database.execSQL("ALTER TABLE flow_run_steps ADD COLUMN plannedLoadMode "
                    + "TEXT NOT NULL DEFAULT 'UNSPECIFIED'");
            database.execSQL("ALTER TABLE flow_run_steps ADD COLUMN plannedLoadUnit "
                    + "TEXT NOT NULL DEFAULT 'NONE'");
            database.execSQL("ALTER TABLE flow_run_steps ADD COLUMN plannedLoadMilli INTEGER");
            database.execSQL("ALTER TABLE flow_run_steps ADD COLUMN targetRir "
                    + "INTEGER NOT NULL DEFAULT 2");

            database.execSQL("ALTER TABLE repetition_results ADD COLUMN loadMode "
                    + "TEXT NOT NULL DEFAULT 'UNSPECIFIED'");
            database.execSQL("ALTER TABLE repetition_results ADD COLUMN loadUnit "
                    + "TEXT NOT NULL DEFAULT 'NONE'");
            database.execSQL("ALTER TABLE repetition_results ADD COLUMN loadMilli INTEGER");
            database.execSQL("ALTER TABLE repetition_results ADD COLUMN rir INTEGER");
            database.execSQL("ALTER TABLE repetition_results ADD COLUMN source "
                    + "TEXT NOT NULL DEFAULT 'LEGACY'");
            database.execSQL("ALTER TABLE repetition_results ADD COLUMN safetyFlag "
                    + "TEXT NOT NULL DEFAULT 'NONE'");

            database.execSQL("CREATE TABLE training_adjustments (id TEXT NOT NULL, "
                    + "templateId TEXT NOT NULL, sourceOccurrenceStepId TEXT NOT NULL, "
                    + "reason TEXT NOT NULL, beforeSets INTEGER NOT NULL, "
                    + "beforeReps INTEGER NOT NULL, beforeLoadMode TEXT NOT NULL, "
                    + "beforeLoadUnit TEXT NOT NULL, beforeLoadMilli INTEGER, "
                    + "afterSets INTEGER NOT NULL, afterReps INTEGER NOT NULL, "
                    + "afterLoadMode TEXT NOT NULL, afterLoadUnit TEXT NOT NULL, "
                    + "afterLoadMilli INTEGER, createdOn TEXT NOT NULL, state TEXT NOT NULL, "
                    + "PRIMARY KEY(id), FOREIGN KEY(templateId) REFERENCES task_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_training_adjustments_templateId "
                    + "ON training_adjustments(templateId)");
            database.execSQL("CREATE INDEX index_training_adjustments_sourceOccurrenceStepId "
                    + "ON training_adjustments(sourceOccurrenceStepId)");
        }
    };

    /** Removes assumed increments and persists explicit, versioned load decisions. */
    public static final Migration MIGRATION_21_22 = new Migration(21, 22) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE _p3_step_transitions AS "
                    + "SELECT * FROM step_transitions");
            database.execSQL("CREATE TABLE _p3_step_resource_leases AS "
                    + "SELECT * FROM step_resource_leases");
            database.execSQL("CREATE TABLE _p3_training_adjustments AS SELECT rowid AS "
                    + "legacyAuditOrder,* FROM training_adjustments");
            database.execSQL("DROP TABLE step_transitions");
            database.execSQL("DROP TABLE step_resource_leases");
            database.execSQL("DROP TABLE training_adjustments");

            database.execSQL("CREATE TABLE _new_task_steps (id TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, position INTEGER NOT NULL, text TEXT NOT NULL, "
                    + "weekdayMask INTEGER NOT NULL, intervalDays INTEGER NOT NULL, "
                    + "amountKind TEXT NOT NULL, plannedSets INTEGER, plannedReps INTEGER, "
                    + "plannedDurationSeconds INTEGER, restTimerMode TEXT NOT NULL, "
                    + "restTimerSeconds INTEGER, assistantEnabled INTEGER NOT NULL, "
                    + "assistantMinSets INTEGER NOT NULL, assistantMaxSets INTEGER NOT NULL, "
                    + "assistantMinReps INTEGER NOT NULL, assistantMaxReps INTEGER NOT NULL, "
                    + "assistantTargetRir INTEGER NOT NULL, "
                    + "assistantWeeklySetCeiling INTEGER NOT NULL, "
                    + "plannedLoadMode TEXT NOT NULL, plannedLoadUnit TEXT NOT NULL, "
                    + "plannedLoadMilli INTEGER, primaryMuscle TEXT, "
                    + "secondaryMuscles TEXT NOT NULL, assistantStatus TEXT NOT NULL, "
                    + "assistantObservations INTEGER NOT NULL, "
                    + "assistantReadyStreak INTEGER NOT NULL, "
                    + "assistantHardStreak INTEGER NOT NULL, note TEXT NOT NULL, "
                    + "activationKind TEXT NOT NULL DEFAULT 'SCHEDULED', PRIMARY KEY(id), "
                    + "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION "
                    + "ON DELETE CASCADE)");
            database.execSQL("INSERT INTO _new_task_steps (id,taskId,position,text,weekdayMask,"
                    + "intervalDays,amountKind,plannedSets,plannedReps,plannedDurationSeconds,"
                    + "restTimerMode,restTimerSeconds,assistantEnabled,assistantMinSets,"
                    + "assistantMaxSets,assistantMinReps,assistantMaxReps,assistantTargetRir,"
                    + "assistantWeeklySetCeiling,plannedLoadMode,plannedLoadUnit,plannedLoadMilli,"
                    + "primaryMuscle,secondaryMuscles,assistantStatus,assistantObservations,"
                    + "assistantReadyStreak,assistantHardStreak,note,activationKind) SELECT "
                    + "id,taskId,position,text,weekdayMask,intervalDays,amountKind,plannedSets,"
                    + "plannedReps,plannedDurationSeconds,restTimerMode,restTimerSeconds,"
                    + "assistantEnabled,assistantMinSets,assistantMaxSets,assistantMinReps,"
                    + "assistantMaxReps,assistantTargetRir,assistantWeeklySetCeiling,"
                    + "plannedLoadMode,plannedLoadUnit,plannedLoadMilli,primaryMuscle,"
                    + "secondaryMuscles,assistantStatus,assistantObservations,"
                    + "assistantReadyStreak,assistantHardStreak,note,activationKind "
                    + "FROM task_steps");
            database.execSQL("DROP TABLE task_steps");
            database.execSQL("ALTER TABLE _new_task_steps RENAME TO task_steps");
            database.execSQL("CREATE INDEX index_task_steps_taskId ON task_steps(taskId)");

            database.execSQL("CREATE TABLE step_transitions (sourceStepId TEXT NOT NULL, "
                    + "targetStepId TEXT NOT NULL, delayMode TEXT NOT NULL, "
                    + "defaultDelayMillis INTEGER NOT NULL, lastUsedDelayMillis INTEGER, "
                    + "PRIMARY KEY(sourceStepId), FOREIGN KEY(sourceStepId) REFERENCES "
                    + "task_steps(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(targetStepId) REFERENCES task_steps(id) ON UPDATE NO ACTION "
                    + "ON DELETE CASCADE)");
            database.execSQL("INSERT INTO step_transitions(sourceStepId,targetStepId,delayMode,"
                    + "defaultDelayMillis,lastUsedDelayMillis) SELECT sourceStepId,targetStepId,"
                    + "delayMode,defaultDelayMillis,lastUsedDelayMillis "
                    + "FROM _p3_step_transitions");
            database.execSQL("CREATE INDEX index_step_transitions_targetStepId "
                    + "ON step_transitions(targetStepId)");
            database.execSQL("DROP TABLE _p3_step_transitions");

            database.execSQL("CREATE TABLE step_resource_leases (id TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, acquireStepId TEXT NOT NULL, "
                    + "releaseStepId TEXT NOT NULL, resourceId TEXT NOT NULL, "
                    + "units INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(taskId) REFERENCES "
                    + "tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                    + "FOREIGN KEY(acquireStepId) REFERENCES task_steps(id) ON UPDATE NO ACTION "
                    + "ON DELETE CASCADE, FOREIGN KEY(releaseStepId) REFERENCES task_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(resourceId) REFERENCES "
                    + "capacity_resources(id) ON UPDATE NO ACTION ON DELETE RESTRICT)");
            database.execSQL("INSERT INTO step_resource_leases(id,taskId,acquireStepId,"
                    + "releaseStepId,resourceId,units) SELECT id,taskId,acquireStepId,"
                    + "releaseStepId,resourceId,units FROM _p3_step_resource_leases");
            database.execSQL("CREATE INDEX index_step_resource_leases_taskId "
                    + "ON step_resource_leases(taskId)");
            database.execSQL("CREATE INDEX index_step_resource_leases_acquireStepId "
                    + "ON step_resource_leases(acquireStepId)");
            database.execSQL("CREATE INDEX index_step_resource_leases_releaseStepId "
                    + "ON step_resource_leases(releaseStepId)");
            database.execSQL("CREATE INDEX index_step_resource_leases_resourceId "
                    + "ON step_resource_leases(resourceId)");
            database.execSQL("DROP TABLE _p3_step_resource_leases");

            database.execSQL("CREATE TABLE training_adjustments (id TEXT NOT NULL, "
                    + "templateId TEXT NOT NULL, sourceOccurrenceStepId TEXT NOT NULL, "
                    + "reason TEXT NOT NULL, beforeSets INTEGER NOT NULL, "
                    + "beforeReps INTEGER NOT NULL, beforeLoadMode TEXT NOT NULL, "
                    + "beforeLoadUnit TEXT NOT NULL, beforeLoadMilli INTEGER, "
                    + "afterSets INTEGER NOT NULL, afterReps INTEGER NOT NULL, "
                    + "afterLoadMode TEXT NOT NULL, afterLoadUnit TEXT NOT NULL, "
                    + "afterLoadMilli INTEGER, createdOn TEXT NOT NULL, state TEXT NOT NULL, "
                    + "auditOrder INTEGER NOT NULL, ruleVersion INTEGER NOT NULL, "
                    + "PRIMARY KEY(id), FOREIGN KEY(templateId) REFERENCES task_steps(id) "
                    + "ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("INSERT INTO training_adjustments (id,templateId,"
                    + "sourceOccurrenceStepId,reason,beforeSets,beforeReps,beforeLoadMode,"
                    + "beforeLoadUnit,beforeLoadMilli,afterSets,afterReps,afterLoadMode,"
                    + "afterLoadUnit,afterLoadMilli,createdOn,state,auditOrder,ruleVersion) "
                    + "SELECT id,templateId,sourceOccurrenceStepId,reason,beforeSets,beforeReps,"
                    + "beforeLoadMode,beforeLoadUnit,beforeLoadMilli,afterSets,afterReps,"
                    + "afterLoadMode,afterLoadUnit,afterLoadMilli,createdOn,state,"
                    + "legacyAuditOrder,1 FROM _p3_training_adjustments");
            database.execSQL("CREATE INDEX index_training_adjustments_templateId "
                    + "ON training_adjustments(templateId)");
            database.execSQL("CREATE INDEX index_training_adjustments_sourceOccurrenceStepId "
                    + "ON training_adjustments(sourceOccurrenceStepId)");
            database.execSQL("CREATE UNIQUE INDEX index_training_adjustments_auditOrder "
                    + "ON training_adjustments(auditOrder)");
            database.execSQL("DROP TABLE _p3_training_adjustments");

            database.execSQL("CREATE TABLE training_load_requests (id TEXT NOT NULL, "
                    + "templateId TEXT NOT NULL, sourceOccurrenceStepId TEXT NOT NULL, "
                    + "direction TEXT NOT NULL, currentLoadMode TEXT NOT NULL, "
                    + "currentLoadUnit TEXT NOT NULL, currentLoadMilli INTEGER NOT NULL, "
                    + "createdOn TEXT NOT NULL, auditOrder INTEGER NOT NULL, "
                    + "ruleVersion INTEGER NOT NULL, state TEXT NOT NULL, "
                    + "resolution TEXT NOT NULL, resolvedOn TEXT, PRIMARY KEY(id), "
                    + "FOREIGN KEY(templateId) REFERENCES task_steps(id) ON UPDATE NO ACTION "
                    + "ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_training_load_requests_templateId "
                    + "ON training_load_requests(templateId)");
            database.execSQL("CREATE INDEX index_training_load_requests_sourceOccurrenceStepId "
                    + "ON training_load_requests(sourceOccurrenceStepId)");
            database.execSQL("CREATE UNIQUE INDEX index_training_load_requests_auditOrder "
                    + "ON training_load_requests(auditOrder)");
        }
    };

    /** Separates due candidates, started runs and the shared Today sheet. */
    public static final Migration MIGRATION_22_23 = new Migration(22, 23) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE flow_candidates (id TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, seedStepId TEXT NOT NULL, sourceKey TEXT NOT NULL, "
                    + "scheduledOn TEXT NOT NULL, slot TEXT NOT NULL, queueOrder INTEGER NOT NULL, "
                    + "createdAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(taskId) "
                    + "REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE INDEX index_flow_candidates_taskId "
                    + "ON flow_candidates(taskId)");
            database.execSQL("CREATE UNIQUE INDEX index_flow_candidates_sourceKey "
                    + "ON flow_candidates(sourceKey)");
            database.execSQL("CREATE UNIQUE INDEX index_flow_candidates_taskId_seedStepId_slot "
                    + "ON flow_candidates(taskId,seedStepId,slot)");
            database.execSQL("CREATE INDEX "
                    + "index_flow_candidates_slot_queueOrder_createdAtEpochMillis "
                    + "ON flow_candidates(slot,queueOrder,createdAtEpochMillis)");

            database.execSQL("CREATE TABLE flow_task_sheet_placements (id TEXT NOT NULL, "
                    + "taskId TEXT NOT NULL, slot TEXT NOT NULL, displayOn TEXT NOT NULL, "
                    + "sortOrder INTEGER NOT NULL, PRIMARY KEY(id), FOREIGN KEY(taskId) "
                    + "REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
            database.execSQL("CREATE UNIQUE INDEX "
                    + "index_flow_task_sheet_placements_taskId_slot "
                    + "ON flow_task_sheet_placements(taskId,slot)");
            database.execSQL("CREATE INDEX "
                    + "index_flow_task_sheet_placements_slot_displayOn_sortOrder "
                    + "ON flow_task_sheet_placements(slot,displayOn,sortOrder)");

            database.execSQL("CREATE TEMP TABLE _clean_flow_candidates(id TEXT PRIMARY KEY)");
            database.execSQL("INSERT INTO _clean_flow_candidates SELECT run.id "
                    + "FROM step_flow_runs run WHERE run.state='PENDING_START' "
                    + "AND run.currentPosition=0 "
                    + "AND NOT EXISTS (SELECT 1 FROM flow_run_resources resource "
                    + "WHERE resource.runId=run.id AND resource.state!='PLANNED') "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "JOIN occurrence_steps step ON step.occurrenceId=occurrence.id "
                    + "WHERE occurrence.flowRunId=run.id AND (step.done=1 "
                    + "OR LENGTH(TRIM(step.actualRepetitions))>0)) "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "WHERE occurrence.flowRunId=run.id "
                    + "AND (occurrence.state!='OPEN' OR occurrence.completedOn IS NOT NULL)) "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "JOIN occurrence_steps step ON step.occurrenceId=occurrence.id "
                    + "JOIN repetition_results result ON result.stepId=step.id "
                    + "WHERE occurrence.flowRunId=run.id) "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "JOIN occurrence_steps step ON step.occurrenceId=occurrence.id "
                    + "JOIN timer_sessions timer ON timer.stepId=step.id "
                    + "WHERE occurrence.flowRunId=run.id) "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "JOIN reward_bookings booking ON booking.occurrenceId=occurrence.id "
                    + "WHERE occurrence.flowRunId=run.id) "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "JOIN occurrence_steps step ON step.occurrenceId=occurrence.id "
                    + "JOIN reward_bookings booking ON booking.occurrenceStepId=step.id "
                    + "WHERE occurrence.flowRunId=run.id) "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "JOIN reward_assignments assignment ON assignment.occurrenceId=occurrence.id "
                    + "WHERE occurrence.flowRunId=run.id) "
                    + "AND NOT EXISTS (SELECT 1 FROM occurrences occurrence "
                    + "JOIN combo_obligations obligation ON obligation.occurrenceId=occurrence.id "
                    + "WHERE occurrence.flowRunId=run.id "
                    + "AND (obligation.state!='OPEN' OR obligation.resolvedOn IS NOT NULL))");

            database.execSQL("INSERT OR IGNORE INTO flow_candidates(id,taskId,seedStepId,"
                    + "sourceKey,scheduledOn,slot,queueOrder,createdAtEpochMillis) "
                    + "SELECT run.id,run.taskId,run.seedStepId,run.sourceKey,run.scheduledOn,"
                    + "run.slot,run.queueOrder,run.createdAtEpochMillis FROM step_flow_runs run "
                    + "JOIN _clean_flow_candidates clean ON clean.id=run.id "
                    + "ORDER BY run.queueOrder,run.createdAtEpochMillis,run.id");

            database.execSQL("INSERT OR IGNORE INTO flow_task_sheet_placements(id,taskId,slot,"
                    + "displayOn,sortOrder) SELECT 'flow-task-sheet:' || taskId || ':' || slot,"
                    + "taskId,slot,MIN(scheduledOn),MIN(sortOrder) FROM occurrences "
                    + "WHERE kind='FLOW_SHEET' GROUP BY taskId,slot");
            database.execSQL("INSERT OR IGNORE INTO flow_task_sheet_placements(id,taskId,slot,"
                    + "displayOn,sortOrder) SELECT 'flow-task-sheet:' || taskId || ':' || slot,"
                    + "taskId,slot,MIN(scheduledOn),CAST(MIN(queueOrder / 1000000000) AS INTEGER) "
                    + "FROM flow_candidates GROUP BY taskId,slot");

            // Room enables FK constraints only in onOpen, after this upgrade transaction.
            // Delete unused children explicitly; results, timers and both reward references
            // exclude a run above, so no execution evidence is discarded by this cleanup.
            database.execSQL("DELETE FROM combo_obligations WHERE occurrenceId IN "
                    + "(SELECT id FROM occurrences WHERE flowRunId IN (SELECT id FROM _clean_flow_candidates))");
            database.execSQL("DELETE FROM occurrence_steps WHERE occurrenceId IN "
                    + "(SELECT id FROM occurrences WHERE flowRunId IN (SELECT id FROM _clean_flow_candidates))");
            database.execSQL("DELETE FROM flow_run_resources WHERE runId IN "
                    + "(SELECT id FROM _clean_flow_candidates)");
            database.execSQL("DELETE FROM flow_run_steps WHERE runId IN "
                    + "(SELECT id FROM _clean_flow_candidates)");
            database.execSQL("DELETE FROM occurrences WHERE flowRunId IN "
                    + "(SELECT id FROM _clean_flow_candidates)");
            database.execSQL("DELETE FROM step_flow_runs WHERE id IN "
                    + "(SELECT id FROM _clean_flow_candidates)");
            database.execSQL("DROP TABLE _clean_flow_candidates");

            database.execSQL("UPDATE step_flow_runs SET state=CASE "
                    + "WHEN EXISTS (SELECT 1 FROM occurrences occurrence WHERE "
                    + "occurrence.flowRunId=step_flow_runs.id AND occurrence.state='OPEN') "
                    + "THEN 'OFFERED' WHEN readyAtEpochMillis IS NOT NULL THEN 'WAITING_TIME' "
                    + "ELSE 'WAITING_RESOURCE' END WHERE state='PENDING_START'");
            database.execSQL("UPDATE occurrences SET kind='FLOW_STEP', "
                    + "sourceKey='flow-step:' || flowRunId || ':' || flowSheetSequence "
                    + "WHERE kind='FLOW_SHEET'");
            rebuildOccurrenceGraphForExecutionNames(database);
            rebuildFlowRunGraphForExecutionNames(database);
        }
    };

    private static void rebuildOccurrenceGraphForExecutionNames(
            SupportSQLiteDatabase database) {
        database.execSQL("CREATE TEMP TABLE _m23_occurrences AS SELECT * FROM occurrences");
        database.execSQL("CREATE TEMP TABLE _m23_occurrence_steps AS "
                + "SELECT * FROM occurrence_steps");
        database.execSQL("CREATE TEMP TABLE _m23_reward_bookings AS "
                + "SELECT * FROM reward_bookings");
        database.execSQL("CREATE TEMP TABLE _m23_reward_assignments AS "
                + "SELECT * FROM reward_assignments");
        database.execSQL("CREATE TEMP TABLE _m23_repetition_results AS "
                + "SELECT * FROM repetition_results");
        database.execSQL("CREATE TEMP TABLE _m23_timer_sessions AS SELECT * FROM timer_sessions");
        database.execSQL("CREATE TEMP TABLE _m23_combo_obligations AS "
                + "SELECT * FROM combo_obligations");

        database.execSQL("DROP TABLE reward_assignments");
        database.execSQL("DROP TABLE reward_bookings");
        database.execSQL("DROP TABLE repetition_results");
        database.execSQL("DROP TABLE timer_sessions");
        database.execSQL("DROP TABLE combo_obligations");
        database.execSQL("DROP TABLE occurrence_steps");
        database.execSQL("DROP TABLE occurrences");

        database.execSQL("CREATE TABLE occurrences (id TEXT NOT NULL, taskId TEXT NOT NULL, "
                + "scheduledOn TEXT NOT NULL, state TEXT NOT NULL, sortOrder INTEGER NOT NULL, "
                + "completedOn TEXT, slot TEXT NOT NULL, kind TEXT NOT NULL DEFAULT 'SCHEDULED', "
                + "sourceKey TEXT NOT NULL DEFAULT '', flowRunId TEXT, "
                + "flowExecutionSequence INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(id), "
                + "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION "
                + "ON DELETE CASCADE)");
        database.execSQL("INSERT INTO occurrences(id,taskId,scheduledOn,state,sortOrder,"
                + "completedOn,slot,kind,sourceKey,flowRunId,flowExecutionSequence) "
                + "SELECT id,taskId,scheduledOn,state,sortOrder,completedOn,slot,kind,sourceKey,"
                + "flowRunId,flowSheetSequence FROM _m23_occurrences");
        database.execSQL("CREATE INDEX index_occurrences_taskId ON occurrences(taskId)");
        database.execSQL("CREATE INDEX index_occurrences_state_completedOn "
                + "ON occurrences(state,completedOn)");
        database.execSQL("CREATE UNIQUE INDEX index_occurrences_sourceKey "
                + "ON occurrences(sourceKey)");
        database.execSQL("CREATE INDEX index_occurrences_flowRunId ON occurrences(flowRunId)");

        database.execSQL("CREATE TABLE occurrence_steps (id TEXT NOT NULL, "
                + "occurrenceId TEXT NOT NULL, position INTEGER NOT NULL, text TEXT NOT NULL, "
                + "done INTEGER NOT NULL, amountKind TEXT NOT NULL, plannedSets INTEGER, "
                + "plannedReps INTEGER, plannedDurationSeconds INTEGER, "
                + "restTimerMode TEXT NOT NULL DEFAULT 'INHERIT', restTimerSeconds INTEGER, "
                + "plannedLoadMode TEXT NOT NULL DEFAULT 'UNSPECIFIED', "
                + "plannedLoadUnit TEXT NOT NULL DEFAULT 'NONE', "
                + "plannedLoadMilli INTEGER, targetRir INTEGER NOT NULL DEFAULT 2, "
                + "note TEXT NOT NULL, "
                + "actualRepetitions TEXT NOT NULL, sourceTemplateId TEXT, "
                + "comboOwnerId TEXT NOT NULL, originOccurrenceId TEXT, "
                + "carryForwardReason TEXT NOT NULL, PRIMARY KEY(id), "
                + "FOREIGN KEY(occurrenceId) REFERENCES occurrences(id) ON UPDATE NO ACTION "
                + "ON DELETE CASCADE)");
        database.execSQL("INSERT INTO occurrence_steps(id,occurrenceId,position,text,done,"
                + "amountKind,plannedSets,plannedReps,plannedDurationSeconds,restTimerMode,"
                + "restTimerSeconds,plannedLoadMode,plannedLoadUnit,plannedLoadMilli,targetRir,"
                + "note,actualRepetitions,sourceTemplateId,comboOwnerId,originOccurrenceId,"
                + "carryForwardReason) SELECT id,occurrenceId,position,COALESCE(text,''),done,"
                + "COALESCE(amountKind,'NONE'),plannedSets,plannedReps,plannedDurationSeconds,"
                + "COALESCE(restTimerMode,'INHERIT'),restTimerSeconds,"
                + "COALESCE(plannedLoadMode,'UNSPECIFIED'),"
                + "COALESCE(plannedLoadUnit,'NONE'),plannedLoadMilli,COALESCE(targetRir,2),"
                + "COALESCE(note,''),COALESCE(actualRepetitions,''),sourceTemplateId,"
                + "COALESCE(comboOwnerId,'step:' || id),originOccurrenceId,"
                + "COALESCE(carryForwardReason,'NONE') FROM _m23_occurrence_steps");
        database.execSQL("CREATE INDEX index_occurrence_steps_occurrenceId "
                + "ON occurrence_steps(occurrenceId)");

        database.execSQL("CREATE TABLE reward_bookings (id TEXT NOT NULL, "
                + "transactionId TEXT NOT NULL, occurrenceId TEXT NOT NULL, "
                + "occurrenceStepId TEXT, ownerId TEXT NOT NULL, kind TEXT NOT NULL, "
                + "target TEXT NOT NULL, xpDelta INTEGER NOT NULL, "
                + "comboPointDelta INTEGER NOT NULL, bookedOn TEXT NOT NULL, "
                + "reversesBookingId TEXT, plannedXp INTEGER, PRIMARY KEY(id), "
                + "FOREIGN KEY(occurrenceId) REFERENCES occurrences(id) ON UPDATE NO ACTION "
                + "ON DELETE CASCADE, FOREIGN KEY(occurrenceStepId) REFERENCES "
                + "occurrence_steps(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("INSERT INTO reward_bookings(id,transactionId,occurrenceId,"
                + "occurrenceStepId,ownerId,kind,target,xpDelta,comboPointDelta,bookedOn,"
                + "reversesBookingId,plannedXp) SELECT id,transactionId,occurrenceId,"
                + "occurrenceStepId,ownerId,kind,target,xpDelta,comboPointDelta,bookedOn,"
                + "reversesBookingId,plannedXp FROM _m23_reward_bookings");
        database.execSQL("CREATE INDEX index_reward_bookings_transactionId "
                + "ON reward_bookings(transactionId)");
        database.execSQL("CREATE INDEX index_reward_bookings_occurrenceId "
                + "ON reward_bookings(occurrenceId)");
        database.execSQL("CREATE INDEX index_reward_bookings_occurrenceStepId "
                + "ON reward_bookings(occurrenceStepId)");
        database.execSQL("CREATE INDEX index_reward_bookings_ownerId "
                + "ON reward_bookings(ownerId)");
        database.execSQL("CREATE UNIQUE INDEX index_reward_bookings_reversesBookingId "
                + "ON reward_bookings(reversesBookingId)");

        database.execSQL("CREATE TABLE reward_assignments (bookingId TEXT NOT NULL, "
                + "occurrenceId TEXT NOT NULL, PRIMARY KEY(bookingId), "
                + "FOREIGN KEY(bookingId) REFERENCES reward_bookings(id) ON UPDATE NO ACTION "
                + "ON DELETE CASCADE, FOREIGN KEY(occurrenceId) REFERENCES occurrences(id) "
                + "ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("INSERT INTO reward_assignments(bookingId,occurrenceId) "
                + "SELECT bookingId,occurrenceId FROM _m23_reward_assignments");
        database.execSQL("CREATE INDEX index_reward_assignments_occurrenceId "
                + "ON reward_assignments(occurrenceId)");

        database.execSQL("CREATE TABLE repetition_results (stepId TEXT NOT NULL, "
                + "slotIndex INTEGER NOT NULL, actualRepetitions INTEGER NOT NULL, "
                + "loadMode TEXT NOT NULL DEFAULT 'UNSPECIFIED', "
                + "loadUnit TEXT NOT NULL DEFAULT 'NONE', loadMilli INTEGER, "
                + "rir INTEGER, source TEXT NOT NULL DEFAULT 'LEGACY', "
                + "safetyFlag TEXT NOT NULL DEFAULT 'NONE', "
                + "PRIMARY KEY(stepId,slotIndex), FOREIGN KEY(stepId) REFERENCES "
                + "occurrence_steps(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("INSERT INTO repetition_results(stepId,slotIndex,actualRepetitions,"
                + "loadMode,loadUnit,loadMilli,rir,source,safetyFlag) SELECT stepId,slotIndex,"
                + "actualRepetitions,COALESCE(loadMode,'UNSPECIFIED'),"
                + "COALESCE(loadUnit,'NONE'),loadMilli,rir,COALESCE(source,'LEGACY'),"
                + "COALESCE(safetyFlag,'NONE') "
                + "FROM _m23_repetition_results");
        database.execSQL("CREATE INDEX index_repetition_results_stepId "
                + "ON repetition_results(stepId)");

        database.execSQL("CREATE TABLE timer_sessions (id TEXT NOT NULL, stepId TEXT NOT NULL, "
                + "title TEXT NOT NULL, kind TEXT NOT NULL, state TEXT NOT NULL, "
                + "totalSeconds INTEGER NOT NULL, remainingMillis INTEGER NOT NULL, "
                + "targetElapsedRealtime INTEGER NOT NULL, targetEpochMillis INTEGER NOT NULL, "
                + "notificationId INTEGER NOT NULL, completionObserved INTEGER NOT NULL, "
                + "PRIMARY KEY(id), FOREIGN KEY(stepId) REFERENCES occurrence_steps(id) "
                + "ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("INSERT INTO timer_sessions(id,stepId,title,kind,state,totalSeconds,"
                + "remainingMillis,targetElapsedRealtime,targetEpochMillis,notificationId,"
                + "completionObserved) SELECT id,stepId,title,kind,state,totalSeconds,"
                + "remainingMillis,targetElapsedRealtime,targetEpochMillis,notificationId,"
                + "completionObserved FROM _m23_timer_sessions");
        database.execSQL("CREATE INDEX index_timer_sessions_stepId ON timer_sessions(stepId)");

        database.execSQL("CREATE TABLE combo_obligations (id TEXT NOT NULL, "
                + "ownerId TEXT NOT NULL, taskId TEXT NOT NULL, kind TEXT NOT NULL, "
                + "slot TEXT NOT NULL, scheduledOn TEXT NOT NULL, occurrenceId TEXT NOT NULL, "
                + "state TEXT NOT NULL, resolvedOn TEXT, PRIMARY KEY(id), "
                + "FOREIGN KEY(taskId) REFERENCES tasks(id) ON UPDATE NO ACTION ON DELETE CASCADE, "
                + "FOREIGN KEY(occurrenceId) REFERENCES occurrences(id) ON UPDATE NO ACTION "
                + "ON DELETE CASCADE)");
        database.execSQL("INSERT INTO combo_obligations(id,ownerId,taskId,kind,slot,scheduledOn,"
                + "occurrenceId,state,resolvedOn) SELECT id,ownerId,taskId,kind,slot,scheduledOn,"
                + "occurrenceId,state,resolvedOn FROM _m23_combo_obligations");
        database.execSQL("CREATE INDEX index_combo_obligations_taskId "
                + "ON combo_obligations(taskId)");
        database.execSQL("CREATE INDEX index_combo_obligations_occurrenceId "
                + "ON combo_obligations(occurrenceId)");
        database.execSQL("CREATE INDEX index_combo_obligations_ownerId_state_scheduledOn "
                + "ON combo_obligations(ownerId,state,scheduledOn)");

        database.execSQL("DROP TABLE _m23_combo_obligations");
        database.execSQL("DROP TABLE _m23_timer_sessions");
        database.execSQL("DROP TABLE _m23_repetition_results");
        database.execSQL("DROP TABLE _m23_reward_assignments");
        database.execSQL("DROP TABLE _m23_reward_bookings");
        database.execSQL("DROP TABLE _m23_occurrence_steps");
        database.execSQL("DROP TABLE _m23_occurrences");
    }

    private static void rebuildFlowRunGraphForExecutionNames(SupportSQLiteDatabase database) {
        database.execSQL("CREATE TEMP TABLE _m23_step_flow_runs AS SELECT * FROM step_flow_runs");
        database.execSQL("CREATE TEMP TABLE _m23_flow_run_steps AS SELECT * FROM flow_run_steps");
        database.execSQL("CREATE TEMP TABLE _m23_flow_run_resources AS "
                + "SELECT * FROM flow_run_resources");
        database.execSQL("DROP TABLE flow_run_steps");
        database.execSQL("DROP TABLE flow_run_resources");
        database.execSQL("DROP TABLE step_flow_runs");

        database.execSQL("CREATE TABLE step_flow_runs (id TEXT NOT NULL, taskId TEXT NOT NULL, "
                + "seedStepId TEXT NOT NULL, sourceKey TEXT NOT NULL, scheduledOn TEXT NOT NULL, "
                + "slot TEXT NOT NULL, state TEXT NOT NULL, currentPosition INTEGER NOT NULL, "
                + "readyAtEpochMillis INTEGER, currentExecutionOccurrenceId TEXT, "
                + "queueOrder INTEGER NOT NULL, nextExecutionSequence INTEGER NOT NULL, "
                + "createdAtEpochMillis INTEGER NOT NULL, updatedAtEpochMillis INTEGER NOT NULL, "
                + "PRIMARY KEY(id), FOREIGN KEY(taskId) REFERENCES tasks(id) "
                + "ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("INSERT INTO step_flow_runs(id,taskId,seedStepId,sourceKey,scheduledOn,"
                + "slot,state,currentPosition,readyAtEpochMillis,currentExecutionOccurrenceId,"
                + "queueOrder,nextExecutionSequence,createdAtEpochMillis,updatedAtEpochMillis) "
                + "SELECT id,taskId,seedStepId,sourceKey,scheduledOn,slot,state,currentPosition,"
                + "readyAtEpochMillis,currentSheetOccurrenceId,queueOrder,nextSheetSequence,"
                + "createdAtEpochMillis,updatedAtEpochMillis FROM _m23_step_flow_runs");
        database.execSQL("CREATE INDEX index_step_flow_runs_taskId ON step_flow_runs(taskId)");
        database.execSQL("CREATE INDEX index_step_flow_runs_seedStepId "
                + "ON step_flow_runs(seedStepId)");
        database.execSQL("CREATE UNIQUE INDEX index_step_flow_runs_sourceKey "
                + "ON step_flow_runs(sourceKey)");
        database.execSQL("CREATE INDEX index_step_flow_runs_state_readyAtEpochMillis "
                + "ON step_flow_runs(state,readyAtEpochMillis)");
        database.execSQL("CREATE INDEX index_step_flow_runs_state_queueOrder_createdAtEpochMillis "
                + "ON step_flow_runs(state,queueOrder,createdAtEpochMillis)");

        database.execSQL("CREATE TABLE flow_run_steps (id TEXT NOT NULL, runId TEXT NOT NULL, "
                + "position INTEGER NOT NULL, sourceTemplateId TEXT NOT NULL, text TEXT NOT NULL, "
                + "amountKind TEXT NOT NULL, plannedSets INTEGER, plannedReps INTEGER, "
                + "plannedDurationSeconds INTEGER, restTimerMode TEXT NOT NULL, "
                + "restTimerSeconds INTEGER, plannedLoadMode TEXT NOT NULL, "
                + "plannedLoadUnit TEXT NOT NULL, plannedLoadMilli INTEGER, "
                + "targetRir INTEGER NOT NULL, note TEXT NOT NULL, delayMode TEXT, "
                + "defaultDelayMillis INTEGER, lastUsedDelayMillis INTEGER, "
                + "chosenDelayMillis INTEGER, PRIMARY KEY(id), FOREIGN KEY(runId) REFERENCES "
                + "step_flow_runs(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("INSERT INTO flow_run_steps(id,runId,position,sourceTemplateId,text,"
                + "amountKind,plannedSets,plannedReps,plannedDurationSeconds,restTimerMode,"
                + "restTimerSeconds,plannedLoadMode,plannedLoadUnit,plannedLoadMilli,targetRir,"
                + "note,delayMode,defaultDelayMillis,lastUsedDelayMillis,chosenDelayMillis) "
                + "SELECT id,runId,position,sourceTemplateId,text,amountKind,plannedSets,"
                + "plannedReps,plannedDurationSeconds,restTimerMode,restTimerSeconds,"
                + "plannedLoadMode,plannedLoadUnit,plannedLoadMilli,targetRir,note,delayMode,"
                + "defaultDelayMillis,lastUsedDelayMillis,chosenDelayMillis "
                + "FROM _m23_flow_run_steps");
        database.execSQL("CREATE INDEX index_flow_run_steps_runId ON flow_run_steps(runId)");
        database.execSQL("CREATE UNIQUE INDEX index_flow_run_steps_runId_position "
                + "ON flow_run_steps(runId,position)");
        database.execSQL("CREATE INDEX index_flow_run_steps_sourceTemplateId "
                + "ON flow_run_steps(sourceTemplateId)");

        database.execSQL("CREATE TABLE flow_run_resources (id TEXT NOT NULL, "
                + "runId TEXT NOT NULL, sourceLeaseId TEXT NOT NULL, resourceId TEXT NOT NULL, "
                + "resourceName TEXT NOT NULL, capacityAtCreation INTEGER NOT NULL, "
                + "units INTEGER NOT NULL, acquirePosition INTEGER NOT NULL, "
                + "releasePosition INTEGER NOT NULL, state TEXT NOT NULL, "
                + "reservedAtEpochMillis INTEGER, activatedAtEpochMillis INTEGER, "
                + "releasedAtEpochMillis INTEGER, PRIMARY KEY(id), FOREIGN KEY(runId) REFERENCES "
                + "step_flow_runs(id) ON UPDATE NO ACTION ON DELETE CASCADE)");
        database.execSQL("INSERT INTO flow_run_resources(id,runId,sourceLeaseId,resourceId,"
                + "resourceName,capacityAtCreation,units,acquirePosition,releasePosition,state,"
                + "reservedAtEpochMillis,activatedAtEpochMillis,releasedAtEpochMillis) "
                + "SELECT id,runId,sourceLeaseId,resourceId,resourceName,capacityAtCreation,units,"
                + "acquirePosition,releasePosition,state,reservedAtEpochMillis,"
                + "activatedAtEpochMillis,releasedAtEpochMillis FROM _m23_flow_run_resources");
        database.execSQL("CREATE INDEX index_flow_run_resources_runId "
                + "ON flow_run_resources(runId)");
        database.execSQL("CREATE INDEX index_flow_run_resources_resourceId_state "
                + "ON flow_run_resources(resourceId,state)");
        database.execSQL("CREATE INDEX index_flow_run_resources_runId_acquirePosition "
                + "ON flow_run_resources(runId,acquirePosition)");

        database.execSQL("DROP TABLE _m23_flow_run_resources");
        database.execSQL("DROP TABLE _m23_flow_run_steps");
        database.execSQL("DROP TABLE _m23_step_flow_runs");
    }

    /**
     * Repairs flow snapshots whose version-23 rebuild copied appended columns by position.
     *
     * <p>The organic version-22 order ended in
     * {@code note,delayMode,defaultDelayMillis,lastUsedDelayMillis,chosenDelayMillis,
     * plannedLoadMode,plannedLoadUnit,plannedLoadMilli,targetRir}. The broken rebuild interpreted
     * those values as {@code plannedLoadMode,plannedLoadUnit,plannedLoadMilli,targetRir,note,
     * delayMode,defaultDelayMillis,lastUsedDelayMillis,chosenDelayMillis}. The temporary table
     * below names the inverse mapping explicitly. Its predicate combines mutually exclusive
     * delay-mode and load-mode/unit domains so valid version-23 rows remain untouched.
     */
    public static final Migration MIGRATION_23_24 = new Migration(23, 24) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TEMP TABLE _m24_corrupt_flow_run_steps AS SELECT id,"
                    + "delayMode AS restoredPlannedLoadMode,"
                    + "CAST(defaultDelayMillis AS TEXT) AS restoredPlannedLoadUnit,"
                    + "lastUsedDelayMillis AS restoredPlannedLoadMilli,"
                    + "chosenDelayMillis AS restoredTargetRir,"
                    + "plannedLoadMode AS restoredNote,"
                    + "plannedLoadUnit AS restoredDelayMode,"
                    + "plannedLoadMilli AS restoredDefaultDelayMillis,"
                    + "targetRir AS restoredLastUsedDelayMillis,"
                    + "CAST(note AS INTEGER) AS restoredChosenDelayMillis "
                    + "FROM flow_run_steps WHERE plannedLoadUnit IN ('FIXED','REMEMBER_LAST') "
                    + "AND delayMode IN ('UNSPECIFIED','EXTERNAL','BODYWEIGHT','BODYWEIGHT_PLUS',"
                    + "'ASSISTED_BODYWEIGHT') AND typeof(defaultDelayMillis)='text' "
                    + "AND CAST(defaultDelayMillis AS TEXT) IN ('NONE','KG','LB') "
                    + "AND typeof(note)='text' "
                    + "AND CAST(CAST(note AS INTEGER) AS TEXT)=note");
            database.execSQL("UPDATE flow_run_steps SET "
                    + "plannedLoadMode=(SELECT restoredPlannedLoadMode FROM "
                    + "_m24_corrupt_flow_run_steps WHERE id=flow_run_steps.id),"
                    + "plannedLoadUnit=(SELECT restoredPlannedLoadUnit FROM "
                    + "_m24_corrupt_flow_run_steps WHERE id=flow_run_steps.id),"
                    + "plannedLoadMilli=(SELECT restoredPlannedLoadMilli FROM "
                    + "_m24_corrupt_flow_run_steps WHERE id=flow_run_steps.id),"
                    + "targetRir=(SELECT restoredTargetRir FROM _m24_corrupt_flow_run_steps "
                    + "WHERE id=flow_run_steps.id),"
                    + "note=(SELECT restoredNote FROM _m24_corrupt_flow_run_steps "
                    + "WHERE id=flow_run_steps.id),"
                    + "delayMode=(SELECT restoredDelayMode FROM _m24_corrupt_flow_run_steps "
                    + "WHERE id=flow_run_steps.id),"
                    + "defaultDelayMillis=(SELECT restoredDefaultDelayMillis FROM "
                    + "_m24_corrupt_flow_run_steps WHERE id=flow_run_steps.id),"
                    + "lastUsedDelayMillis=(SELECT restoredLastUsedDelayMillis FROM "
                    + "_m24_corrupt_flow_run_steps WHERE id=flow_run_steps.id),"
                    + "chosenDelayMillis=(SELECT restoredChosenDelayMillis FROM "
                    + "_m24_corrupt_flow_run_steps WHERE id=flow_run_steps.id) "
                    + "WHERE id IN (SELECT id FROM _m24_corrupt_flow_run_steps)");
            database.execSQL("DROP TABLE _m24_corrupt_flow_run_steps");
        }
    };

    /** Complete historical graph for migration fixtures and archive tests. */
    public static Migration[] all() {
        return from(1);
    }

    /** Contiguous migration path from {@code version} to the current Room schema. */
    public static Migration[] from(int version) {
        Migration[] migrations = {MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4,
                MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
                MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12,
                MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16,
                MIGRATION_16_17, MIGRATION_17_18, MIGRATION_18_19, MIGRATION_19_20,
                MIGRATION_20_21, MIGRATION_21_22, MIGRATION_22_23, MIGRATION_23_24,
                new FlowGraphMigration25(), new Migration(25, 26) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("CREATE TABLE IF NOT EXISTS today_placements (kind TEXT NOT NULL, "
                                + "id TEXT NOT NULL, displayOn TEXT NOT NULL, slot TEXT NOT NULL, "
                                + "position INTEGER NOT NULL, PRIMARY KEY(kind,id))");
                    }
                }, new Migration(26, 27) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        OrphanFlowRecovery.createArchive(database);
                    }
                }, new RemoveTrainingMigration28(), new Migration(28, 29) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("CREATE TABLE IF NOT EXISTS agent_messages ("
                                + "id TEXT NOT NULL, sequence INTEGER NOT NULL, role TEXT NOT NULL, "
                                + "body TEXT NOT NULL, createdAtEpochMillis INTEGER NOT NULL, "
                                + "PRIMARY KEY(id))");
                        database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS "
                                + "index_agent_messages_sequence ON agent_messages(sequence)");
                        database.execSQL("CREATE TABLE IF NOT EXISTS agent_proposals ("
                                + "id TEXT NOT NULL, sourceMessageId TEXT NOT NULL, "
                                + "status TEXT NOT NULL, payloadJson TEXT NOT NULL, "
                                + "createdAtEpochMillis INTEGER NOT NULL, "
                                + "resolvedAtEpochMillis INTEGER NOT NULL, PRIMARY KEY(id))");
                        database.execSQL("CREATE INDEX IF NOT EXISTS "
                                + "index_agent_proposals_sourceMessageId "
                                + "ON agent_proposals(sourceMessageId)");
                    }
                }, new Migration(29, 30) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("CREATE TABLE IF NOT EXISTS today_hidden_items ("
                                + "kind TEXT NOT NULL, id TEXT NOT NULL, hiddenOn TEXT NOT NULL, "
                                + "PRIMARY KEY(kind,id))");
                    }
                }, new Migration(30, 31) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        // The occurrence state column also stores the new day-end state.
                    }
                }, new Migration(31, 32) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("CREATE TABLE task_write_receipts (scope TEXT NOT NULL, "
                                + "requestId TEXT NOT NULL, createdIds TEXT NOT NULL, PRIMARY KEY(scope,requestId))");
                    }
                }, new Migration(32, 33) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("CREATE INDEX index_occurrences_taskId_slot_scheduledOn "
                                + "ON occurrences(taskId,slot,scheduledOn)");
                    }
                }, new Migration(33, 34) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("ALTER TABLE tasks ADD COLUMN priority TEXT NOT NULL DEFAULT 'NORMAL'");
                    }
                }, new Migration(34, 35) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("CREATE TABLE task_resumptions (kind TEXT NOT NULL, ownerId TEXT NOT NULL, "
                                + "stepId TEXT NOT NULL, resumeOn TEXT NOT NULL, PRIMARY KEY(kind,ownerId,stepId))");
                    }
                }, new Migration(35, 36) {
                    @Override public void migrate(SupportSQLiteDatabase database) {
                        database.execSQL("DROP INDEX index_combo_obligations_ownerId_state_scheduledOn");
                        database.execSQL("CREATE INDEX index_combo_obligations_state_ownerId_slot_occurrenceId_resolvedOn "
                                + "ON combo_obligations(state,ownerId,slot,occurrenceId,resolvedOn)");
                    }
                }};
        if (version < 1 || version > DatabaseContract.VERSION)
            throw new IllegalArgumentException("Unsupported database version: " + version);
        Migration[] result = new Migration[DatabaseContract.VERSION - version];
        System.arraycopy(migrations, version - 1, result, 0, result.length);
        return result;
    }

    private static List<Integer> parseLegacyRepetitions(String stepId, String stored) {
        List<Integer> values = new ArrayList<>();
        try {
            for (String part : stored.split(",", -1)) {
                if (part.trim().isEmpty()) throw new NumberFormatException("empty slot");
                int value = Integer.parseInt(part.trim());
                if (value < 0) throw new NumberFormatException("negative slot");
                values.add(value);
            }
            return values;
        } catch (NumberFormatException invalid) {
            // Keep the raw transitional column untouched for recovery and make the loss of a
            // structured projection observable without preventing the rest of the DB upgrade.
            Log.e("DatabaseMigrations", "Skipped malformed repetition progress for step "
                    + stepId + ": " + stored, invalid);
            return null;
        }
    }

    private DatabaseMigrations() { }
}
