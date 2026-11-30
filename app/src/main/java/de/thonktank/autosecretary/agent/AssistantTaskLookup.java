package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import java.util.List;

/** Lightweight names for prompt selection. Only a selected task needs its editable definition. */
public interface AssistantTaskLookup {
    record Name(String id, String title, String slot) {}
    List<Name> candidates(String question, String latestInput);
    List<Name> matches(String target, String latestInput);
    AgentTaskSnapshot definition(String id);
}
