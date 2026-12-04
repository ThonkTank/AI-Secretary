package de.thonktank.autosecretary.agent;

import java.io.IOException;
import java.util.List;
import java.util.function.Supplier;

/** Generates one reply from a local conversation snapshot. */
public interface AgentInference {
    String turn(List<AgentConversationStore.Message> history, Supplier<AssistantDay> day) throws IOException;
}
