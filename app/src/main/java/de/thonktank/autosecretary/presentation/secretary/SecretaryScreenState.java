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
    public final boolean hasOlderMessages;
    public final boolean loadingOlderMessages;
    public final AgentTaskChangeSet pendingProposal;
    public final boolean sending;
    public final String error;

    public SecretaryScreenState(boolean configured, String endpoint,
                                List<Message> messages,
                                AgentTaskChangeSet pendingProposal,
                                boolean sending, String error) {
        this(configured, endpoint, immutableMessages(messages), false, false, pendingProposal,
                sending, error);
    }

    private SecretaryScreenState(boolean configured, String endpoint, List<Message> messages,
                                 boolean hasOlderMessages, boolean loadingOlderMessages,
                                 AgentTaskChangeSet pendingProposal, boolean sending, String error) {
        this.configured = configured;
        this.endpoint = endpoint == null ? "" : endpoint;
        this.messages = messages;
        this.hasOlderMessages = hasOlderMessages;
        this.loadingOlderMessages = loadingOlderMessages;
        this.pendingProposal = pendingProposal;
        this.sending = sending;
        this.error = error == null ? "" : error;
    }

    public static SecretaryScreenState empty(boolean configured, String endpoint) {
        return new SecretaryScreenState(configured, endpoint, Collections.emptyList(),
                null, false, "");
    }

    SecretaryScreenState withSending() {
        return new SecretaryScreenState(configured, endpoint, messages, hasOlderMessages,
                loadingOlderMessages, pendingProposal, true, "");
    }

    SecretaryScreenState withDetails(String endpoint, AgentTaskChangeSet proposal, String error,
                                     boolean sending) {
        return new SecretaryScreenState(!endpoint.isEmpty(), endpoint, messages, hasOlderMessages,
                loadingOlderMessages, proposal, sending, error);
    }

    SecretaryScreenState withMessages(List<Message> messages, boolean hasOlder,
                                      boolean loadingOlder) {
        return new SecretaryScreenState(configured, endpoint, immutableMessages(messages), hasOlder,
                loadingOlder, pendingProposal, sending, error);
    }

    SecretaryScreenState withLoadingOlder(boolean value, String error) {
        return new SecretaryScreenState(configured, endpoint, messages, hasOlderMessages,
                value, pendingProposal, sending, error);
    }

    SecretaryScreenState withError(String error) {
        return new SecretaryScreenState(configured, endpoint, messages, hasOlderMessages,
                loadingOlderMessages, pendingProposal, sending, error);
    }

    private static List<Message> immutableMessages(List<Message> messages) {
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }
}
