package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.domain.transaction.TransactionRunner;
import de.thonktank.autosecretary.data.local.AgentDao;
import de.thonktank.autosecretary.data.local.AgentMessageEntity;
import de.thonktank.autosecretary.data.local.AgentProposalEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

public final class RoomAgentConversationStore implements AgentConversationStore {
    private final AgentDao dao;
    private final TransactionRunner transactions;

    public RoomAgentConversationStore(AppDatabase database, TransactionRunner transactions) {
        this.transactions = transactions;
        this.dao = database.agent();
    }

    @Override public <T> T transact(Callable<T> change) {
        return transactions.inTransaction(() -> {
            try {
                return change.call();
            } catch (RuntimeException failure) {
                throw failure;
            } catch (Exception failure) {
                throw new IllegalStateException("Conversation transaction failed", failure);
            }
        });
    }

    @Override public List<Message> latestMessages(int limit) {
        return chronological(dao.latestMessages(limit));
    }

    @Override public List<Message> olderMessages(long beforeSequence, int limit) {
        return chronological(dao.olderMessages(beforeSequence, limit));
    }

    private static List<Message> chronological(List<AgentMessageEntity> newestFirst) {
        List<Message> result = new ArrayList<>(newestFirst.size());
        for (int i = newestFirst.size() - 1; i >= 0; i--)
            result.add(message(newestFirst.get(i)));
        return result;
    }

    private static Message message(AgentMessageEntity value) {
        return new Message(value.id, value.sequence, value.role, value.body, value.createdAtEpochMillis);
    }

    @Override public Message appendMessage(String id, String role, String body, long createdAt) {
        return message(dao.appendTurnMessage(id, role, body, createdAt, null));
    }

    @Override public Proposal pendingProposal() { return proposal(dao.firstPendingProposal()); }

    @Override public Proposal proposal(String id) { return proposal(dao.proposal(id)); }

    private Proposal proposal(AgentProposalEntity value) {
        return value == null ? null : new Proposal(value.id, value.status, value.payloadJson);
    }

    @Override public Message appendReply(String questionId, String messageId, String body,
                                         String proposalId, String payload, long createdAt) {
        return transact(() -> {
            if (!questionId.equals(dao.latestMessageId())) return null;
            AgentProposalEntity proposal = proposalId == null ? null :
                    new AgentProposalEntity(proposalId, messageId, "PENDING", payload, createdAt, 0);
            return message(dao.appendTurnMessage(messageId, "assistant", body, createdAt, proposal));
        });
    }

    @Override public boolean resolve(String id, String status, long resolvedAt) {
        return dao.resolveProposal(id, status, resolvedAt) == 1;
    }

    @Override public boolean replaceDraft(String id, String expected, String payload) {
        return dao.replaceDraft(id, expected, payload) == 1;
    }
}
