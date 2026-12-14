package de.thonktank.autosecretary.domain.steps;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.ToLongFunction;

/** Positions to change in an already ordered step group, without guessing an ambiguous order. */
public final class StepPositionCompaction {
    private StepPositionCompaction() { }

    public static <T> List<Integer> changedIndices(List<T> ordered, ToLongFunction<T> position) {
        List<Integer> changes = new ArrayList<>();
        long previous = -1;
        for (int index = 0; index < ordered.size(); index++) {
            long current = position.applyAsLong(ordered.get(index));
            if (current <= previous) return Collections.emptyList();
            if (current != index) changes.add(index);
            previous = current;
        }
        return changes;
    }
}
