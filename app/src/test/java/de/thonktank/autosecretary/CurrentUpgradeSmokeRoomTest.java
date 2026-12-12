package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import de.thonktank.autosecretary.data.local.RewardLedgerMigration;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger;
import de.thonktank.autosecretary.timer.AndroidTimerClock;
import de.thonktank.autosecretary.timer.AndroidTimerScheduler;
import de.thonktank.autosecretary.timer.RoomTimerSessionStore;
import de.thonktank.autosecretary.timer.TimerManager;
import de.thonktank.autosecretary.timer.TimerNotificationPublisher;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Current-smoke data must survive actual startup use cases, not just SQL insertion. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class CurrentUpgradeSmokeRoomTest {
    @Test public void seededCurrentStateSurvivesMaterializationProjectionAndReopening() throws Exception {
        verifyOn(LocalDate.of(2026, 9, 12));
    }

    @Test public void calendarBindingAlsoPreservesStateOnALaterDay() throws Exception {
        verifyOn(LocalDate.of(2031, 6, 18));
    }

    private void verifyOn(LocalDate day) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "current-smoke-" + java.util.UUID.randomUUID();
        JSONObject fixture = readFixture(DatabaseContract.VERSION, day);
        try {
            for (int pass = 0; pass < 3; pass++) {
                AppDatabase database = Room.databaseBuilder(context, AppDatabase.class, name)
                        .allowMainThreadQueries().setQueryExecutor(Runnable::run)
                        .setTransactionExecutor(Runnable::run).build();
                try {
                    var sql = database.getOpenHelper().getWritableDatabase();
                    assertEquals(fixture.getInt("databaseVersion"), sql.getVersion());
                    if (pass == 0) {
                        database.runInTransaction(() -> seedFixture(sql, fixture));
                    }
                    LocalDate currentDay = pass < 2 ? day : day.plusDays(1);
                    Clock clock = new Clock() {
                        public LocalDate today() { return currentDay; }
                        public LocalTime time() { return LocalTime.NOON; }
                    };
                    var useCases = new ApplicationUseCaseComposition(database, clock,
                            () -> currentDay.atTime(LocalTime.NOON).toInstant(ZoneOffset.UTC).toEpochMilli(),
                            () -> java.util.UUID.randomUUID().toString(), ComboPolicySource.defaults());
                    new TimerManager(new RoomTimerSessionStore(database), new AndroidTimerScheduler(context),
                            new TimerNotificationPublisher(context), new AndroidTimerClock(), Runnable::run,
                            new AndroidAppLogger()).reconcile();
                    useCases.today.materializeDue.execute();
                    boolean activated = useCases.flows.runtime.activateReady();
                    var queue = TodayQueue.visible(useCases.today.loadDashboard.execute(clock.today()), clock.today());
                    if (pass == 2) {
                        assertTrue(activated);
                        var deferred = queue.stream().filter(entry -> entry.id.equals("upgrade-deferred"))
                                .findFirst().orElseThrow();
                        assertEquals("upgrade-deferred-step", deferred.task.steps.get(0).id);
                        assertFalse(useCases.flows.runtime.activateReady());
                        assertTrue(useCases.today.complete.execute(deferred.id).xp > 0);
                        assertEquals(0, useCases.today.complete.execute(deferred.id).xp);
                        continue;
                    }
                    assertFalse(activated);
                    assertEquals(1, queue.size());
                    assertEquals("current-smoke-open", queue.get(0).id);
                    assertEquals(TaskSlot.MIDDAY, queue.get(0).slot);
                    JSONArray expected = fixture.getJSONArray("expectedTarget");
                    for (int i = 0; i < expected.length(); i++) {
                        JSONObject entry = expected.getJSONObject(i);
                        JSONObject where = entry.getJSONObject("where");
                        List<String> conditions = new ArrayList<>();
                        List<Object> bindings = new ArrayList<>();
                        for (String column : keys(where)) {
                            conditions.add(column + "=?");
                            bindings.add(where.get(column));
                        }
                        try (var row = sql.query("SELECT * FROM " + entry.getString("table")
                                + " WHERE " + String.join(" AND ", conditions), bindings.toArray())) {
                            if (entry.optBoolean("absent")) {
                                assertFalse(row.moveToFirst());
                                continue;
                            }
                            assertTrue(row.moveToFirst());
                            JSONObject values = entry.getJSONObject("values");
                            for (String column : keys(values)) {
                                assertEquals(entry.getString("table") + ":" + column,
                                        values.isNull(column) ? null : values.get(column).toString(),
                                        row.getString(row.getColumnIndexOrThrow(column)));
                            }
                            assertFalse(row.moveToNext());
                        }
                    }
                    try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
                } finally { database.close(); }
            }
        } finally { context.deleteDatabase(name); }
    }

    @Test public void actualRoomMigrationPreservesTransferredRowsAndTheirLifetime() throws Exception {
        verifyMigration(false);
    }

    @Test public void actualRoomMigrationPreservesAnAlreadyMissingOriginalWithoutInventingEvidence() throws Exception {
        verifyMigration(true);
    }

    private void verifyMigration(boolean damaged) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "reward-migration-" + java.util.UUID.randomUUID();
        JSONObject fixture = readFixture(36, LocalDate.of(2026, 9, 12));
        try {
            try (SupportSQLiteOpenHelper old = source36(context, name, fixture)) {
                SupportSQLiteDatabase sql = old.getWritableDatabase();
                if (damaged) {
                    sql.execSQL("DELETE FROM tasks WHERE id='upgrade-reward-source-task'");
                    assertEquals(0, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-original'"));
                    assertEquals(1, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-reversal'"));
                }
                assertEquals(36, sql.getVersion());
            }
            AppDatabase migrated = openMigrated(context, name);
            try {
                SupportSQLiteDatabase sql = migrated.getOpenHelper().getWritableDatabase();
                assertEquals(DatabaseContract.VERSION, sql.getVersion());
                assertEquals(0, count(sql, "SELECT COUNT(*) FROM sqlite_master WHERE name='reward_assignments'"));
                JSONArray expected = fixture.getJSONArray("expectedTarget");
                for (int i = 0; i < expected.length(); i++) {
                    JSONObject entry = expected.getJSONObject(i);
                    if (!entry.getString("table").equals("reward_bookings")) continue;
                    String id = entry.getJSONObject("where").getString("id");
                    if (damaged && id.equals("upgrade-transferred-original")) {
                        assertEquals(0, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-original'"));
                        continue;
                    }
                    JSONObject values = entry.getJSONObject("values");
                    try (var row = sql.query("SELECT * FROM reward_bookings WHERE id=?", new Object[]{id})) {
                        assertTrue(row.moveToFirst());
                        for (String column : keys(values)) {
                            assertEquals(id + ":" + column, values.isNull(column) ? null : values.get(column).toString(),
                                    row.getString(row.getColumnIndexOrThrow(column)));
                        }
                        assertFalse(row.moveToNext());
                    }
                }
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
                sql.execSQL("DELETE FROM tasks WHERE id='upgrade-reward-source-task'");
                assertEquals(damaged ? 2 : 3, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE occurrenceStepId='upgrade-transferred-step'"));
            } finally { migrated.close(); }
            AppDatabase reopened = openMigrated(context, name);
            try {
                SupportSQLiteDatabase sql = reopened.getOpenHelper().getWritableDatabase();
                assertEquals(damaged ? 2 : 3, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE occurrenceStepId='upgrade-transferred-step'"));
                assertEquals(damaged ? -2 : 8, count(sql, "SELECT SUM(xpDelta) FROM reward_bookings WHERE occurrenceStepId='upgrade-transferred-step'"));
                sql.execSQL("DELETE FROM occurrences WHERE id='current-smoke-history'");
                assertEquals(0, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE occurrenceStepId='upgrade-transferred-step'"));
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
            } finally { reopened.close(); }
        } finally { context.deleteDatabase(name); }
    }

    @Test public void mismatchedEffectiveOwnerSurvivesUpgradeWithoutNormalizingThePair() throws Exception {
        verifyInconsistentHistory(true);
    }

    @Test public void mismatchedReversalStepSurvivesUpgradeWithoutNormalizingThePair() throws Exception {
        verifyInconsistentHistory(false);
    }

    private void verifyInconsistentHistory(boolean splitOwner) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "reward-migration-mismatch-" + java.util.UUID.randomUUID();
        JSONObject fixture = readFixture(36, LocalDate.of(2026, 9, 12));
        String source = "upgrade-reward-source", target = "current-smoke-history";
        String original = "upgrade-transferred-original", reversal = "upgrade-transferred-reversal";
        String owner = "step:upgrade-transferred-step";
        // Same physical fields on both sides; only the old effective owner expression changes.
        String suffix = ",b.occurrenceStepId,b.ownerId,b.kind,b.target,b.xpDelta,b.comboPointDelta,"
                + "b.bookedOn,b.reversesBookingId,b.plannedXp";
        String prefix = "SELECT b.id,b.transactionId,b.occurrenceId,";
        String oldOwner = "COALESCE(a.occurrenceId,b.occurrenceId)";
        List<List<String>> expected, stats, combos;
        List<String> sourceIds, targetIds, batchIds;
        int flowXp;
        try {
            try (SupportSQLiteOpenHelper old = source36(context, name, fixture)) {
                SupportSQLiteDatabase sql = old.getWritableDatabase();
                if (splitOwner) {
                    sql.execSQL("UPDATE reward_assignments SET occurrenceId='upgrade-reward-source' "
                            + "WHERE bookingId='upgrade-transferred-original'");
                } else {
                    sql.execSQL("UPDATE reward_bookings SET occurrenceStepId='diagnostic-history-step' "
                            + "WHERE id='upgrade-transferred-reversal'");
                }
                sql.execSQL("UPDATE occurrences SET flowRunId='smoke-flow-run' WHERE id='current-smoke-history'");
                sql.execSQL("INSERT OR REPLACE INTO stats(id,xp) VALUES(1,41)");
                sql.execSQL("INSERT OR REPLACE INTO combo_progress(ownerId,taskId,kind,points,settledThroughOn) "
                        + "VALUES('step:upgrade-transferred-step','current-smoke-task','STEP',3,'2000-01-01')");
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
                String from = " FROM reward_bookings b LEFT JOIN reward_assignments a ON a.bookingId=b.id";
                expected = rows(sql, prefix + oldOwner + suffix + from + " ORDER BY b.id");
                stats = rows(sql, "SELECT * FROM stats ORDER BY id");
                combos = rows(sql, "SELECT * FROM combo_progress ORDER BY ownerId");
                sourceIds = bookingIds(rows(sql, "SELECT b.id" + from + " WHERE " + oldOwner
                        + "='upgrade-reward-source' ORDER BY b.bookedOn,b.id"));
                targetIds = bookingIds(rows(sql, "SELECT b.id" + from + " WHERE " + oldOwner
                        + "='current-smoke-history' ORDER BY b.bookedOn,b.id"));
                batchIds = bookingIds(rows(sql, "SELECT b.id" + from + " WHERE " + oldOwner
                        + " IN ('upgrade-reward-source','current-smoke-history') ORDER BY b.bookedOn,b.id"));
                flowXp = count(sql, "SELECT COALESCE(SUM(b.xpDelta),0)" + from
                        + " JOIN occurrences o ON o.id=" + oldOwner
                        + " WHERE o.flowRunId='smoke-flow-run' AND b.ownerId='step:upgrade-transferred-step'"
                        + " AND b.target='VESSEL'");
            }
            for (int pass = 0; pass < 2; pass++) {
                AppDatabase migrated = openMigrated(context, name);
                try {
                    SupportSQLiteDatabase sql = migrated.getOpenHelper().getWritableDatabase();
                    assertEquals(DatabaseContract.VERSION, sql.getVersion());
                    assertEquals(expected, rows(sql, prefix + "b.effectiveOccurrenceId" + suffix
                            + " FROM reward_bookings b ORDER BY b.id"));
                    assertEquals(stats, rows(sql, "SELECT * FROM stats ORDER BY id"));
                    assertEquals(combos, rows(sql, "SELECT * FROM combo_progress ORDER BY ownerId"));
                    var repo = new de.thonktank.autosecretary.data.local.RoomTodayRepository(migrated);
                    assertEquals(sourceIds, repo.rewardBookings(source).stream().map(b -> b.id)
                            .collect(java.util.stream.Collectors.toList()));
                    assertEquals(targetIds, repo.rewardBookings(target).stream().map(b -> b.id)
                            .collect(java.util.stream.Collectors.toList()));
                    assertEquals(batchIds, repo.rewardBookings(List.of(source, target)).stream().map(b -> b.id)
                            .collect(java.util.stream.Collectors.toList()));
                    assertEquals(flowXp, repo.vesselXpForFlowStep("smoke-flow-run", owner));
                    assertEquals(source, repo.findRewardBooking(original).originOccurrenceId);
                    assertEquals(splitOwner ? source : target, repo.findRewardBooking(original).effectiveOccurrenceId);
                    assertEquals(target, repo.findRewardBooking(reversal).effectiveOccurrenceId);
                    assertEquals(original, repo.findRewardBooking(reversal).reversesBookingId);
                    assertEquals(splitOwner ? "upgrade-transferred-step" : "diagnostic-history-step",
                            repo.findRewardBooking(reversal).occurrenceStepId);
                    try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
                    if (pass == 1) {
                        // Deleting an actual effective owner or actual step still cascades;
                        // deleting the historical origin alone no longer does.
                        sql.execSQL("DELETE FROM occurrences WHERE id='upgrade-reward-source'");
                        assertEquals(splitOwner ? 0 : 1, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-original'"));
                        assertEquals(1, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-reversal'"));
                        sql.execSQL("DELETE FROM occurrence_steps WHERE id='upgrade-transferred-step'");
                        assertEquals(0, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-original'"));
                        assertEquals(splitOwner ? 0 : 1, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-reversal'"));
                        sql.execSQL("DELETE FROM occurrences WHERE id='current-smoke-history'");
                        assertEquals(0, count(sql, "SELECT COUNT(*) FROM reward_bookings WHERE id='upgrade-transferred-reversal'"));
                        try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
                    }
                } finally { migrated.close(); }
            }
        } finally { context.deleteDatabase(name); }
    }

    private static List<List<String>> rows(SupportSQLiteDatabase sql, String query) {
        List<List<String>> result = new ArrayList<>();
        try (var cursor = sql.query(query)) {
            while (cursor.moveToNext()) {
                List<String> row = new ArrayList<>();
                for (int i = 0; i < cursor.getColumnCount(); i++) row.add(cursor.getString(i));
                result.add(row);
            }
        }
        return result;
    }

    private static List<String> bookingIds(List<List<String>> rows) {
        return rows.stream().map(row -> row.get(0)).collect(java.util.stream.Collectors.toList());
    }

    private static AppDatabase openMigrated(Context context, String name) {
        return Room.databaseBuilder(context, AppDatabase.class, name)
                .addMigrations(RewardLedgerMigration.FROM_36_TO_37).allowMainThreadQueries().build();
    }

    private static SupportSQLiteOpenHelper source36(Context context, String name, JSONObject fixture) throws Exception {
        JSONObject schema = new JSONObject(Files.readString(Path.of("schemas/de.thonktank.autosecretary.AppDatabase/36.json")))
                .getJSONObject("database");
        return new FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name).callback(new SupportSQLiteOpenHelper.Callback(36) {
                    @Override public void onConfigure(SupportSQLiteDatabase db) {
                        db.setForeignKeyConstraintsEnabled(true);
                    }

                    @Override public void onCreate(SupportSQLiteDatabase db) {
                        try {
                            JSONArray entities = schema.getJSONArray("entities");
                            for (int i = 0; i < entities.length(); i++) {
                                JSONObject entity = entities.getJSONObject(i);
                                String table = entity.getString("tableName");
                                db.execSQL(entity.getString("createSql").replace("${TABLE_NAME}", table));
                                JSONArray indices = entity.optJSONArray("indices");
                                if (indices != null) for (int j = 0; j < indices.length(); j++)
                                    db.execSQL(indices.getJSONObject(j).getString("createSql").replace("${TABLE_NAME}", table));
                            }
                            JSONArray setup = schema.getJSONArray("setupQueries");
                            for (int i = 0; i < setup.length(); i++) db.execSQL(setup.getString(i));
                            seedFixture(db, fixture);
                        } catch (Exception error) { throw new AssertionError(error); }
                    }

                    @Override public void onUpgrade(SupportSQLiteDatabase db, int oldVersion, int newVersion) {
                        throw new AssertionError("Unexpected source schema upgrade");
                    }
                }).build());
    }

    private static int count(SupportSQLiteDatabase sql, String query) {
        try (var rows = sql.query(query)) {
            assertTrue(rows.moveToFirst());
            return rows.getInt(0);
        }
    }

    private static JSONObject readFixture(int version, LocalDate day) throws Exception {
        return new JSONObject(Files.readString(Path.of("../release/current-smoke/schema-" + version + ".json"))
                .replace("${TODAY}", day.toString())
                .replace("${TOMORROW}", day.plusDays(1).toString())
                .replace("\"${TODAY_0800_UTC_MILLIS}\"", Long.toString(morning(day)))
                .replace("\"${TOMORROW_0800_UTC_MILLIS}\"", Long.toString(morning(day.plusDays(1)))));
    }

    private static void seedFixture(SupportSQLiteDatabase sql, JSONObject fixture) {
        try {
            JSONArray seed = fixture.getJSONArray("seed");
            for (int i = 0; i < seed.length(); i++) {
                JSONObject entry = seed.getJSONObject(i);
                JSONArray rows = entry.getJSONArray("rows");
                for (int r = 0; r < rows.length(); r++) {
                    JSONObject row = rows.getJSONObject(r);
                    List<String> columns = keys(row);
                    List<Object> values = new ArrayList<>();
                    for (String column : columns) values.add(row.isNull(column) ? null : row.get(column));
                    sql.execSQL("INSERT INTO " + entry.getString("table") + "(" + String.join(",", columns)
                            + ") VALUES (" + String.join(",", Collections.nCopies(columns.size(), "?")) + ")",
                            values.toArray());
                }
            }
        } catch (Exception error) { throw new AssertionError(error); }
    }

    private static long morning(LocalDate day) {
        return day.atTime(8, 0).toInstant(ZoneOffset.UTC).toEpochMilli();
    }

    private static List<String> keys(JSONObject value) {
        List<String> keys = new ArrayList<>();
        value.keys().forEachRemaining(keys::add);
        return keys;
    }
}
