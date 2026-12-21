package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.data.local.StatsEntity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class RoomTraceTest {
    @Test public void commandScopeExcludesOtherThreadsAndClosesEvenOnFailure() {
        var trace = RoomTrace.scoped();
        var failure = new IllegalArgumentException();
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> trace.run(() -> {
            trace.onQuery("SELECT 1", List.of());
            CompletableFuture.runAsync(() -> trace.onQuery("SELECT 2", List.of())).join();
            assertThrows(IllegalStateException.class, () -> trace.run(() -> fail()));
            throw failure;
        })));
        trace.onQuery("SELECT 3", List.of());
        assertEquals(List.of("SELECT 1"), trace.readSql());
        trace.run(() -> trace.onQuery("SELECT 4", List.of()));
        assertEquals(List.of("SELECT 4"), trace.readSql());
    }

    @Test public void backgroundSnapshotKeepsNullableBindingsAcrossReuseAndReset() {
        var trace = RoomTrace.allThreads();
        var args = new ArrayList<>(Arrays.asList("A", null));
        CompletableFuture.runAsync(() -> trace.onQuery(" SELECT ?, ? ", args)).join();
        args.set(0, "B");
        trace.onQuery("SELECT ?", List.of("C"));
        var saved = trace.snapshot();
        assertEquals(List.of(2, 1), trace.bindCounts("SELECT"));
        assertEquals(Arrays.asList("A", null, "C"), trace.bindings("SELECT"));
        trace.clear();
        assertTrue(trace.snapshot().isEmpty());
        assertEquals(Arrays.asList("A", null), saved.get(0).args());
        assertThrows(UnsupportedOperationException.class, () -> saved.get(0).args().clear());
    }

    @Test public void roomReadsAndWritesKeepTheirActualBindingsAndPlans() {
        var trace = RoomTrace.scoped();
        var db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class)
                .allowMainThreadQueries().setQueryCallback(trace, Runnable::run).build();
        try {
            db.rewards().stats();
            trace.run(() -> {
                db.rewards().putStats(new StatsEntity(42));
                assertNull(db.catalog().task("missing"));
                assertTrue(db.todayPlacements().openQueueRows().isEmpty());
            });
            assertEquals(1, trace.writesTo("stats").size());
            var reads = trace.reads();
            assertEquals(2, reads.size());
            assertEquals(List.of("missing"), reads.get(0).args());
            assertTrue(reads.get(0).plan(db).stream().anyMatch(line -> line.contains("SEARCH")));
            assertTrue(reads.get(1).sql().startsWith("WITH"));
            assertEquals(reads, trace.reads());
        } finally {
            db.close();
        }
    }

    @Test public void tableWritesExcludeLookalikesAndRoomBookkeeping() {
        var trace = RoomTrace.allThreads();
        for (String sql : List.of("INSERT INTO tasks VALUES (?)", "INSERT OR REPLACE INTO `tasks` VALUES (?)",
                "REPLACE INTO tasks VALUES (?)", "update tasks set note=?", "DELETE FROM tasks WHERE id=?",
                "WITH ids AS (SELECT ?) INSERT INTO tasks SELECT * FROM ids"))
            trace.onQuery(sql, List.of(1));
        trace.onQuery("UPDATE tasks_backup SET note='tasks'", List.of());
        trace.onQuery("SELECT * FROM room_table_modification_log", List.of());
        trace.onQuery("EXPLAIN QUERY PLAN SELECT * FROM tasks", List.of());
        trace.onQuery("with t as (select 1) select * from t", List.of());
        assertEquals(6, trace.writesTo("tasks").size());
        assertEquals(List.of("with t as (select 1) select * from t"), trace.readSql());
    }
}
