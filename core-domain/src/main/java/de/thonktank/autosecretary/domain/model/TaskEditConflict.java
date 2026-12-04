package de.thonktank.autosecretary.domain.model;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Both choices retain unrelated concurrent changes and must be submitted against current again. */
public final class TaskEditConflict extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public enum Field { TITLE, ESTIMATE, NOTE, SCHEDULE, STEPS, MISSED_OCCURRENCES }

    public final transient TaskDefinition current;
    public final transient TaskDefinition keepDraft;
    public final transient TaskDefinition keepCurrent;
    public final transient Set<Field> fields;

    TaskEditConflict(TaskDefinition current, TaskDefinition keepDraft, TaskDefinition keepCurrent,
                     EnumSet<Field> fields) {
        super("Die Aufgabe wurde inzwischen geändert.");
        this.current = current;
        this.keepDraft = keepDraft;
        this.keepCurrent = keepCurrent;
        this.fields = Collections.unmodifiableSet(EnumSet.copyOf(fields));
    }
}
