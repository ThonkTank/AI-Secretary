package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import android.content.Context;
import androidx.lifecycle.ViewModelStore;
import androidx.test.core.app.ApplicationProvider;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.SupportSQLiteOpenHelper;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import de.thonktank.autosecretary.agent.AgentJsonCodec;
import de.thonktank.autosecretary.agent.RoomAgentConversationStore;
import de.thonktank.autosecretary.data.local.DatabaseFactory;
import de.thonktank.autosecretary.data.local.RewardLedgerMigration;
import de.thonktank.autosecretary.data.local.TimerBootMigration;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.domain.model.AgentTaskOperation;
import de.thonktank.autosecretary.domain.model.AgentTaskChangeResult;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.today.TodayQueue;
import de.thonktank.autosecretary.infrastructure.AndroidAppLogger;
import de.thonktank.autosecretary.presentation.secretary.SecretaryConversation;
import de.thonktank.autosecretary.presentation.secretary.SecretaryViewModel;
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
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
        verifyOn(DatabaseContract.VERSION, LocalDate.of(2026, 9, 12));
    }

    @Test public void calendarBindingAlsoPreservesStateOnALaterDay() throws Exception {
        verifyOn(DatabaseContract.VERSION, LocalDate.of(2031, 6, 18));
    }

    @Test public void everyOlderSchemaSurvivesProductionStartupAndNextDay() throws Exception {
        for (int version = 36; version < DatabaseContract.VERSION; version++) {
            try {
                verifyOn(version, LocalDate.of(2026, 9, 12));
            } catch (AssertionError | Exception error) {
                throw new AssertionError("Upgrade from schema " + version, error);
            }
        }
    }

    private void verifyOn(int version, LocalDate day) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "current-smoke-" + java.util.UUID.randomUUID();
        JSONObject fixture = readFixture(version, day);
        assertEquals(version, fixture.getInt("databaseVersion"));
        try {
            if (version < DatabaseContract.VERSION) {
                try (var old = source(context, name, version, fixture)) {
                    assertEquals(version, old.getWritableDatabase().getVersion());
                }
            }
            for (int pass = 0; pass < 3; pass++) {
                AppDatabase database = DatabaseFactory.builder(context, name)
                        .allowMainThreadQueries().setQueryExecutor(Runnable::run)
                        .setTransactionExecutor(Runnable::run).build();
                try {
                    var sql = database.getOpenHelper().getWritableDatabase();
                    assertEquals(DatabaseContract.VERSION, sql.getVersion());
                    if (pass == 0 && version == DatabaseContract.VERSION) {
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
                            new TimerNotificationPublisher(context), new AndroidTimerClock(context), Runnable::run,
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
                        assertTrue(useCases.today.occurrences.completeOccurrence(deferred.id).xp > 0);
                        assertEquals(0, useCases.today.occurrences.completeOccurrence(deferred.id).xp);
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
                    if (version == 36 && pass == 1) verifyMigratedDelete(database, useCases, currentDay);
                    try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
                } finally { database.close(); }
            }
        } finally { context.deleteDatabase(name); }
    }

    private static void verifyMigratedDelete(AppDatabase database, ApplicationUseCaseComposition app,
                                             LocalDate day) throws Exception {
        var sql = database.getOpenHelper().getWritableDatabase();
        String systems = "SELECT COUNT(*) FROM agent_messages WHERE role='system'";
        int before = count(sql, systems);
        var store = new RoomAgentConversationStore(database, app.transactions);
        var host = new ViewModelStore();
        var worker = Executors.newSingleThreadExecutor();
        try {
            var owner = new SecretaryConversation(store, app.catalog, app.currentDay(() -> {}),
                    (history, today) -> { throw new AssertionError("Unexpected inference"); },
                    new AgentJsonCodec(), () -> java.util.UUID.randomUUID().toString(), new AndroidAppLogger(), worker);
            host.put("assistant", new SecretaryViewModel(owner));
            worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
            var pending = owner.state().getValue().pendingProposal;
            assertNotNull(pending);
            assertEquals("smoke-proposal", pending.id);
            assertEquals(1, pending.operations.size());
            var delete = pending.operations.get(0);
            assertEquals(AgentTaskOperation.Kind.DELETE, delete.kind);
            assertEquals(TaskId.of("current-smoke-task"), delete.taskId);
            var targets = List.of(delete.taskId);
            var live = app.catalog.loadAgentTaskCatalog.execute(targets).get(0);
            assertNotEquals(live.fingerprint, delete.expectedFingerprint);

            String stale = "Eine Aufgabe wurde seit dem Vorschlag geändert.";
            for (String expected : List.of(stale, "Der Vorschlag ist nicht mehr offen.")) {
                owner.confirm(pending.id);
                worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
                var state = owner.state().getValue();
                assertEquals(expected, state.error);
                assertNull(state.pendingProposal);
                assertEquals("STALE", store.proposal(pending.id).status);
                assertEquals(before + 1, count(sql, systems));
                var message = store.latestMessages(1).get(0);
                assertEquals("system", message.role);
                assertEquals(stale, message.body);
                assertEquals(message.id, state.messages.get(state.messages.size() - 1).id);
                assertNull(database.catalog().createdTaskIds("AGENT_PROPOSAL", pending.id));
                assertEquals(live.fingerprint, app.catalog.loadAgentTaskCatalog.execute(targets).get(0).fingerprint);
                assertTrue(TodayQueue.visible(app.today.loadDashboard.execute(day), day).stream()
                        .anyMatch(entry -> "current-smoke-open".equals(entry.id)));
            }
        } finally {
            host.clear();
            worker.shutdownNow();
            assertTrue(worker.awaitTermination(10, TimeUnit.SECONDS));
        }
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
                    var repo = new de.thonktank.autosecretary.data.local.RoomRewardRepository(migrated);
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

    @Test public void damagedLedgerStillSupportsUndoAndZeroHarvestAfterUpgrade() throws Exception {
        verifyLedgerActions(true, false);
    }

    @Test public void splitEffectiveHistoryStillSupportsUndoAndZeroHarvestAfterUpgrade() throws Exception {
        verifyLedgerActions(false, true);
    }

    @Test public void intactLedgerStillSupportsUndoAndPositiveHarvestAfterUpgrade() throws Exception {
        verifyLedgerActions(false, false);
    }

    private void verifyLedgerActions(boolean missingOriginal, boolean splitOwner) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "reward-migration-actions-" + java.util.UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 9, 12);
        String target = "current-smoke-history", step = "upgrade-transferred-step";
        String original = "upgrade-transferred-original", reversal = "upgrade-transferred-reversal";
        String renewed = "upgrade-transferred-renewed";
        String owner = "step:" + step, taskOwner = "task:current-smoke-task";
        boolean zeroHarvest = missingOriginal || splitOwner;
        int initialNet = zeroHarvest ? -2 : 8;
        int harvestXp = zeroHarvest ? 0 : 10;
        Clock clock = new Clock() {
            public LocalDate today() { return day; }
            public LocalTime time() { return LocalTime.NOON; }
        };
        // Compare original evidence, including nulls, against the physical source projection.
        String columns = "b.id,b.transactionId,b.occurrenceId,";
        String tail = ",b.occurrenceStepId,b.ownerId,b.kind,b.target,b.xpDelta,b.comboPointDelta,"
                + "b.bookedOn,b.reversesBookingId,b.plannedXp";
        String originals = " WHERE b.id IN ('" + original + "','" + reversal + "','" + renewed
                + "') ORDER BY b.id";
        List<List<String>> expected;
        String newReversal, newEarned;
        try {
            // A separate minimal, open routine. Do not edit the historical release sentinel.
            try (SupportSQLiteOpenHelper old = source36(context, name, ledgerActionFixture(day))) {
                SupportSQLiteDatabase sql = old.getWritableDatabase();
                if (splitOwner) {
                    sql.execSQL("UPDATE reward_assignments SET occurrenceId='upgrade-reward-source' "
                            + "WHERE bookingId='upgrade-transferred-original'");
                }
                if (missingOriginal) {
                    sql.execSQL("DELETE FROM tasks WHERE id='upgrade-reward-source-task'");
                }
                sql.execSQL("INSERT INTO stats(id,xp) VALUES(1,41)");
                sql.execSQL("INSERT INTO combo_progress(ownerId,taskId,kind,points,settledThroughOn) "
                        + "VALUES(?, 'current-smoke-task','STEP',1,?)", new Object[]{owner, day.toString()});
                sql.execSQL("INSERT INTO combo_progress(ownerId,taskId,kind,points,settledThroughOn) "
                        + "VALUES(?, 'current-smoke-task','TASK',0,?)", new Object[]{taskOwner, day.toString()});
                String from = " FROM reward_bookings b LEFT JOIN reward_assignments a ON a.bookingId=b.id";
                String effective = "COALESCE(a.occurrenceId,b.occurrenceId)";
                expected = rows(sql, "SELECT " + columns + effective + tail + from + originals);
                assertEquals(missingOriginal ? 2 : 3, expected.size());
                assertEquals(initialNet, count(sql, "SELECT SUM(b.xpDelta)" + from
                        + " WHERE " + effective + "='" + target + "'"));
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
            }
            String evidence = "SELECT " + columns + "b.effectiveOccurrenceId" + tail
                    + " FROM reward_bookings b" + originals;
            AppDatabase migrated = openMigrated(context, name);
            try {
                var sql = migrated.getOpenHelper().getWritableDatabase();
                var repo = new de.thonktank.autosecretary.data.local.RoomRewardRepository(migrated);
                var executions = new de.thonktank.autosecretary.data.local.RoomOccurrenceRepository(migrated);
                var useCases = new ApplicationUseCaseComposition(migrated, clock,
                        () -> java.util.UUID.randomUUID().toString(), ComboPolicySource.defaults());
                assertEquals(expected, rows(sql, evidence));
                assertEquals(41, repo.xp());
                assertEquals(1, repo.combo(owner).points);
                assertEquals(0, repo.combo(taskOwner).points);
                assertEquals("OPEN", executions.findOccurrence(target).state.name());
                assertEquals(1, count(sql, "SELECT done FROM occurrence_steps WHERE id='" + step + "'"));
                assertEquals(initialNet, repo.rewardBookings(target).stream().mapToInt(b -> b.xpDelta).sum());

                var undo = useCases.today.steps.toggleStep(step);
                assertEquals(-8, undo.xp);
                assertEquals(1, undo.bookings.size());
                var counter = undo.bookings.get(0);
                newReversal = counter.id;
                assertEquals(renewed, counter.reversesBookingId);
                assertEquals(target, counter.originOccurrenceId);
                assertEquals(target, counter.effectiveOccurrenceId);
                assertEquals(0, repo.combo(owner).points);
                assertEquals(0, count(sql, "SELECT done FROM occurrence_steps WHERE id='" + step + "'"));
                assertEquals(initialNet - 8, repo.rewardBookings(target).stream().mapToInt(b -> b.xpDelta).sum());
                assertEquals(41, repo.xp());

                var repeat = useCases.today.steps.toggleStep(step);
                assertEquals(10, repeat.xp);
                assertEquals(1, repeat.bookings.size());
                newEarned = repeat.bookings.get(0).id;
                assertEquals(2, repo.combo(owner).points);
                assertEquals(1, count(sql, "SELECT done FROM occurrence_steps WHERE id='" + step + "'"));
                assertEquals(harvestXp, repo.rewardBookings(target).stream().mapToInt(b -> b.xpDelta).sum());
                assertEquals(41, repo.xp());
                assertEquals(expected, rows(sql, evidence));

                // Same collect-ready command as the overview, not the focus vessel button.
                var harvest = useCases.today.occurrences.collectReadyOccurrence(target);
                assertEquals(harvestXp, harvest.xp);
                assertEquals(zeroHarvest ? 0 : 1, harvest.bookings.size());
                assertEquals("COMPLETED", executions.findOccurrence(target).state.name());
                assertEquals(41 + harvestXp, repo.xp());
                assertEquals(0, useCases.today.occurrences.collectReadyOccurrence(target).xp);
                assertEquals(expected, rows(sql, evidence));
            } finally { migrated.close(); }

            AppDatabase reopened = openMigrated(context, name);
            try {
                var sql = reopened.getOpenHelper().getWritableDatabase();
                var repo = new de.thonktank.autosecretary.data.local.RoomRewardRepository(reopened);
                var executions = new de.thonktank.autosecretary.data.local.RoomOccurrenceRepository(reopened);
                var useCases = new ApplicationUseCaseComposition(reopened, clock,
                        () -> java.util.UUID.randomUUID().toString(), ComboPolicySource.defaults());
                assertEquals(expected, rows(sql, evidence));
                assertEquals(renewed, repo.findRewardBooking(newReversal).reversesBookingId);
                assertEquals(10, repo.findRewardBooking(newEarned).xpDelta);
                assertEquals("COMPLETED", executions.findOccurrence(target).state.name());
                assertEquals(41 + harvestXp, repo.xp());
                var undo = useCases.today.occurrences.undoOccurrence(target);
                assertEquals(-harvestXp, undo.xp);
                assertEquals(zeroHarvest ? 0 : 1, undo.bookings.size());
                assertEquals("OPEN", executions.findOccurrence(target).state.name());
                assertEquals(1, count(sql, "SELECT done FROM occurrence_steps WHERE id='" + step + "'"));
                assertEquals(41, repo.xp());
                assertEquals(0, repo.combo(taskOwner).points);
                assertEquals(harvestXp, useCases.today.occurrences.collectReadyOccurrence(target).xp);
                assertEquals("COMPLETED", executions.findOccurrence(target).state.name());
                assertEquals(41 + harvestXp, repo.xp());
                assertEquals(zeroHarvest ? 0 : 3, count(sql, "SELECT COUNT(*) FROM reward_bookings "
                        + "WHERE target='HEAD' AND effectiveOccurrenceId='" + target + "'"));
                assertEquals(expected, rows(sql, evidence));
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
            } finally { reopened.close(); }
        } finally { context.deleteDatabase(name); }
    }

    private static JSONObject ledgerActionFixture(LocalDate day) throws Exception {
        // Reuse the physical 36 row shapes, but seed only this independent scenario.
        JSONArray seed = readFixture(36, day).getJSONArray("seed");
        JSONArray selected = new JSONArray();
        for (int i = 0; i < seed.length(); i++) {
            JSONObject entry = seed.getJSONObject(i);
            String table = entry.getString("table");
            JSONArray source = entry.getJSONArray("rows"), target = new JSONArray();
            for (int j = 0; j < source.length(); j++) {
                JSONObject row = source.getJSONObject(j);
                String id = row.optString("id");
                boolean keep;
                switch (table) {
                    case "tasks":
                        keep = id.equals("current-smoke-task") || id.equals("upgrade-reward-source-task");
                        break;
                    case "occurrences":
                        keep = id.equals("current-smoke-history") || id.equals("upgrade-reward-source");
                        if (id.equals("current-smoke-history")) {
                            row.put("scheduledOn", day.toString());
                            row.put("state", "OPEN");
                            row.put("completedOn", JSONObject.NULL);
                        }
                        break;
                    case "occurrence_steps":
                        keep = id.equals("upgrade-transferred-step");
                        if (keep) row.put("position", 0);
                        break;
                    case "reward_bookings":
                        keep = id.startsWith("upgrade-transferred-");
                        break;
                    case "reward_assignments":
                        keep = row.optString("bookingId").equals("upgrade-transferred-original");
                        break;
                    default:
                        keep = false;
                }
                if (keep) target.put(row);
            }
            if (target.length() > 0) selected.put(new JSONObject().put("table", table).put("rows", target));
        }
        return new JSONObject().put("seed", selected);
    }

    @Test public void roomUpgradeFailureAfterLedgerCutoverRestoresEntireSourceSchema() throws Exception {
        verifyUpgradeRollback(37);
    }

    @Test public void roomUpgradeFailureAfterTimerBootRestoresEntireSourceSchema() throws Exception {
        verifyUpgradeRollback(39);
    }

    private void verifyUpgradeRollback(int target) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "reward-migration-rollback-" + java.util.UUID.randomUUID();
        JSONObject fixture = readFixture(36, LocalDate.of(2026, 9, 12));
        List<String> queries = List.of(
                "SELECT type,name,tbl_name,sql FROM sqlite_master WHERE tbl_name LIKE 'reward_%' ORDER BY name",
                "SELECT * FROM reward_bookings ORDER BY id",
                "SELECT * FROM reward_assignments ORDER BY bookingId",
                "SELECT * FROM stats ORDER BY id",
                "SELECT * FROM combo_progress ORDER BY ownerId",
                "SELECT * FROM task_steps ORDER BY id",
                "SELECT * FROM occurrence_steps ORDER BY id",
                "SELECT * FROM timer_sessions ORDER BY id",
                "SELECT * FROM migration_recovery ORDER BY sourceSchema,sourceTable,sourceId");
        List<List<List<String>>> before = new ArrayList<>();
        try {
            try (SupportSQLiteOpenHelper old = source36(context, name, fixture)) {
                var sql = old.getWritableDatabase();
                sql.execSQL("INSERT INTO stats(id,xp) VALUES(1,41)");
                sql.execSQL("INSERT INTO combo_progress(ownerId,taskId,kind,points,settledThroughOn) "
                        + "VALUES('step:upgrade-transferred-step','current-smoke-task','STEP',3,'2000-01-01')");
                for (String query : queries) before.add(rows(sql, query));
                assertEquals(36, sql.getVersion());
                assertStepAndTimerUpgrade(sql, false);
            }
            String marker = "test failure after migration to " + target;
            var failingMigration = new androidx.room.migration.Migration(target - 1, target) {
                @Override public void migrate(SupportSQLiteDatabase sql) {
                    if (target == 39) {
                        TimerBootMigration.FROM_38_TO_39.migrate(sql);
                        assertStepAndTimerUpgrade(sql, true);
                    } else {
                        RewardLedgerMigration.FROM_36_TO_37.migrate(sql);
                    }
                    assertEquals(0, count(sql, "SELECT COUNT(*) FROM sqlite_master WHERE name='reward_assignments'"));
                    assertEquals(before.get(1).size(), count(sql, "SELECT COUNT(*) FROM reward_bookings"));
                    assertEquals(1, count(sql, "SELECT COUNT(*) FROM sqlite_master "
                            + "WHERE name='index_reward_bookings_effectiveOccurrenceId'"));
                    throw new IllegalStateException(marker);
                }
            };
            AppDatabase failing = DatabaseFactory.builder(context, name)
                    .addMigrations(failingMigration).allowMainThreadQueries().build();
            try {
                failing.getOpenHelper().getWritableDatabase();
                fail("Room upgrade unexpectedly committed");
            } catch (RuntimeException error) {
                Throwable cause = error;
                while (cause != null && !marker.equals(cause.getMessage())) cause = cause.getCause();
                assertNotNull("Expected the deliberate post-cutover failure", cause);
            } finally { failing.close(); }

            assertTrue(context.getDatabasePath(name).exists());
            try (SupportSQLiteOpenHelper old = source36(context, name, fixture)) {
                var sql = old.getWritableDatabase();
                assertEquals(36, sql.getVersion());
                assertStepAndTimerUpgrade(sql, false);
                for (int i = 0; i < queries.size(); i++)
                    assertEquals(queries.get(i), before.get(i), rows(sql, queries.get(i)));
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
            }
            AppDatabase recovered = openMigrated(context, name);
            try {
                var sql = recovered.getOpenHelper().getWritableDatabase();
                assertEquals(DatabaseContract.VERSION, sql.getVersion());
                assertStepAndTimerUpgrade(sql, true);
                assertEquals(before.get(1).size(), count(sql, "SELECT COUNT(*) FROM reward_bookings"));
                assertEquals(0, count(sql, "SELECT COUNT(*) FROM sqlite_master WHERE name='reward_assignments'"));
                assertEquals(before.get(3), rows(sql, queries.get(3)));
                assertEquals(before.get(4), rows(sql, queries.get(4)));
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
            } finally { recovered.close(); }
        } finally { context.deleteDatabase(name); }
    }

    private static void assertStepAndTimerUpgrade(SupportSQLiteDatabase sql, boolean migrated) {
        var first = List.of(migrated ? "0" : "6");
        var second = List.of(migrated ? "1" : "8");
        assertEquals(List.of(first, second), rows(sql, "SELECT position FROM task_steps "
                + "WHERE taskId='current-smoke-task' ORDER BY id"));
        assertEquals(List.of(second, first), rows(sql, "SELECT position FROM occurrence_steps "
                + "WHERE occurrenceId='current-smoke-open' ORDER BY id"));
        try (var timers = sql.query("SELECT * FROM timer_sessions")) {
            int boot = timers.getColumnIndex("bootCount");
            assertEquals(migrated, boot >= 0);
            assertEquals(2, timers.getCount());
            if (migrated) while (timers.moveToNext()) assertTrue(timers.isNull(boot));
        }
    }

    @Test public void stepPositionUpgradePreservesIndependentOrdersAndAmbiguousGroups() throws Exception {
        for (int version : new int[]{36, 37}) verifyStepPositionUpgrade(version);
    }

    private void verifyStepPositionUpgrade(int version) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "step-position-upgrade-" + java.util.UUID.randomUUID();
        JSONObject fixture = readFixture(version, LocalDate.of(2026, 9, 12));
        JSONArray templates = seedRows(fixture, "task_steps");
        JSONArray snapshots = seedRows(fixture, "occurrence_steps");
        JSONArray occurrences = seedRows(fixture, "occurrences");
        JSONArray tasks = seedRows(fixture, "tasks");
        JSONObject template = templates.getJSONObject(0);
        JSONObject snapshot = snapshots.getJSONObject(1);
        JSONObject occurrence = occurrences.getJSONObject(1);
        // Insert in reverse position order, with independent snapshot/template identities.
        for (int position : new int[]{4, 3, 2}) {
            templates.put(positionRow(template, "template-" + position, "taskId",
                    "current-smoke-task", position).put("intervalDays", 0));
            snapshots.put(positionRow(snapshot, "snapshot-" + position, "occurrenceId",
                    "current-smoke-open", position).put("sourceTemplateId", "template-" + (6 - position)));
        }
        templates.put(positionRow(template, "archived-template", "taskId", "upgrade-reward-source-task", 7));
        templates.put(positionRow(template, "duplicate-a", "taskId", "upgrade-deferred-task", 2));
        templates.put(positionRow(template, "duplicate-b", "taskId", "upgrade-deferred-task", 2));
        tasks.put(new JSONObject(tasks.getJSONObject(0).toString()).put("id", "position-negative-task")
                .put("catalogOrder", 4023100));
        templates.put(positionRow(template, "negative-template-a", "taskId", "position-negative-task", -1));
        templates.put(positionRow(template, "negative-template-b", "taskId", "position-negative-task", 4));
        template.put("position", 9); // FLOW template remains untouched.
        snapshots.getJSONObject(0).put("position", 4); // Closed history remains untouched.
        snapshots.getJSONObject(2).put("position", 9);
        for (String id : new String[]{"negative", "duplicate", "mixed", "flow-bound", "flow-kind", "flow-task", "condition"}) {
            JSONObject group = new JSONObject(occurrence.toString()).put("id", "positions-" + id)
                    .put("sourceKey", "positions:" + id);
            if (id.equals("flow-bound")) group.put("flowRunId", "legacy-flow");
            if (id.equals("flow-kind")) group.put("kind", "FLOW_STEP");
            if (id.equals("flow-task")) group.put("taskId", "smoke-flow");
            if (id.equals("condition")) group.put("kind", "CONDITION");
            occurrences.put(group);
            snapshots.put(positionRow(snapshot, id + "-a", "occurrenceId", "positions-" + id,
                    id.equals("negative") ? -1 : 2));
            JSONObject last = positionRow(snapshot, id + "-b", "occurrenceId", "positions-" + id,
                    id.equals("duplicate") ? 2 : 4);
            if (id.equals("mixed")) last.put("flowRunStepId", "legacy-flow-step");
            snapshots.put(last);
        }

        String templateQuery = "SELECT * FROM task_steps ORDER BY id";
        String snapshotQuery = "SELECT * FROM occurrence_steps ORDER BY id";
        List<List<String>> expectedTemplates;
        List<List<String>> expectedSnapshots;
        try {
            try (SupportSQLiteOpenHelper old = source(context, name, version, fixture)) {
                var sql = old.getWritableDatabase();
                assertEquals(version, sql.getVersion());
                expectedTemplates = rows(sql, templateQuery);
                expectedSnapshots = rows(sql, snapshotQuery);
            }
            for (List<String> row : expectedTemplates) {
                String id = row.get(0);
                if (id.startsWith("template-")) row.set(2, Integer.toString(Integer.parseInt(id.substring(9)) - 2));
                if (id.equals("archived-template")) row.set(2, "0");
                // The signed sentinels follow the three additional synthetic positions (2,3,4).
                if (id.equals("upgrade-position-template-a")) row.set(2, "3");
                if (id.equals("upgrade-position-template-b")) row.set(2, "4");
            }
            for (List<String> row : expectedSnapshots) {
                String id = row.get(0);
                if (id.startsWith("snapshot-")) row.set(2, Integer.toString(Integer.parseInt(id.substring(9)) - 2));
                if (id.equals("upgrade-position-snapshot-b")) row.set(2, "3");
                if (id.equals("upgrade-position-snapshot-a")) row.set(2, "4");
                if (id.equals("condition-a")) row.set(2, "0");
                if (id.equals("condition-b")) row.set(2, "1");
            }
            // Verify every column, not just the order, on upgrade and another Room opening.
            for (int pass = 0; pass < 2; pass++) {
                AppDatabase migrated = openMigrated(context, name);
                try {
                    var sql = migrated.getOpenHelper().getWritableDatabase();
                    assertEquals(DatabaseContract.VERSION, sql.getVersion());
                    assertEquals(expectedTemplates, rows(sql, templateQuery));
                    assertEquals(expectedSnapshots, rows(sql, snapshotQuery));
                    try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
                    if (pass == 1) {
                        verifyRenameAfterPositionUpgrade(migrated);
                        assertEquals(expectedTemplates, rows(sql, templateQuery));
                        assertEquals(expectedSnapshots, rows(sql, snapshotQuery));
                    }
                } finally { migrated.close(); }
            }
        } finally { context.deleteDatabase(name); }
    }

    private void verifyRenameAfterPositionUpgrade(AppDatabase database) throws Exception {
        Clock clock = new Clock() {
            public LocalDate today() { return LocalDate.of(2026, 9, 12); }
            public LocalTime time() { return LocalTime.NOON; }
        };
        var useCases = new ApplicationUseCaseComposition(database, clock,
                () -> java.util.UUID.randomUUID().toString(), ComboPolicySource.defaults());
        var sql = database.getOpenHelper().getWritableDatabase();
        var placements = rows(sql, "SELECT * FROM task_schedule_entries ORDER BY id");
        TaskId task = TaskId.of("current-smoke-task");
        var live = useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0).definition;
        assertEquals(List.of("template-2", "template-3", "template-4",
                "upgrade-position-template-a", "upgrade-position-template-b"),
                live.steps.stream().map(step -> step.id).toList());
        var draft = new TaskDefinition("Editor nach Upgrade", live.estimatedMinutes, live.fallbackSlot,
                live.recurrence, live.intervalDays, live.weekdayMask, live.timeOfDayMask, live.boundKind,
                live.boundUntilOn, live.boundWeeks, live.remainingCount, live.deadlineOn, live.note,
                live.missedOccurrenceMode, live.steps);
        useCases.catalog.saveTaskConfiguration.updateOnce("upgrade-rename", task, live, draft);
        var opened = useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0);
        assertEquals(draft.title, opened.definition.title);
        var codec = new de.thonktank.autosecretary.agent.AgentJsonCodec();
        var proposal = new AgentTaskChangeSet("upgrade-agent-rename", "Umbenennen", List.of(
                AgentTaskOperation.update(task, opened.fingerprint, opened.definition)));
        var payload = new JSONObject(codec.proposal(proposal));
        payload.getJSONArray("operations").getJSONObject(0).getJSONObject("definition").put("title", "Agent nach Upgrade");
        var confirmed = codec.proposal(payload.toString());
        assertEquals(opened.fingerprint, useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0).fingerprint);
        assertEquals(AgentTaskChangeResult.Status.APPLIED,
                useCases.catalog.applyAgentTaskChangeSet.execute(confirmed).status);
        var after = useCases.catalog.loadAgentTaskCatalog.execute(List.of(task)).get(0).definition;
        assertEquals("Agent nach Upgrade", after.title);
        assertEquals(live.steps, after.steps);
        assertEquals(placements, rows(sql, "SELECT * FROM task_schedule_entries ORDER BY id"));
    }

    @Test public void historicalGapsAreCompactedOnlyWhenZeroOrPositiveCompletionIsUndone() throws Exception {
        for (boolean positive : new boolean[]{false, true}) verifyHistoricalPositionUndo(positive);
    }

    private void verifyHistoricalPositionUndo(boolean positive) throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String name = "historical-position-undo-" + java.util.UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 9, 12);
        String task = "current-smoke-task", target = "current-smoke-history";
        JSONObject base = readFixture(37, day);
        JSONObject taskRow = seedRows(base, "tasks").getJSONObject(0)
                .put("lastCompletedOn", day.toString());
        JSONObject completed = seedRows(base, "occurrences").getJSONObject(0)
                .put("scheduledOn", day.toString()).put("completedOn", day.toString());
        JSONObject other = new JSONObject(completed.toString()).put("id", "other-history")
                .put("scheduledOn", day.minusDays(1).toString())
                .put("completedOn", day.minusDays(1).toString()).put("sourceKey", "other:history");
        JSONObject template = seedRows(base, "task_steps").getJSONObject(0);
        JSONObject snapshot = seedRows(base, "occurrence_steps").getJSONObject(2);
        JSONArray templates = new JSONArray(), snapshots = new JSONArray();
        // A synthetic pre-upgrade state after removal and completion: distinct definition and
        // snapshot order, with the old positions retained on the closed occurrence.
        String[] order = {"b", "c", "a"};
        for (int i = 0; i < 3; i++) {
            String id = String.valueOf((char) ('a' + i));
            templates.put(positionRow(template, "template-" + id, "taskId", task, 2 + i * 2)
                    .put("text", id).put("intervalDays", 0));
            snapshots.put(positionRow(snapshot, "snapshot-" + order[i], "occurrenceId", target, 2 + i * 2)
                    .put("text", order[i]).put("sourceTemplateId", "template-" + order[i])
                    .put("comboOwnerId", "step:template-" + order[i]));
        }
        snapshots.put(positionRow(snapshot, "other-step", "occurrenceId", "other-history", 5)
                .put("comboOwnerId", "step:other-step"));
        JSONObject fixture = new JSONObject().put("seed", new JSONArray()
                .put(new JSONObject().put("table", "tasks").put("rows", new JSONArray().put(taskRow)))
                .put(new JSONObject().put("table", "task_steps").put("rows", templates))
                .put(new JSONObject().put("table", "occurrences").put("rows", new JSONArray().put(completed).put(other)))
                .put(new JSONObject().put("table", "occurrence_steps").put("rows", snapshots)));
        String targetRows = "SELECT * FROM occurrence_steps WHERE occurrenceId='" + target + "' ORDER BY id";
        String otherRows = "SELECT * FROM occurrence_steps WHERE occurrenceId='other-history' ORDER BY id";
        List<List<String>> expectedTarget, expectedOther;
        Clock clock = new Clock() {
            public LocalDate today() { return day; }
            public LocalTime time() { return LocalTime.NOON; }
        };
        try {
            try (SupportSQLiteOpenHelper old = source(context, name, 37, fixture)) {
                var sql = old.getWritableDatabase();
                sql.execSQL("INSERT INTO stats(id,xp) VALUES(1,?)", new Object[]{positive ? 48 : 41});
                if (positive) {
                    sql.execSQL("INSERT INTO reward_bookings(id,transactionId,occurrenceId,effectiveOccurrenceId,"
                            + "occurrenceStepId,ownerId,kind,target,xpDelta,comboPointDelta,bookedOn) "
                            + "VALUES('old-step','old-step-tx',?,?,'snapshot-b','step:template-b',"
                            + "'STEP_EARNED','VESSEL',7,0,?)", new Object[]{target, target, day.toString()});
                    sql.execSQL("INSERT INTO reward_bookings(id,transactionId,occurrenceId,effectiveOccurrenceId,"
                            + "ownerId,kind,target,xpDelta,comboPointDelta,bookedOn) "
                            + "VALUES('old-harvest','old-harvest-tx',?,?,'task:current-smoke-task',"
                            + "'ROUTINE_HARVEST','HEAD',7,0,?)", new Object[]{target, target, day.toString()});
                }
                expectedTarget = rows(sql, targetRows);
                expectedOther = rows(sql, otherRows);
            }
            AppDatabase database = openMigrated(context, name);
            try {
                var sql = database.getOpenHelper().getWritableDatabase();
                var repository = new RoomRepositoryFixture(database);
                var useCases = new ApplicationUseCaseComposition(database, clock,
                        () -> java.util.UUID.randomUUID().toString(), ComboPolicySource.defaults());
                var taskId = de.thonktank.autosecretary.domain.model.TaskId.of(task);
                assertEquals(List.of(0, 1, 2), repository.stepTemplates.templates(taskId).stream()
                        .map(row -> row.position).toList());
                assertEquals(expectedTarget, rows(sql, targetRows));
                assertEquals(expectedOther, rows(sql, otherRows));
                var undo = useCases.today.occurrences.undoOccurrence(target);
                assertEquals(positive ? -7 : 0, undo.xp);
                assertEquals(positive ? 1 : 0, undo.bookings.size());
                if (positive) assertEquals("old-harvest", undo.bookings.get(0).reversesBookingId);
                assertEquals(41, repository.rewards.xp());
                assertEquals("OPEN", repository.today.findOccurrence(target).state.name());
                for (List<String> row : expectedTarget)
                    row.set(2, Integer.toString(java.util.Arrays.asList(order).indexOf(row.get(0).substring(9))));
                assertEquals(expectedTarget, rows(sql, targetRows));
                assertEquals(expectedOther, rows(sql, otherRows));
            } finally { database.close(); }
            AppDatabase reopened = openMigrated(context, name);
            try {
                var sql = reopened.getOpenHelper().getWritableDatabase();
                var repository = new RoomRepositoryFixture(reopened);
                var taskId = de.thonktank.autosecretary.domain.model.TaskId.of(task);
                assertEquals(expectedTarget, rows(sql, targetRows));
                var move = new ApplicationUseCaseComposition(reopened, clock,
                        () -> java.util.UUID.randomUUID().toString(), ComboPolicySource.defaults()).catalog.transferTaskSteps;
                var result = move.execute(new de.thonktank.autosecretary.domain.steps.StepMoveRequest(
                        de.thonktank.autosecretary.domain.model.TaskStepId.of("template-c"), taskId,
                        java.util.Optional.of(de.thonktank.autosecretary.domain.model.TaskStepId.of("template-a"))));
                assertEquals(de.thonktank.autosecretary.domain.steps.StepTransferResult.DEFINITION_AND_TODAY_MOVED, result);
                assertEquals(List.of("template-c", "template-a", "template-b"),
                        repository.stepTemplates.templates(taskId).stream().map(row -> row.id).toList());
                assertEquals(List.of("snapshot-c", "snapshot-a", "snapshot-b"),
                        repository.steps.occurrenceSteps(target).stream().map(row -> row.id).toList());
                assertEquals(expectedOther, rows(sql, otherRows));
                assertEquals(positive ? 3 : 0, repository.rewards.rewardBookings(target).size());
                assertEquals(41, repository.rewards.xp());
                try (var errors = sql.query("PRAGMA foreign_key_check")) { assertFalse(errors.moveToFirst()); }
            } finally { reopened.close(); }
        } finally { context.deleteDatabase(name); }
    }

    private static JSONArray seedRows(JSONObject fixture, String table) throws Exception {
        JSONArray seed = fixture.getJSONArray("seed");
        for (int i = 0; i < seed.length(); i++) {
            JSONObject entry = seed.getJSONObject(i);
            if (table.equals(entry.getString("table"))) return entry.getJSONArray("rows");
        }
        throw new AssertionError("Missing seed table " + table);
    }

    private static JSONObject positionRow(JSONObject base, String id, String ownerColumn,
                                          String owner, int position) throws Exception {
        return new JSONObject(base.toString()).put("id", id).put(ownerColumn, owner).put("position", position);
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

    @Test public void legacyTimersKeepTheirPayloadAndOnlyRunningDeadlineRebasesOnce() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        String payload = "SELECT id,stepId,title,kind,state,totalSeconds,remainingMillis,"
                + "targetElapsedRealtime,targetEpochMillis,notificationId,completionObserved "
                + "FROM timer_sessions ORDER BY id";
        for (int version : new int[]{36, 37, 38}) {
            String name = "timer-upgrade-" + java.util.UUID.randomUUID();
            JSONObject fixture = readFixture(version, LocalDate.of(2026, 9, 12));
            JSONArray timers = seedRows(fixture, "timer_sessions");
            timers.put(new JSONObject(timers.getJSONObject(1).toString())
                    .put("id", "running").put("kind", "DURATION").put("state", "RUNNING")
                    .put("remainingMillis", 60000).put("targetElapsedRealtime", 1)
                    .put("targetEpochMillis", 150000).put("notificationId", 812303));
            try {
                List<List<String>> before;
                try (SupportSQLiteOpenHelper old = source(context, name, version, fixture)) {
                    before = rows(old.getWritableDatabase(), payload);
                }
                AppDatabase database = openMigrated(context, name);
                try {
                    var sql = database.getOpenHelper().getWritableDatabase();
                    assertEquals(39, sql.getVersion());
                    assertEquals(before, rows(sql, payload));
                    assertEquals(3, count(sql, "SELECT COUNT(*) FROM timer_sessions WHERE bootCount IS NULL"));
                    assertTrue(rows(sql, "PRAGMA foreign_key_check").isEmpty());
                    var store = new RoomTimerSessionStore(database);
                    var paused = store.find("upgrade-paused-timer");
                    assertTrue(store.find("diagnostic-timer").completionObserved);
                    long[] epoch = {100000};
                    var clock = new de.thonktank.autosecretary.timer.TimerClock() {
                        public Integer bootCount() { return 7; }
                        public long elapsedRealtime() { return 2000; }
                        public long epochMillis() { return epoch[0]; }
                    };
                    TimerManager manager = new TimerManager(store, new AndroidTimerScheduler(context),
                            new TimerNotificationPublisher(context), clock, Runnable::run, new AndroidAppLogger());
                    manager.reconcile();
                    var running = store.find("running");
                    assertEquals(Integer.valueOf(7), running.bootCount);
                    assertEquals(52000, running.targetElapsedRealtime);
                    assertEquals(150000, running.targetEpochMillis);
                    assertEquals(paused, store.find(paused.id));
                    sql.execSQL("CREATE TRIGGER reject_rewrite BEFORE INSERT ON timer_sessions "
                            + "BEGIN SELECT RAISE(ABORT,'unexpected timer rewrite'); END");
                    epoch[0] += 120000;
                    manager.reconcile();
                    assertTrue(manager.snapshot().sessions.contains(running));
                    assertEquals(running, store.find("running"));
                    manager.reset("running");
                } finally {
                    database.close();
                }
            } finally {
                context.deleteDatabase(name);
            }
        }
    }

    private static AppDatabase openMigrated(Context context, String name) {
        return DatabaseFactory.builder(context, name)
                .allowMainThreadQueries().build();
    }

    private static SupportSQLiteOpenHelper source36(Context context, String name, JSONObject fixture) throws Exception {
        return source(context, name, 36, fixture);
    }

    private static SupportSQLiteOpenHelper source(Context context, String name, int version,
                                                  JSONObject fixture) throws Exception {
        JSONObject schema = new JSONObject(Files.readString(Path.of(
                "schemas/de.thonktank.autosecretary.AppDatabase/" + version + ".json")))
                .getJSONObject("database");
        return new FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(name).callback(new SupportSQLiteOpenHelper.Callback(version) {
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
        return new JSONObject(Files.readString(Path.of(System.getProperty("upgrade.scenarios"))))
                .getJSONObject(day.toString()).getJSONObject(Integer.toString(version));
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

    private static List<String> keys(JSONObject value) {
        List<String> keys = new ArrayList<>();
        value.keys().forEachRemaining(keys::add);
        return keys;
    }
}
