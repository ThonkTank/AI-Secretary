package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.agent.*;
import de.thonktank.autosecretary.data.local.AgentMessageEntity;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.secretary.SecretaryViewModel;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class SecretaryViewModelRobolectricTest {
    private static final LocalDate DATE = LocalDate.of(2026, 10, 7);
    private static final String LATEST = "SELECT * FROM agent_messages ORDER BY sequence DESC LIMIT ?";
    private static final String OLDER = "SELECT * FROM agent_messages WHERE sequence < ? ORDER BY sequence DESC LIMIT ?";
    private AppDatabase database;
    private ApplicationUseCaseComposition app;
    private SecretaryViewModel viewModel;
    private RoomAgentConversationStore conversation;
    private ExecutorService worker;
    private int ids;
    private boolean failFirst;
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private final List<MessageQuery> messageQueries = new CopyOnWriteArrayList<>();

    @Before public void setup() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
                AppDatabase.class).allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    if (sql.startsWith("SELECT * FROM agent_messages"))
                        messageQueries.add(new MessageQuery(sql, new ArrayList<>(args)));
                }, Runnable::run).build();
        Clock clock = new Clock() {
            public LocalDate today() { return DATE; }
            public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock,
                () -> "domain-" + ++ids, ComboPolicySource.defaults());
        conversation = new RoomAgentConversationStore(database);
    }

    private void startViewModel() throws Exception {
        AgentJsonCodec codec = new AgentJsonCodec();
        AgentTaskChangeSet proposal = new AgentTaskChangeSet("proposal-1", "Morgenroutine anlegen",
                List.of(AgentTaskOperation.create(TaskDefinition.basic("Morgenroutine",
                        TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Wasser trinken")))));
        String response = new JSONObject().put("contractVersion", 1)
                .put("message", "Ich habe einen Vorschlag vorbereitet.")
                .put("proposal", new JSONObject(codec.proposal(proposal))).toString();
        worker = Executors.newSingleThreadExecutor();
        viewModel = new SecretaryViewModel(conversation, app.catalog,
                new FixedConnection(), (connection, request) -> {
                    requests.add(request);
                    if (failFirst) {
                        failFirst = false;
                        throw new java.io.IOException("offline");
                    }
                    return response;
                }, codec,
                () -> "message-" + ++ids, new SilentLogger(), worker);
        awaitIdle();
        assertTrue(viewModel.state().getValue().configured);
    }

    @After public void close() {
        if (worker != null) worker.shutdownNow();
        database.close();
    }

    @Test public void proposalIsReadOnlyUntilConfirmedThenAppliesAtomically() throws Exception {
        startViewModel();
        viewModel.send("Lege mir eine Morgenroutine an", DATE, TodayUiModel.empty());
        awaitIdle();
        assertNotNull(viewModel.state().getValue().pendingProposal);
        assertEquals(0, app.catalog.loadAgentTaskCatalog.execute().size());
        assertEquals(2, viewModel.state().getValue().messages.size());

        viewModel.confirm("proposal-1");
        awaitIdle();
        assertNull(viewModel.state().getValue().pendingProposal);
        assertEquals(3, viewModel.state().getValue().messages.size());
        assertEquals(1, app.catalog.loadAgentTaskCatalog.execute().size());
        assertEquals("Morgenroutine", app.catalog.loadAgentTaskCatalog.execute()
                .get(0).definition.title);
    }

    @Test public void rejectionSurvivesAnotherConfirmationAttempt() throws Exception {
        startViewModel();
        viewModel.send("Routine", DATE, TodayUiModel.empty());
        awaitIdle();
        assertNotNull(viewModel.state().getValue().pendingProposal);
        viewModel.reject("proposal-1");
        awaitIdle();
        viewModel.confirm("proposal-1");
        awaitIdle();
        assertFalse(viewModel.state().getValue().error.isEmpty());
        assertEquals("REJECTED", conversation.proposal("proposal-1").status);
        assertEquals(3, conversation.latestMessages(4).size());
        assertTrue(app.catalog.loadAgentTaskCatalog.execute().isEmpty());
    }

    @Test public void longHistoryPagesInOrderAndRetriesUseOneBoundedContextRead() throws Exception {
        database.runInTransaction(() -> {
            for (int i = 1; i <= 10_000; i++)
                database.agent().insertMessage(new AgentMessageEntity("seed-" + i, i,
                        i % 2 == 0 ? "assistant" : "user", "Nachricht " + i, 10_000 - i));
        });
        startViewModel();
        assertReads(new MessageQuery(LATEST, List.of(41L)));
        assertTrue(viewModel.state().getValue().hasOlderMessages);
        assertVisibleSequence(9_961, 10_000);

        viewModel.loadOlderMessages();
        awaitIdle();
        assertReads(new MessageQuery(OLDER, List.of(9_961L, 41L)));
        assertVisibleSequence(9_921, 10_000);

        failFirst = true;
        viewModel.send("Routine", DATE, TodayUiModel.empty());
        awaitIdle();
        assertReads(new MessageQuery(LATEST, List.of(20L)));
        assertFalse(viewModel.state().getValue().error.isEmpty());
        assertVisibleSequence(9_921, 10_001);
        var question = viewModel.state().getValue().messages.get(80);

        viewModel.retry(question.id, DATE, TodayUiModel.empty());
        awaitIdle();
        assertReads(new MessageQuery(LATEST, List.of(20L)));
        assertNotNull(viewModel.state().getValue().pendingProposal);
        assertVisibleSequence(9_921, 10_002);
        assertEquals(question.id, viewModel.state().getValue().messages.get(80).id);
        assertEquals(2, requests.size());
        assertEquals(requests.get(0), requests.get(1));
        var history = new JSONObject(requests.get(1)).getJSONArray("messages");
        assertEquals(20, history.length());
        for (int i = 0; i < 19; i++)
            assertEquals("Nachricht " + (9982 + i), history.getJSONObject(i).getString("content"));
        assertTrue(history.getJSONObject(19).getString("content").startsWith("Routine\n\n"));

        viewModel.retry(question.id, DATE, TodayUiModel.empty());
        awaitIdle();
        assertReads(new MessageQuery(LATEST, List.of(20L)));
        assertEquals(2, requests.size());
        assertVisibleSequence(9_921, 10_002);

        for (long cursor = 9_921; cursor > 1; cursor -= 40) {
            viewModel.loadOlderMessages();
            awaitIdle();
            assertReads(new MessageQuery(OLDER, List.of(cursor, 41L)));
        }
        assertFalse(viewModel.state().getValue().hasOlderMessages);
        assertVisibleSequence(1, 10_002);
        viewModel.loadOlderMessages();
        awaitIdle();
        assertTrue(messageQueries.isEmpty());
    }

    private void awaitIdle() throws Exception {
        worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
    }

    private void assertVisibleSequence(long first, long last) {
        var messages = viewModel.state().getValue().messages;
        assertEquals(last - first + 1, messages.size());
        for (int i = 0; i < messages.size(); i++) assertEquals(first + i, messages.get(i).sequence);
    }

    private void assertReads(MessageQuery expected) {
        assertEquals(List.of(expected), messageQueries);
        messageQueries.clear();
        try (var cursor = database.getOpenHelper().getReadableDatabase().query(
                "EXPLAIN QUERY PLAN " + expected.sql, expected.args.toArray())) {
            assertTrue(cursor.moveToFirst());
            String plan = cursor.getString(3);
            assertTrue(plan, plan.contains("index_agent_messages_sequence"));
            assertFalse(cursor.moveToNext());
        }
    }

    private record MessageQuery(String sql, List<Object> args) {}

    private static final class FixedConnection implements AgentConnectionStore {
        public String endpoint() { return "https://agent.example"; }
        public Connection connection() { return new Connection(endpoint(), "x".repeat(20)); }
        public void save(String endpoint, String token) { }
    }

    private static final class SilentLogger implements AppLogger {
        public void info(String tag, String message) { }
        public void error(String tag, String message, Throwable error) { }
    }
}
