package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import java.util.List;
import java.util.Objects;

/** Lightweight names for prompt selection. Only a selected task needs its editable definition. */
public interface AssistantTaskLookup {
    final class Name {
        public final String id;
        public final String title;
        public final String slot;

        public Name(String id, String title, String slot) {
            this.id = id;
            this.title = title;
            this.slot = slot;
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Name)) return false;
            Name name = (Name) other;
            return id.equals(name.id) && title.equals(name.title) && slot.equals(name.slot);
        }

        @Override public int hashCode() {
            return Objects.hash(id, title, slot);
        }
    }

    List<Name> candidates(String question, String latestInput);
    List<Name> matches(String target, String latestInput);
    AgentTaskSnapshot definition(String id);

    default java.util.Set<String> duplicates(java.util.Set<String> normalizedTitles) {
        java.util.Set<String> result = new java.util.HashSet<>();
        for (String title : normalizedTitles)
            if (!matches(title, title).isEmpty()) result.add(title);
        return result;
    }
}
