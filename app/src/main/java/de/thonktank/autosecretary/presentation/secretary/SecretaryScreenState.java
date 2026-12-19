package de.thonktank.autosecretary.presentation.secretary;

import de.thonktank.autosecretary.domain.model.AgentTaskChangeSet;
import de.thonktank.autosecretary.agent.AgentConversationStore.Message;
import de.thonktank.autosecretary.agent.AssistantReview;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SecretaryScreenState {
    public final List<Message> messages;
    public final boolean hasOlderMessages;
    public final boolean loadingOlderMessages;
    public final AgentTaskChangeSet pendingProposal;
    public final AssistantReview review;
    public final String progress;
    public final boolean sending;
    public final String error;

    public SecretaryScreenState(List<Message> messages,
                                AgentTaskChangeSet pendingProposal,
                                boolean sending, String error) {
        this(immutableMessages(messages), false, false, pendingProposal,
                sending, error, null, "");
    }

    private SecretaryScreenState(List<Message> messages,
                                 boolean hasOlderMessages, boolean loadingOlderMessages,
                                 AgentTaskChangeSet pendingProposal, boolean sending, String error,
                                 AssistantReview review, String progress) {
        this.review = review;
        this.progress = progress;
        this.messages = messages;
        this.hasOlderMessages = hasOlderMessages;
        this.loadingOlderMessages = loadingOlderMessages;
        this.pendingProposal = pendingProposal;
        this.sending = sending;
        this.error = error == null ? "" : error;
    }

    public static SecretaryScreenState empty() {
        return new SecretaryScreenState(Collections.emptyList(),
                null, false, "");
    }

    SecretaryScreenState withSending() {
        return new SecretaryScreenState(messages, hasOlderMessages,
                loadingOlderMessages, pendingProposal, true, "", review, "");
    }

    SecretaryScreenState withDetails(AgentTaskChangeSet proposal, String error,
                                     boolean sending) {
        return new SecretaryScreenState(messages, hasOlderMessages,
                loadingOlderMessages, proposal, sending, error, review, "");
    }

    SecretaryScreenState withReview(AssistantReview review, String progress) {
        return new SecretaryScreenState(messages, hasOlderMessages,
                loadingOlderMessages, pendingProposal, sending, error, review, progress);
    }

    SecretaryScreenState withMessages(List<Message> messages, boolean hasOlder,
                                      boolean loadingOlder) {
        return new SecretaryScreenState(immutableMessages(messages), hasOlder,
                loadingOlder, pendingProposal, sending, error, review, progress);
    }

    SecretaryScreenState withLoadingOlder(boolean value, String error) {
        return new SecretaryScreenState(messages, hasOlderMessages,
                value, pendingProposal, sending, error, review, progress);
    }

    SecretaryScreenState withError(String error) {
        return new SecretaryScreenState(messages, hasOlderMessages,
                loadingOlderMessages, pendingProposal, sending, error, review, progress);
    }

    private static List<Message> immutableMessages(List<Message> messages) {
        return Collections.unmodifiableList(new ArrayList<>(messages));
    }
}
