package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.data.local.AgentDao;
import de.thonktank.autosecretary.data.local.AgentMessageEntity;
import de.thonktank.autosecretary.data.local.AgentProposalEntity;
import java.util.ArrayList;
import java.util.List;

public final class RoomAgentConversationStore implements AgentConversationStore {
    private final AgentDao dao;

    private final de.thonktank.autosecretary.AppDatabase database;

    public RoomAgentConversationStore(de.thonktank.autosecretary.AppDatabase database) {
        this.database = database;
        this.dao = database.agent();
    }

    @Override public String transact(java.util.concurrent.Callable<String> change) {
        return database.runInTransaction(change);
    }

    @Override public List<Message> messages() {
        List<Message> result = new ArrayList<>();
        for (AgentMessageEntity value : dao.messages())
            result.add(new Message(value.id, value.role, value.body, value.createdAtEpochMillis));
        return result;
    }

    @Override public void appendMessage(String id, String role, String body, long createdAt) {
        dao.appendTurnMessage(id, role, body, createdAt, null);
    }

    @Override public Proposal pendingProposal() { return proposal(dao.firstPendingProposal()); }

    @Override public Proposal proposal(String id) { return proposal(dao.proposal(id)); }

    private Proposal proposal(AgentProposalEntity value) {
        return value == null ? null : new Proposal(value.id, value.status, value.payloadJson);
    }

    @Override public void appendReply(String messageId, String body, String proposalId, String payload, long createdAt) {
        AgentProposalEntity proposal = proposalId == null ? null :
                new AgentProposalEntity(proposalId, messageId, "PENDING", payload, createdAt, 0);
        dao.appendTurnMessage(messageId, "assistant", body, createdAt, proposal);
    }

    @Override public boolean resolve(String id, String status, long resolvedAt) {
        return dao.resolveProposal(id, status, resolvedAt) == 1;
    }
}
