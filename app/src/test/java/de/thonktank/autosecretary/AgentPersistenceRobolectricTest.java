package de.thonktank.autosecretary;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;

import de.thonktank.autosecretary.agent.RoomAgentConversationStore;
import de.thonktank.autosecretary.data.local.AgentMessageEntity;
import de.thonktank.autosecretary.data.local.AgentProposalEntity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class AgentPersistenceRobolectricTest {
    private AppDatabase database;

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
                AppDatabase.class).allowMainThreadQueries().build();
    }

    @After public void close() { database.close(); }

    @Test public void messagesAndProposalResolutionAreDurable() {
        database.agent().insertMessage(new AgentMessageEntity("message", 1, "USER",
                "Sortiere meine Aufgaben", 100));
        database.agent().insertProposal(new AgentProposalEntity("proposal", "message",
                "PENDING", "{}", 101, 0));

        assertEquals(1, database.agent().latestMessages(2).size());
        assertEquals(1, database.agent().resolveProposal("proposal", "APPLIED", 102));
        assertEquals("APPLIED", database.agent().proposals().get(0).status);
        assertEquals(102, database.agent().proposals().get(0).resolvedAtEpochMillis);

        database.agent().clearProposals();
        database.agent().clearMessages();
        assertEquals(0, database.agent().latestMessages(2).size());
        assertEquals(0, database.agent().proposals().size());
    }

    @Test public void aDelayedReplyCannotDuplicateACompletedTurnOrItsProposal() {
        var store = new RoomAgentConversationStore(database, new de.thonktank.autosecretary.data.local.RoomTransactionRunner(database));
        store.appendMessage("question", "user", "Was steht heute an?", 100);

        assertNotNull(store.appendReply("question", "first", "Die Morgenroutine",
                "proposal-first", "{}", 101));
        assertNull(store.appendReply("question", "delayed", "Andere Antwort",
                "proposal-delayed", "{}", 102));

        assertEquals(2, store.latestMessages(3).size());
        assertEquals("first", store.latestMessages(1).get(0).id);
        assertEquals("proposal-first", store.pendingProposal().id);
        assertNull(store.proposal("proposal-delayed"));
    }
}
