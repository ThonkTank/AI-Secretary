package de.thonktank.autosecretary;

import android.os.Bundle;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import de.thonktank.autosecretary.domain.model.TaskDefinitionMerge;
import de.thonktank.autosecretary.domain.model.TaskEditConflict;
import de.thonktank.autosecretary.domain.model.TaskEditConflict.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** A conflict and the user's individual choices survive with the private editor draft. */
public final class TaskEditorConflict {
    public final TaskEditorDraft current, mine, stored;
    public final Set<Field> fields;
    public final Map<Field, Boolean> choices;

    private TaskEditorConflict(TaskEditorDraft current, TaskEditorDraft mine, TaskEditorDraft stored,
                               Set<Field> fields, EnumMap<Field, Boolean> choices) {
        this.current = current;
        this.mine = mine;
        this.stored = stored;
        this.fields = Collections.unmodifiableSet(fields);
        this.choices = Collections.unmodifiableMap(choices);
    }

    static TaskEditorConflict from(TaskEditConflict conflict) {
        return new TaskEditorConflict(TaskEditorDraft.from(conflict.current), TaskEditorDraft.from(conflict.keepDraft),
                TaskEditorDraft.from(conflict.keepCurrent), conflict.fields, new EnumMap<>(Field.class));
    }

    public TaskEditorConflict choose(Field field, boolean useMine) {
        if (!fields.contains(field)) throw new IllegalArgumentException("Unbekanntes Konfliktfeld");
        EnumMap<Field, Boolean> next = new EnumMap<>(Field.class);
        next.putAll(choices);
        next.put(field, useMine);
        return new TaskEditorConflict(current, mine, stored, fields, next);
    }

    public boolean complete() { return choices.keySet().equals(fields); }

    TaskDefinition resolve() {
        if (!complete()) throw new IllegalStateException("Für jedes Feld eine Fassung wählen.");
        EnumSet<Field> selected = EnumSet.noneOf(Field.class);
        for (Field field : fields) if (choices.get(field)) selected.add(field);
        return TaskDefinitionMerge.resolve(mine.definition(), stored.definition(), selected);
    }

    Bundle toBundle() {
        Bundle value = new Bundle();
        value.putBundle("current", current.toBundle());
        value.putBundle("mine", mine.toBundle());
        value.putBundle("stored", stored.toBundle());
        ArrayList<String> names = new ArrayList<>();
        for (Field field : fields) {
            names.add(field.name());
            if (choices.containsKey(field)) value.putBoolean(field.name(), choices.get(field));
        }
        value.putStringArrayList("fields", names);
        return value;
    }

    static TaskEditorConflict fromBundle(Bundle value) {
        if (value == null) return null;
        EnumSet<Field> fields = EnumSet.noneOf(Field.class);
        EnumMap<Field, Boolean> choices = new EnumMap<>(Field.class);
        for (String name : value.getStringArrayList("fields")) {
            Field field = Field.valueOf(name);
            fields.add(field);
            if (value.containsKey(name)) choices.put(field, value.getBoolean(name));
        }
        return new TaskEditorConflict(TaskEditorDraft.fromBundle(value.getBundle("current")),
                TaskEditorDraft.fromBundle(value.getBundle("mine")), TaskEditorDraft.fromBundle(value.getBundle("stored")),
                fields, choices);
    }
}
