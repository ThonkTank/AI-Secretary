package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.agent.*;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.secretary.SecretaryViewModel;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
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
    private AppDatabase database;
    private ApplicationUseCaseComposition app;
    private SecretaryViewModel viewModel;
    private RoomAgentConversationStore conversation;
    private int ids;
    private boolean failFirst;

    @Before public void setup() throws Exception {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
                AppDatabase.class).allowMainThreadQueries().build();
        Clock clock = new Clock() {
            public LocalDate today() { return LocalDate.of(2026, 10, 7); }
            public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock,
                () -> "domain-" + ++ids, ComboPolicySource.defaults());
        conversation = new RoomAgentConversationStore(database);
        AgentJsonCodec codec = new AgentJsonCodec();
        AgentTaskChangeSet proposal = new AgentTaskChangeSet("proposal-1", "Morgenroutine anlegen",
                List.of(AgentTaskOperation.create(TaskDefinition.basic("Morgenroutine",
                        TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Wasser trinken")))));
        String response = new JSONObject().put("contractVersion", 1)
                .put("message", "Ich habe einen Vorschlag vorbereitet.")
                .put("proposal", new JSONObject(codec.proposal(proposal))).toString();
        viewModel = new SecretaryViewModel(conversation, app.catalog,
                new FixedConnection(), (connection, request) -> {
                    if (failFirst) {
                        failFirst = false;
                        throw new java.io.IOException("offline");
                    }
                    return response;
                }, codec,
                () -> "message-" + ++ids, new SilentLogger(),
                Executors.newSingleThreadExecutor(runnable -> {
                    Thread thread = new Thread(runnable, "secretary-test");
                    thread.setDaemon(true);
                    return thread;
                }));
        await(() -> viewModel.state().getValue().configured);
    }

    @After public void close() {
        database.close();
    }

    @Test public void proposalIsReadOnlyUntilConfirmedThenAppliesAtomically() throws Exception {
        viewModel.send("Lege mir eine Morgenroutine an", LocalDate.of(2026, 10, 7),
                de.thonktank.autosecretary.presentation.today.TodayUiModel.empty());
        await(() -> viewModel.state().getValue().pendingProposal != null);
        assertEquals(0, app.catalog.loadAgentTaskCatalog.execute().size());
        assertEquals(2, viewModel.state().getValue().messages.size());

        viewModel.confirm("proposal-1");
        await(() -> viewModel.state().getValue().pendingProposal == null
                && viewModel.state().getValue().messages.size() == 3);
        assertEquals(1, app.catalog.loadAgentTaskCatalog.execute().size());
        assertEquals("Morgenroutine", app.catalog.loadAgentTaskCatalog.execute()
                .get(0).definition.title);
    }

    @Test public void rejectionSurvivesAnotherConfirmationAttempt() throws Exception {
        viewModel.send("Routine", LocalDate.of(2026, 10, 7),
                de.thonktank.autosecretary.presentation.today.TodayUiModel.empty());
        await(() -> viewModel.state().getValue().pendingProposal != null);
        viewModel.reject("proposal-1");
        await(() -> conversation.messages().size() == 3 && !viewModel.state().getValue().sending);
        viewModel.confirm("proposal-1");
        await(() -> !viewModel.state().getValue().error.isEmpty());
        assertEquals("REJECTED", conversation.proposal("proposal-1").status);
        assertEquals(3, conversation.messages().size());
        assertTrue(app.catalog.loadAgentTaskCatalog.execute().isEmpty());
    }

    @Test public void retryCompletesThePersistedTurnWithoutDuplicatingTheQuestion() throws Exception {
        failFirst = true;
        LocalDate date = LocalDate.of(2026, 10, 7);
        var today = de.thonktank.autosecretary.presentation.today.TodayUiModel.empty();
        viewModel.send("Routine", date, today);
        await(() -> !viewModel.state().getValue().error.isEmpty());
        var question = conversation.messages().get(0);
        viewModel.retry(question.id, date, today);
        await(() -> viewModel.state().getValue().pendingProposal != null);
        assertEquals(2, conversation.messages().size());
        assertEquals(question.id, conversation.messages().get(0).id);
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long limit = System.currentTimeMillis() + 5_000;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < limit)
            Thread.sleep(10);
        assertTrue("Timed out waiting for state", condition.getAsBoolean());
    }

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
