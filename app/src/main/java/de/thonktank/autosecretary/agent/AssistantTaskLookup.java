package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import java.util.List;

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
    }

    List<Name> candidates(String question, String latestInput);
    List<Name> matches(String target, String latestInput);
    AgentTaskSnapshot definition(String id);
}
