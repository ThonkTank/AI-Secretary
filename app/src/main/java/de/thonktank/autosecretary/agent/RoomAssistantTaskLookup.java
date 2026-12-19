package de.thonktank.autosecretary.agent;

import android.database.Cursor;
import de.thonktank.autosecretary.data.local.CatalogDao;
import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import de.thonktank.autosecretary.domain.model.TaskId;
import de.thonktank.autosecretary.domain.usecase.LoadAgentTaskCatalog;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

public final class RoomAssistantTaskLookup implements AssistantTaskLookup {
    private static final int CANDIDATE_LIMIT = 64;
    private final CatalogDao catalog;
    private final LoadAgentTaskCatalog snapshots;

    public RoomAssistantTaskLookup(CatalogDao catalog, LoadAgentTaskCatalog snapshots) {
        this.catalog = catalog;
        this.snapshots = snapshots;
    }

    @Override public List<Name> candidates(String question, String latestInput) {
        String search = (question + " " + latestInput).toLowerCase(Locale.ROOT);
        LinkedHashMap<String, Name> names = new LinkedHashMap<>();
        try (Cursor rows = catalog.namedAssistantTasks(search)) {
            while (rows.moveToNext() && names.size() < CANDIDATE_LIMIT) {
                String id = rows.getString(0);
                String title = rows.getString(1);
                // SQLite lower() is ASCII-only. Check Unicode candidates against Java's case folding.
                if (search.contains(title.toLowerCase(Locale.ROOT)) || search.contains("#" + id.toLowerCase(Locale.ROOT)))
                    names.put(id, new Name(id, title, rows.getString(2)));
            }
        }
        try (Cursor rows = catalog.assistantTaskExcerpt(CANDIDATE_LIMIT - names.size())) {
            while (rows.moveToNext()) {
                String id = rows.getString(0);
                names.putIfAbsent(id, new Name(id, rows.getString(1), rows.getString(2)));
            }
        }
        return new ArrayList<>(names.values());
    }

    @Override public List<Name> matches(String target, String latestInput) {
        String search = (target + " " + latestInput).toLowerCase(Locale.ROOT);
        List<Name> matches = new ArrayList<>();
        try (Cursor rows = catalog.namedAssistantTasks(search)) {
            while (matches.size() < CANDIDATE_LIMIT && rows.moveToNext()) {
                String id = rows.getString(0);
                String title = rows.getString(1);
                if (title.equalsIgnoreCase(target) || ("#" + id).equals(target))
                    matches.add(new Name(id, title, rows.getString(2)));
            }
        }
        return matches;
    }

    @Override public AgentTaskSnapshot definition(String id) {
        List<AgentTaskSnapshot> found = snapshots.execute(List.of(TaskId.of(id)));
        return found.isEmpty() || found.get(0).archived ? null : found.get(0);
    }

    @Override public java.util.Set<String> duplicates(java.util.Set<String> titles) {
        java.util.Set<String> found = new java.util.HashSet<>();
        if (titles.isEmpty()) return found;
        try (Cursor rows = catalog.activeAssistantTitles()) {
            while (rows.moveToNext()) {
                String key = FormInterpreter.key(rows.getString(0));
                if (titles.contains(key)) found.add(key);
            }
        }
        return found;
    }
}
