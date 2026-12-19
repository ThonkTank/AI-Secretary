package de.thonktank.autosecretary.data.local;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Transaction;

import java.util.List;

@Dao
public interface AgentDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertMessage(AgentMessageEntity message);

    @Query("SELECT * FROM agent_messages ORDER BY sequence DESC LIMIT :limit")
    List<AgentMessageEntity> latestMessages(int limit);

    @Query("SELECT * FROM agent_messages WHERE sequence < :beforeSequence ORDER BY sequence DESC LIMIT :limit")
    List<AgentMessageEntity> olderMessages(long beforeSequence, int limit);

    @Query("SELECT id FROM agent_messages ORDER BY sequence DESC LIMIT 1")
    String latestMessageId();

    @Query("SELECT COALESCE(MAX(sequence), 0) + 1 FROM agent_messages")
    long nextMessageSequence();

    @Insert(onConflict = OnConflictStrategy.ABORT)
    void insertProposal(AgentProposalEntity proposal);

    @Query("SELECT * FROM agent_proposals ORDER BY createdAtEpochMillis, id")
    List<AgentProposalEntity> proposals();

    @Query("SELECT * FROM agent_proposals WHERE status='PENDING' ORDER BY createdAtEpochMillis, id LIMIT 1")
    AgentProposalEntity firstPendingProposal();

    @Transaction
    default AgentMessageEntity appendTurnMessage(String id, String role, String body, long createdAt,
                                                 AgentProposalEntity proposal) {
        AgentMessageEntity message = new AgentMessageEntity(id, nextMessageSequence(), role, body, createdAt);
        insertMessage(message);
        if (proposal != null) insertProposal(proposal);
        return message;
    }

    @Query("SELECT * FROM agent_proposals WHERE id=:id LIMIT 1")
    AgentProposalEntity proposal(String id);

    @Query("UPDATE agent_proposals SET payloadJson=:payload WHERE id=:id AND status='PENDING' AND payloadJson=:expected")
    int replaceDraft(String id, String expected, String payload);

    @Query("UPDATE agent_proposals SET status=:status, resolvedAtEpochMillis=:resolvedAt "
            + "WHERE id=:id AND status='PENDING'")
    int resolveProposal(String id, String status, long resolvedAt);

    @Query("DELETE FROM agent_proposals") void clearProposals();
    @Query("DELETE FROM agent_messages") void clearMessages();
}
