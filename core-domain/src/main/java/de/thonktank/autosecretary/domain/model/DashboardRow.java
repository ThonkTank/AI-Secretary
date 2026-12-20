package de.thonktank.autosecretary.domain.model;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.Objects;

/** Ordering shared by open cards and the day's history, including rows without an execution. */
public abstract class DashboardRow {
    public static final Comparator<DashboardRow> ORDER = Comparator
            .comparing((DashboardRow row) -> row.occurrence == null ? LocalDate.MAX : row.occurrence.scheduledOn)
            .thenComparingInt(row -> row.displaySlot.rank)
            .thenComparingInt(row -> row.occurrence == null ? Integer.MAX_VALUE : row.occurrence.sortOrder)
            .thenComparingLong(row -> row.task.catalogOrder);

    public final Task task;
    public final Occurrence occurrence;
    public final TaskSlot displaySlot;

    DashboardRow(Task task, Occurrence occurrence, TaskSlot slot) {
        this.task = Objects.requireNonNull(task);
        this.occurrence = occurrence;
        this.displaySlot = occurrence == null ? Objects.requireNonNull(slot) : occurrence.slot;
    }

    /** Closed executions need the net award and queue conflict, never executable steps. */
    public static final class History extends DashboardRow {
        public final int awardedXp;
        public final boolean undoAvailable;

        public History(Task task, Occurrence occurrence, long headXp, boolean undoAvailable) {
            super(task, occurrence, null);
            if (!occurrence.state.isClosedForHistory() || occurrence.kind == OccurrenceKind.FLOW_STEP)
                throw new IllegalArgumentException("Expected a closed task execution");
            this.awardedXp = (int) Math.max(0L, Math.min(Integer.MAX_VALUE, headXp));
            this.undoAvailable = undoAvailable;
        }

        /** Archived summary from an older database without an execution to undo. */
        public History(Task task, TaskSlot slot) {
            super(task, null, slot);
            this.awardedXp = 0;
            this.undoAvailable = false;
        }
    }
}
