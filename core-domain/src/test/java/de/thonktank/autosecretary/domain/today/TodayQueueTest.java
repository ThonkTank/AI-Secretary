package de.thonktank.autosecretary.domain.today;

import static org.junit.Assert.*;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TodayQueue.Position;
import java.time.LocalDate;
import java.util.*;
import org.junit.Test;

public final class TodayQueueTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 18);

    @Test public void sameIdsInDifferentKindsAndOwnersKeepIndependentReturnDatesAndSkips() {
        var occurrence = TodayPlacement.Kind.OCCURRENCE;
        var sheet = TodayPlacement.Kind.FLOW_TASK_SHEET;
        var first = new Position(occurrence, "same", TaskId.of("a"), TaskSlot.MORNING, DAY, 0, List.of("x", "y"));
        var second = new Position(occurrence, "other", TaskId.of("b"), TaskSlot.MORNING, DAY, 1, List.of("x"));
        var flow = new Position(sheet, "same", TaskId.of("c"), TaskSlot.MORNING, DAY, 2, List.of("x", "y"));
        var rows = List.of(first, second, flow);
        var markers = List.of(
                TaskResumption.skipOccurrenceStep(first.id, "x"),
                TaskResumption.deferUntil(occurrence, first.id, "y", DAY.plusDays(1)),
                TaskResumption.deferUntil(occurrence, second.id, "x", DAY),
                TaskResumption.deferUntil(sheet, flow.id, "x", DAY.plusDays(2)));
        var today = new TodayQueue.Selection(rows, List.of(), Set.of(), new DayResumptions(DAY, markers));
        assertEquals(List.of(second, flow), today.visible());
        assertEquals(Set.of("x"), today.heldSteps(flow));
        assertTrue(today.heldSteps(second).isEmpty());

        var tomorrow = new TodayQueue.Selection(rows, List.of(), Set.of(), new DayResumptions(DAY.plusDays(1), markers));
        assertEquals(rows, tomorrow.visible());
        assertEquals(Set.of("x"), tomorrow.heldSteps(first));
        assertEquals(Set.of("x"), tomorrow.heldSteps(flow));
        var later = new TodayQueue.Selection(rows, List.of(), Set.of(), new DayResumptions(DAY.plusDays(2), markers));
        assertTrue(later.heldSteps(flow).isEmpty());
        assertEquals(Set.of("x"), later.heldSteps(first));
    }

    @Test public void groupedReturnsMatchOneAtATimeEvenWithMissingAndInterleavedSections() {
        Random random = new Random(5287);
        TaskSlot[] slots = TaskSlot.values();
        for (int sample = 0; sample < 500; sample++) {
            List<Position> rows = new ArrayList<>();
            Map<String, TodayPlacement> placements = new HashMap<>();
            List<Position> expected = new ArrayList<>();
            List<Position> returning = new ArrayList<>();
            int fixed = random.nextInt(10);
            for (int i = 0; i < fixed + 30; i++) {
                TaskSlot slot = slots[random.nextInt(slots.length)];
                Position row = new Position(TodayPlacement.Kind.OCCURRENCE, "id-" + i, TaskId.of("task"), slot, DAY, i, List.of());
                rows.add(row);
                boolean deferred = i >= fixed;
                placements.put(row.key(), new TodayPlacement(row.kind, row.id, DAY, slot,
                        deferred ? Integer.MAX_VALUE : i));
                if (deferred) returning.add(row);
                else expected.add(row);
            }
            returning.sort(Comparator.comparing(Position::key));
            for (Position row : returning) expected.add(TodayQueue.sectionEnd(expected, row.slot), row);

            Collections.shuffle(rows, random);
            assertEquals("Sample " + sample, expected, new TodayQueue.Selection(rows, List.copyOf(placements.values()),
                    Set.of(), new DayResumptions(DAY, List.of())).canonical());
        }
    }

    @Test public void mixedPlacementsMatchSequentialInsertionAndLeaveInputUntouched() {
        Random random = new Random(606);
        TaskSlot[] slots = TaskSlot.values();
        var kinds = TodayPlacement.Kind.values();
        for (int sample = 0; sample < 500; sample++) {
            List<Position> rows = new ArrayList<>();
            Map<String, TodayPlacement> saved = new HashMap<>();
            List<Position> expected = new ArrayList<>();
            List<Position> positioned = new ArrayList<>();
            for (int i = 0; i < 80; i++) {
                Position row = new Position(kinds[i % kinds.length], "id-" + i / kinds.length, TaskId.of("t"),
                        TaskSlot.MORNING, DAY, i, List.of());
                rows.add(row);
                if (random.nextInt(3) == 0) {
                    expected.add(row);
                    continue;
                }
                int rank = switch (random.nextInt(4)) {
                    case 0 -> Integer.MAX_VALUE;
                    case 1 -> 200;
                    default -> random.nextInt(12);
                };
                LocalDate day = DAY.plusDays(random.nextInt(3) - 1);
                TaskSlot slot = slots[random.nextInt(slots.length)];
                saved.put(row.key(), new TodayPlacement(row.kind, row.id, day, slot, rank));
                if (!day.isAfter(DAY)) positioned.add(new Position(row, slot));
            }
            positioned.sort(Comparator.comparingInt((Position row) -> saved.get(row.key()).position)
                    .thenComparing(Position::key));
            for (Position row : positioned) {
                int rank = saved.get(row.key()).position;
                expected.add(rank == Integer.MAX_VALUE ? TodayQueue.sectionEnd(expected, row.slot)
                        : Math.min(rank, expected.size()), row);
            }
            Collections.shuffle(rows, random);
            var input = List.copyOf(rows);
            var actual = new TodayQueue.Selection(input, List.copyOf(saved.values()),
                    Set.of(), new DayResumptions(DAY, List.of())).canonical();
            assertEquals("Sample " + sample, expected.stream().map(Position::key).toList(),
                    actual.stream().map(Position::key).toList());
            assertEquals(expected.stream().map(row -> row.slot).toList(), actual.stream().map(row -> row.slot).toList());
            for (Position row : input) assertEquals(TaskSlot.MORNING, row.slot);
        }
    }

    @Test public void alternativeMovesUseTheSameSnapshotAndOnlyOccurrencesResume() {
        for (var kind : TodayPlacement.Kind.values()) {
            Position a = new Position(kind, "a", TaskId.of("one"), TaskSlot.MORNING, DAY, 0, List.of());
            Position b = new Position(kind, "b", TaskId.of("two"), TaskSlot.MIDDAY, DAY, 1, List.of());
            var saved = new TodayPlacement(kind, a.id, DAY, TaskSlot.LATER, 1);
            var queue = new TodayQueue.Selection(List.of(a, b), List.of(saved), Set.of(), new DayResumptions(DAY, List.of()));
            var first = TodayMove.first(queue, a.key());
            assertTrue(first.accepted);
            assertEquals(TaskSlot.MIDDAY, first.writes.get(0).slot);
            assertFalse(TodayMove.drop(queue, a.key(), "missing", true).accepted);
            var later = TodayMove.later(queue, a.key());
            assertEquals(a.key(), later.writes.get(0).key());
            assertEquals(DAY.plusDays(1), later.writes.get(0).displayOn);
            assertEquals(TaskSlot.MORNING, later.writes.get(0).slot);
            assertEquals(kind == TodayPlacement.Kind.OCCURRENCE, later.resumption != null);
            assertEquals(TaskSlot.LATER, queue.visible().get(1).slot);
            assertEquals(a.key(), queue.canonical().get(1).key());
        }
    }
}
