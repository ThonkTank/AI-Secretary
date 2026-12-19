package de.thonktank.autosecretary.agent;

import java.util.List;
import java.util.concurrent.Callable;

public interface AgentConversationStore {
    final class Message {
        public final String id;
        public final long sequence;
        public final String role;
        public final String body;
        public final long createdAtEpochMillis;

        public Message(String id, long sequence, String role, String body, long createdAtEpochMillis) {
            this.id = id;
            this.sequence = sequence;
            this.role = role;
            this.body = body;
            this.createdAtEpochMillis = createdAtEpochMillis;
        }
    }

    final class Proposal {
        public final String id;
        public final String status;
        public final String payloadJson;

        public Proposal(String id, String status, String payloadJson) {
            this.id = id;
            this.status = status;
            this.payloadJson = payloadJson;
        }
    }

    <T> T transact(Callable<T> change);
    /** Returns at most limit messages, oldest first. */
    List<Message> latestMessages(int limit);
    /** Returns at most limit messages strictly before the cursor, oldest first. */
    List<Message> olderMessages(long beforeSequence, int limit);
    Message appendMessage(String id, String role, String body, long createdAtEpochMillis);
    Proposal pendingProposal();
    Proposal proposal(String id);
    /** Appends a reply only if its question is still the newest message. */
    Message appendReply(String questionId, String messageId, String body, String proposalId,
                        String payloadJson, long createdAt);
    boolean resolve(String id, String status, long resolvedAt);
    default boolean replaceDraft(String id, String expected, String payload) { return false; }
}
