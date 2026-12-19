package de.thonktank.autosecretary.domain.today;

import static org.junit.Assert.assertEquals;
import de.thonktank.autosecretary.domain.model.TaskSlot;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.model.TodayPlacement;
import de.thonktank.autosecretary.domain.today.TodayQueue.Position;
import java.time.LocalDate;
import java.util.*;
import org.junit.Test;

public final class TodayQueueTest {
    private static final LocalDate DAY = LocalDate.of(2026, 12, 18);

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
            assertEquals("Sample " + sample, expected, new TodayQueue.Selection(rows, placements,
                    Set.of(), List.of(), DAY).canonical());
        }
    }
}
