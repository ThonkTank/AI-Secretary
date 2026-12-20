package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import androidx.room.Room;
import androidx.sqlite.db.SimpleSQLiteQuery;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.data.local.ComboEntity;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.ApplyComboDecay;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class ComboDecayRoomTest {
    private final LocalDate today = LocalDate.of(2026, 8, 18);
    private LocalDate date = today;
    private final Clock clock = new Clock() {
        @Override public LocalDate today() { return date; }
        @Override public LocalTime time() { return LocalTime.NOON; }
    };
    private AppDatabase database;
    private RoomRepositoryFixture repository;
    private ApplicationUseCaseComposition app;
    private final List<Integer> decayReadBinds = new ArrayList<>();
    private final List<Integer> comboReadBinds = new ArrayList<>();
    private final List<SimpleSQLiteQuery> reads = new ArrayList<>();
    private int comboWrites;
    private int id;

    @Before public void setUp() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    if (sql.startsWith("UPDATE combo_progress")
                            || ((sql.startsWith("INSERT") || sql.startsWith("REPLACE"))
                            && sql.contains("combo_progress"))) comboWrites++;
                    if (!sql.startsWith("SELECT") && !sql.startsWith("WITH")) return;
                    if (sql.contains("FROM combo_progress")) comboReadBinds.add(args.size());
                    if (sql.contains("combo_decay_events")) decayReadBinds.add(args.size());
                    if (sql.contains("combo_obligations") || sql.contains("combo_decay_events"))
                        reads.add(new SimpleSQLiteQuery(sql, args.toArray()));
                }, Runnable::run).build();
        repository = new RoomRepositoryFixture(database);
        app = new ApplicationUseCaseComposition(database, clock, () -> "id-" + ++id, ComboPolicySource.defaults());
    }

    @After public void tearDown() { database.close(); }

    private Occurrence schedule() {
        var task = app.catalog.definitions.create(TaskDefinition.basic("Rückstand", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, List.of()));
        app.today.materializeDue.execute();
        return repository.today.openOccurrence(task);
    }

    @Test public void comboWriteCounterIncludesInsertReplacementAndUpdate() {
        var task = schedule().taskId;
        String owner = ComboProgress.stepOwner("counter-probe");
        var account = new ComboEntity(owner, task.value, "STEP", 3, today.toString());
        comboWrites = 0;
        database.rewards().insertCombos(List.of(account));
        assertEquals(1, comboWrites);
        database.rewards().putCombo(account);
        assertEquals(2, comboWrites);
        assertEquals(1, database.rewards().updateCombo(owner, task.value, "STEP", 2, today.toString()));
        assertEquals(3, comboWrites);
    }

    @Test public void decayBatchesOverdueOwnersAndReadsOnlyAccountsWithMissingDays() {
        var occurrence = schedule();
        var task = occurrence.taskId;
        database.runInTransaction(() -> {
            var obligations = new ArrayList<ComboObligation>();
            for (int i = 0; i < 1200; i++) {
                String owner = ComboProgress.stepOwner("step-" + i);
                obligations.add(ComboObligation.open(owner, task, ComboProgress.Kind.STEP,
                        TaskSlot.MORNING, today, occurrence.id));
                if (i % 3 == 0) repository.rewards.recordDecay(owner, today.plusDays(1), null);
                if (i % 3 != 2) repository.rewards.putCombo(
                        new ComboProgress(owner, task, ComboProgress.Kind.STEP, 3, today));
            }
            repository.today.insertComboObligations(obligations);
        });
        date = today.plusDays(1);
        decayReadBinds.clear();
        comboReadBinds.clear();
        comboWrites = 0;
        assertTrue(app.today.applyComboDecay.execute());
        assertEquals(List.of(999, 999, 999, 606), decayReadBinds);
        assertEquals(List.of(801), comboReadBinds);
        assertEquals(400, comboWrites);
        assertEquals(400, repository.rewards.rewardBookings(occurrence.id).size());
        assertEquals(3, repository.rewards.combo("step:step-0").points);
        assertEquals(2, repository.rewards.combo("step:step-1").points);
        assertNull(repository.rewards.combo("step:step-2"));
        assertNotNull(repository.rewards.comboDecayEvent("step:step-1199", date));

        decayReadBinds.clear();
        comboReadBinds.clear();
        comboWrites = 0;
        assertFalse(app.today.applyComboDecay.execute());
        assertEquals(0, comboReadBinds.size());
        assertEquals(0, comboWrites);
        assertEquals(List.of(999, 999, 999, 606), decayReadBinds);
    }

    @Test public void sparseDecayKeepsSlotsNeutralDaysAndZeroPointReceiptsAcrossPolicyChanges() {
        var occurrence = schedule();
        var task = occurrence.taskId;
        String owner = ComboProgress.taskOwner(task);
        repository.rewards.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 5, today));
        var obligations = new ArrayList<ComboObligation>();
        for (int day : List.of(0, 3, 4, 7, 10)) {
            for (TaskSlot slot : List.of(TaskSlot.MORNING, TaskSlot.EVENING))
                obligations.add(ComboObligation.open(owner, task, ComboProgress.Kind.TASK,
                        slot, today.plusDays(day), occurrence.id));
        }
        repository.today.insertComboObligations(obligations);
        date = today.plusDays(7);
        var missed = new ApplyComboDecay(repository.rewards, repository.transactions, clock,
                () -> new ComboPolicy(2, 0, ComboDecayTrigger.MISSED_OCCURRENCE));
        comboReadBinds.clear();
        comboWrites = 0;
        assertTrue(missed.execute());
        assertEquals(0, comboReadBinds.size());
        assertEquals(0, comboWrites);
        assertEquals(List.of(6), decayReadBinds); // day 1 and days 4–5
        var next = new ApplyComboDecay(repository.rewards, repository.transactions, clock,
                () -> new ComboPolicy(2, 1, ComboDecayTrigger.NEXT_SCHEDULED_OCCURRENCE));
        assertTrue(next.execute());
        assertFalse(next.execute());
        assertEquals(1, comboWrites);
        assertEquals(3, repository.rewards.combo(owner).points);
        assertEquals(List.of(today.plusDays(3), today.plusDays(7)),
                repository.rewards.rewardBookings(occurrence.id).stream().map(row -> row.bookedOn).toList());
        for (int day = 0; day <= 11; day++)
            assertEquals("day " + day, List.of(1, 3, 4, 5, 7).contains(day),
                    repository.rewards.comboDecayEvent(owner, today.plusDays(day)) != null);
    }

    @Test public void decayChecksALongPeriodOnceAndFillsOnlyMissingDays() {
        var occurrence = schedule();
        var task = occurrence.taskId;
        String owner = ComboProgress.taskOwner(task);
        repository.rewards.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 1, today));
        var sql = database.getOpenHelper().getWritableDatabase();
        // Days 2 and 999 are settled for another owner only. Zero-point events also count.
        sql.execSQL("WITH RECURSIVE seq(n) AS (VALUES(1) UNION ALL SELECT n+1 FROM seq WHERE n<1001) "
                + "INSERT INTO combo_decay_events(ownerId,eventOn) "
                + "SELECT CASE WHEN n IN (2,999) THEN 'other' ELSE ? END, date(?, '+'||n||' days') FROM seq",
                new Object[]{owner, today.toString()});
        date = today.plusDays(1001);

        decayReadBinds.clear();
        comboReadBinds.clear();
        assertTrue(app.today.applyComboDecay.execute());
        assertEquals(List.of(3), decayReadBinds);
        assertEquals(1, comboReadBinds.size());
        var progress = repository.rewards.combo(owner);
        assertEquals(0, progress.points);
        assertEquals(today.plusDays(999), progress.settledThroughOn);
        var bookings = repository.rewards.rewardBookings(occurrence.id);
        assertEquals(1, bookings.size());
        assertEquals(today.plusDays(2), bookings.get(0).bookedOn);
        assertEquals(-1, bookings.get(0).comboPointDelta);
        assertEquals(bookings.get(0).id, repository.rewards.comboDecayEvent(owner, today.plusDays(2)).bookingId);
        assertNull(repository.rewards.comboDecayEvent(owner, today.plusDays(999)).bookingId);

        decayReadBinds.clear();
        comboReadBinds.clear();
        assertFalse(app.today.applyComboDecay.execute());
        assertEquals(List.of(3), decayReadBinds);
        assertEquals(0, comboReadBinds.size());
    }

    @Test public void failedComboWriteRollsBackAllDecayEventsAndBookingsBeforeRetry() {
        var occurrence = schedule();
        var task = occurrence.taskId;
        String owner = ComboProgress.taskOwner(task);
        repository.rewards.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 3, today));
        date = today.plusDays(2);
        var sql = database.getOpenHelper().getWritableDatabase();
        sql.execSQL("CREATE TEMP TRIGGER reject_decay BEFORE UPDATE ON combo_progress "
                + "BEGIN SELECT RAISE(ABORT, 'reject decay'); END");
        assertThrows(android.database.sqlite.SQLiteException.class, () -> app.today.applyComboDecay.execute());
        sql.execSQL("DROP TRIGGER reject_decay");

        assertEquals(3, repository.rewards.combo(owner).points);
        assertNull(repository.rewards.comboDecayEvent(owner, today.plusDays(1)));
        assertNull(repository.rewards.comboDecayEvent(owner, today.plusDays(2)));
        assertTrue(repository.rewards.rewardBookings(occurrence.id).isEmpty());

        assertTrue(app.today.applyComboDecay.execute());
        assertEquals(1, repository.rewards.combo(owner).points);
        assertEquals(2, repository.rewards.rewardBookings(occurrence.id).size());
        assertFalse(app.today.applyComboDecay.execute());
    }

    @Test @Config(sdk = 26)
    public void dailyRetryReadsOnlyFirstSlotsAndOneReceiptRangeAcrossYears() {
        var morning = schedule();
        var task = morning.taskId;
        String owner = ComboProgress.taskOwner(task);
        repository.today.insertOccurrence(new Occurrence("evening", task, today, TaskSlot.EVENING,
                OccurrenceState.OPEN, 0, null));
        var obligations = new ArrayList<ComboObligation>();
        for (int day = 0; day <= 2000; day++)
            obligations.add(ComboObligation.open(owner, task, ComboProgress.Kind.TASK,
                    TaskSlot.EVENING, today.plusDays(day), "evening"));
        repository.today.insertComboObligations(obligations);
        date = today.plusDays(2000);
        database.getOpenHelper().getWritableDatabase().execSQL(
                "WITH RECURSIVE seq(n) AS (VALUES(2) UNION ALL SELECT n+1 FROM seq WHERE n<1999) "
                + "INSERT INTO combo_decay_events(ownerId,eventOn) SELECT ?,date(?, '+'||n||' days') FROM seq",
                new Object[]{owner, today.toString()});
        repository.rewards.putCombo(new ComboProgress(owner, task, ComboProgress.Kind.TASK, 5, today));
        assertTrue(app.today.applyComboDecay.execute());
        assertEquals(List.of(today.plusDays(1), date),
                repository.rewards.rewardBookings(morning.id).stream().map(row -> row.bookedOn).toList());
        assertTrue(repository.rewards.rewardBookings("evening").isEmpty());
        assertEquals(3, repository.rewards.combo(owner).points);

        reads.clear();
        assertFalse(app.today.applyComboDecay.execute());
        // Replay the actual reads of the unchanged transaction, including all bind values.
        assertEquals(2, reads.size());
        var sql = database.getOpenHelper().getWritableDatabase();
        try (var sources = sql.query(reads.get(0)); var receipts = sql.query(reads.get(1))) {
            assertEquals(2, sources.getCount());
            assertEquals(1, receipts.getCount());
        }
    }
}
