package de.thonktank.autosecretary.agent;

import java.util.List;

public interface AgentConversationStore {
    final class Message {
        public final String id;
        public final String role;
        public final String body;
        public final long createdAtEpochMillis;

        public Message(String id, String role, String body, long createdAtEpochMillis) {
            this.id = id;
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

    String transact(java.util.concurrent.Callable<String> change);
    List<Message> messages();
    void appendMessage(String id, String role, String body, long createdAtEpochMillis);
    Proposal pendingProposal();
    Proposal proposal(String id);
    void appendReply(String messageId, String body, String proposalId, String payloadJson, long createdAt);
    boolean resolve(String id, String status, long resolvedAt);
}
