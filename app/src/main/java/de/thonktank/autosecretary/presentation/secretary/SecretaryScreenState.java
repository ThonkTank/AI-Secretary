package de.thonktank.autosecretary.presentation.secretary;

import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.agent.AgentConversationStore.Message;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SecretaryScreenState {
    public final boolean configured;
    public final String endpoint;
    public final List<Message> messages;
    public final AgentTaskChangeSet pendingProposal;
    public final boolean sending;
    public final String error;

    public SecretaryScreenState(boolean configured, String endpoint,
                                List<Message> messages,
                                AgentTaskChangeSet pendingProposal,
                                boolean sending, String error) {
        this.configured = configured;
        this.endpoint = endpoint == null ? "" : endpoint;
        this.messages = Collections.unmodifiableList(new ArrayList<>(messages));
        this.pendingProposal = pendingProposal;
        this.sending = sending;
        this.error = error == null ? "" : error;
    }

    public static SecretaryScreenState empty(boolean configured, String endpoint) {
        return new SecretaryScreenState(configured, endpoint, Collections.emptyList(),
                null, false, "");
    }

    public SecretaryScreenState withSending(boolean value) {
        return new SecretaryScreenState(configured, endpoint, messages, pendingProposal,
                value, "");
    }
}
