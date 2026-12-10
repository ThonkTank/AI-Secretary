package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.agent.*;
import de.thonktank.autosecretary.data.local.AgentMessageEntity;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.secretary.SecretaryViewModel;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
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
    private volatile LocalDate currentDay = DATE;
    private int ids;
    private int dashboardReads;
    private boolean failFirst;
    private boolean failNextOlderRead;
    private boolean failNextProposalRead;
    private final List<List<String>> requests = new CopyOnWriteArrayList<>();
    private final List<MessageQuery> messageQueries = new CopyOnWriteArrayList<>();

    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Before public void setup() {
        connect(Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class));
    }

    private void connect(RoomDatabase.Builder<AppDatabase> builder) {
        database = builder.allowMainThreadQueries()
                .setQueryCallback((sql, args) -> {
                    if (sql.equalsIgnoreCase("SELECT * FROM tasks")) dashboardReads++;
                    if (sql.startsWith("SELECT * FROM agent_messages"))
                        messageQueries.add(new MessageQuery(sql, new ArrayList<>(args)));
                }, Runnable::run).build();
        Clock clock = new Clock() {
            public LocalDate today() { return currentDay; }
            public LocalTime time() { return LocalTime.NOON; }
        };
        app = new ApplicationUseCaseComposition(database, clock,
                () -> "domain-" + ++ids, ComboPolicySource.defaults());
        conversation = new RoomAgentConversationStore(database, app.transactions);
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
        viewModel = new SecretaryViewModel(new FaultingConversationStore(), app.catalog, app.today.loadDashboard,
                (history, day) -> {
                    requests.add(history.stream().map(message -> message.body).toList());
                    if (failFirst) {
                        failFirst = false;
                        throw new java.io.IOException("offline");
                    }
                    return response;
                }, codec,
                () -> "message-" + ++ids, new SilentLogger(), worker);
        awaitIdle();
    }

    private void startDayViewModel() throws Exception {
        worker = Executors.newSingleThreadExecutor();
        AgentInference inference = new BundledAssistant(ApplicationProvider.getApplicationContext(),
                new RoomAssistantTaskLookup(database.catalog(), app.catalog.loadAgentTaskCatalog));
        viewModel = new SecretaryViewModel(conversation, app.catalog, app.today.loadDashboard,
                inference, new AgentJsonCodec(), () -> "message-" + ++ids, new SilentLogger(), worker);
        awaitIdle();
    }

    @Test public void directTodayQuestionIncludesNewDueDefinitionsWithoutOtherReaders() throws Exception {
        app.catalog.create.execute(TaskDefinition.basic("Morgenroutine",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Wasser trinken")));
        app.catalog.create.execute(TaskDefinition.basic("Abendroutine",
                TaskSlot.EVENING, Recurrence.DAILY, 1, 0, List.of("Lesen", "Aufräumen")));
        assertTrue(AssistantDay.from(app.today.loadDashboard.execute(DATE), DATE, null).items.isEmpty());

        startDayViewModel();
        viewModel.send("Was steht heute noch an?", DATE, null);
        awaitIdle();
        assertDirectAnswerMatchesPreparedQueue(DATE);
    }

    @Test public void queuedTodayQuestionUsesDayAtActualReadAfterMidnight() throws Exception {
        TaskId task = app.catalog.create.execute(TaskDefinition.basic("Tagesroutine",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        app.today.materializeDue.execute();
        RoomRepositoryFixture repository = new RoomRepositoryFixture(database);
        Occurrence previous = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertNotNull(previous);
        app.today.complete.execute(previous.id);
        assertTrue(AssistantDay.from(app.today.loadDashboard.execute(DATE), DATE, null).items.isEmpty());

        startDayViewModel();
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        var barrier = worker.submit(() -> {
            entered.countDown();
            try {
                assertTrue("Worker barrier timed out", release.await(10, TimeUnit.SECONDS));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            }
        });
        try {
            assertTrue(entered.await(10, TimeUnit.SECONDS));
            viewModel.send("Was steht heute noch an?", DATE, "OCCURRENCE:" + previous.id);
            currentDay = DATE.plusDays(1);
        } finally {
            release.countDown();
        }
        barrier.get(10, TimeUnit.SECONDS);
        awaitIdle();
        assertDirectAnswerMatchesPreparedQueue(currentDay);
        Occurrence next = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertNotNull(next);
        assertEquals(currentDay, next.scheduledOn);
        assertNotEquals(previous.id, next.id);
    }

    private void assertDirectAnswerMatchesPreparedQueue(LocalDate date) {
        var state = viewModel.state().getValue();
        assertFalse(state.sending);
        assertTrue(state.error, state.error.isEmpty());
        assertEquals(2, state.messages.size());
        String actual = state.messages.get(1).body;
        AssistantDay beforeReference = AssistantDay.from(app.today.loadDashboard.execute(date), date, null);

        // Only after capturing the isolated chat reply, establish the reference with the
        // existing application use cases in their normal preparation order.
        app.today.settlePreviousPartialOccurrences.execute();
        app.today.materializeDue.execute();
        app.today.applyComboDecay.execute();
        app.flows.activateReadyFlows.execute();
        AssistantDay expected = AssistantDay.from(app.today.loadDashboard.execute(date), date, null);
        assertFalse("Fixture must have open tasks after preparation", expected.items.isEmpty());
        StringBuilder answer = new StringBuilder("Heute ist noch offen:");
        for (AssistantDay.Item item : expected.items) {
            answer.append("\n• ").append(item.title);
            if (!item.openSteps.isEmpty()) answer.append(" · ").append(String.join(", ", item.openSteps));
        }
        assertEquals(answer.toString(), actual);
        assertEquals(expected.items.stream().map(item -> item.key).toList(),
                beforeReference.items.stream().map(item -> item.key).toList());
    }

    @After public void close() {
        if (worker != null) worker.shutdownNow();
        database.close();
    }

    @Test public void proposalIsReadOnlyUntilConfirmedThenAppliesAtomically() throws Exception {
        startViewModel();
        viewModel.send("Lege mir eine Morgenroutine an", DATE, null);
        awaitIdle();
        assertNotNull(viewModel.state().getValue().pendingProposal);
        assertEquals(0, dashboardReads);
        assertEquals(0, app.catalog.loadTaskCatalog.execute().items.size());
        assertEquals(2, viewModel.state().getValue().messages.size());

        viewModel.confirm("proposal-1");
        awaitIdle();
        assertNull(viewModel.state().getValue().pendingProposal);
        assertEquals(3, viewModel.state().getValue().messages.size());
        assertEquals(1, app.catalog.loadTaskCatalog.execute().items.size());
        assertEquals("Morgenroutine", app.catalog.loadTaskCatalog.execute().items
                .get(0).task.title);
    }

    @Test public void rejectionSurvivesAnotherConfirmationAttempt() throws Exception {
        startViewModel();
        viewModel.send("Routine", DATE, null);
        awaitIdle();
        assertNotNull(viewModel.state().getValue().pendingProposal);
        viewModel.reject("proposal-1");
        awaitIdle();
        viewModel.confirm("proposal-1");
        awaitIdle();
        assertFalse(viewModel.state().getValue().error.isEmpty());
        assertEquals("REJECTED", conversation.proposal("proposal-1").status);
        assertEquals(3, conversation.latestMessages(4).size());
        assertTrue(app.catalog.loadTaskCatalog.execute().items.isEmpty());
    }

    @Test public void previouslyStoredRenameSurvivesReopeningAndReplaysOnce() throws Exception {
        restoreBaselineProposal("rename");
        startViewModel();
        AgentTaskChangeSet pending = viewModel.state().getValue().pendingProposal;
        assertEquals("legacy-rename", pending.id);
        viewModel.confirm(pending.id);
        awaitIdle();
        assertEquals("APPLIED", conversation.proposal(pending.id).status);
        TaskDefinition edited = app.catalog.loadAgentTaskCatalog.execute(List.of(TaskId.of("domain-1")))
                .get(0).definition;
        assertEquals("Abendlektüre", edited.title);
        assertEquals(Integer.valueOf(2), edited.remainingCount);
        assertEquals("bookmark", edited.steps.get(0).id);
        assertEquals("Bibliothek", edited.note);
        assertEquals("Lesezeichen", edited.steps.get(0).note);

        reopenProposalDatabase();
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(pending).status);
        assertEquals("APPLIED", conversation.proposal(pending.id).status);
        assertEquals(3, conversation.latestMessages(10).size());
    }

    @Test public void previouslyStoredDeleteSurvivesReopeningAndReplaysOnce() throws Exception {
        restoreBaselineProposal("delete");
        startViewModel();
        AgentTaskChangeSet pending = viewModel.state().getValue().pendingProposal;
        assertEquals("legacy-delete", pending.id);
        viewModel.confirm(pending.id);
        awaitIdle();
        assertEquals("APPLIED", conversation.proposal(pending.id).status);
        assertTrue(app.catalog.loadTaskCatalog.execute().items.isEmpty());

        reopenProposalDatabase();
        assertEquals(AgentTaskChangeResult.Status.APPLIED, app.catalog.applyAgentTaskChangeSet.execute(pending).status);
        assertEquals("APPLIED", conversation.proposal(pending.id).status);
        assertEquals(3, conversation.latestMessages(10).size());
    }

    @Test public void changedCounterMakesAPreviouslyStoredDeleteStale() throws Exception {
        restoreBaselineProposal("delete");
        app.today.materializeDue.execute();
        startViewModel();
        viewModel.confirm("legacy-delete");
        awaitIdle();
        assertEquals("STALE", conversation.proposal("legacy-delete").status);
        assertEquals(Integer.valueOf(1), app.catalog.loadTaskCatalog.execute().items.get(0).task.remainingCount);
    }

    private void reopenProposalDatabase() {
        database.close();
        File file = new File(files.getRoot(), "proposals.db");
        connect(Room.databaseBuilder(ApplicationProvider.getApplicationContext(),
                AppDatabase.class, file.getAbsolutePath()));
    }

    // Payloads and fingerprints captured from the supported 0.2.226 prompt and storage codec.
    private void restoreBaselineProposal(String operation) throws Exception {
        reopenProposalDatabase();
        var step = new TaskStepDefinition("bookmark", 0, "Kapitel lesen", 0, 0,
                StepPrescription.forAmount(StepAmount.duration(900)), "Lesezeichen", StepActivationKind.SCHEDULED);
        var task = new TaskDefinition("Lesen", 15, TaskSlot.MORNING, Recurrence.DAILY, 1, 0,
                TimeOfDay.MORNING.bit, TaskBoundKind.N_TIMES, null, null, 2, null, "Bibliothek", List.of(step));
        assertEquals(TaskId.of("domain-1"), app.catalog.create.execute(task));
        String id = "legacy-" + operation;
        try (InputStream input = getClass().getResourceAsStream("/agent/0.2.226/" + operation + ".json")) {
            assertNotNull(input);
            String payload = new String(input.readAllBytes(), StandardCharsets.UTF_8).trim();
            conversation.appendMessage("question", "user", "Lesen bearbeiten", 1);
            conversation.appendReply("question", "reply", "Soll ich diese Änderung übernehmen?", id, payload, 2);
        }
        reopenProposalDatabase();
    }

    @Test public void longHistoryPagesInOrderAndRetriesUseOneBoundedContextRead() throws Exception {
        seedHistory(10_000);
        startViewModel();
        assertReads(new MessageQuery(LATEST, List.of(41L)));
        assertTrue(viewModel.state().getValue().hasOlderMessages);
        assertVisibleSequence(9_961, 10_000);

        viewModel.loadOlderMessages();
        awaitIdle();
        assertReads(new MessageQuery(OLDER, List.of(9_961L, 41L)));
        assertVisibleSequence(9_921, 10_000);

        failFirst = true;
        viewModel.send("Routine", DATE, null);
        awaitIdle();
        assertReads(new MessageQuery(LATEST, List.of(20L)));
        assertFalse(viewModel.state().getValue().error.isEmpty());
        assertVisibleSequence(9_921, 10_001);
        var question = viewModel.state().getValue().messages.get(80);

        viewModel.retry(question.id, DATE, null);
        awaitIdle();
        assertReads(new MessageQuery(LATEST, List.of(20L)));
        assertNotNull(viewModel.state().getValue().pendingProposal);
        assertVisibleSequence(9_921, 10_002);
        assertEquals(question.id, viewModel.state().getValue().messages.get(80).id);
        assertEquals(2, requests.size());
        assertEquals(requests.get(0), requests.get(1));
        var history = requests.get(1);
        assertEquals(20, history.size());
        for (int i = 0; i < 19; i++)
            assertEquals("Nachricht " + (9982 + i), history.get(i));
        assertEquals("Routine", history.get(19));

        viewModel.retry(question.id, DATE, null);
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

    @Test public void loadingOlderMessagesCanRecoverFromAReadFailure() throws Exception {
        seedHistory(45);
        startViewModel();
        failNextOlderRead = true;

        viewModel.loadOlderMessages();
        awaitIdle();
        var failed = viewModel.state().getValue();
        assertFalse(failed.loadingOlderMessages);
        assertTrue(failed.hasOlderMessages);
        assertFalse(failed.error.isEmpty());
        assertVisibleSequence(6, 45);

        viewModel.loadOlderMessages();
        awaitIdle();
        var recovered = viewModel.state().getValue();
        assertFalse(recovered.loadingOlderMessages);
        assertFalse(recovered.hasOlderMessages);
        assertTrue(recovered.error.isEmpty());
        assertVisibleSequence(1, 45);
    }

    @Test public void proposalReadFailureKeepsTheTurnAndAllowsARefresh() throws Exception {
        startViewModel();
        failNextProposalRead = true;

        viewModel.send("Routine", DATE, null);
        awaitIdle();
        var failed = viewModel.state().getValue();
        assertFalse(failed.sending);
        assertFalse(failed.error.isEmpty());
        assertEquals(2, failed.messages.size());
        assertNull(failed.pendingProposal);
        assertNotNull(conversation.proposal("proposal-1"));

        viewModel.retry(failed.messages.get(0).id, DATE, null);
        awaitIdle();
        var recovered = viewModel.state().getValue();
        assertTrue(recovered.error.isEmpty());
        assertNotNull(recovered.pendingProposal);
        assertEquals("proposal-1", recovered.pendingProposal.id);
        assertEquals(2, recovered.messages.size());
        assertEquals(1, requests.size());
    }

    private void seedHistory(int count) {
        database.runInTransaction(() -> {
            for (int i = 1; i <= count; i++)
                database.agent().insertMessage(new AgentMessageEntity("seed-" + i, i,
                        i % 2 == 0 ? "assistant" : "user", "Nachricht " + i, count - i));
        });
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

    private final class FaultingConversationStore implements AgentConversationStore {
        @Override public <T> T transact(Callable<T> change) {
            return conversation.transact(change);
        }

        @Override public List<Message> latestMessages(int limit) {
            return conversation.latestMessages(limit);
        }

        @Override public List<Message> olderMessages(long beforeSequence, int limit) {
            if (failNextOlderRead) {
                failNextOlderRead = false;
                throw new IllegalStateException("Older message query unavailable");
            }
            return conversation.olderMessages(beforeSequence, limit);
        }

        @Override public Message appendMessage(String id, String role, String body, long createdAt) {
            return conversation.appendMessage(id, role, body, createdAt);
        }

        @Override public Proposal pendingProposal() {
            if (failNextProposalRead) {
                failNextProposalRead = false;
                throw new IllegalStateException("Pending proposal query unavailable");
            }
            return conversation.pendingProposal();
        }

        @Override public Proposal proposal(String id) {
            return conversation.proposal(id);
        }

        @Override public Message appendReply(String questionId, String messageId, String body,
                                             String proposalId, String payload, long createdAt) {
            return conversation.appendReply(questionId, messageId, body, proposalId, payload, createdAt);
        }

        @Override public boolean resolve(String id, String status, long resolvedAt) {
            return conversation.resolve(id, status, resolvedAt);
        }
    }

    private static final class SilentLogger implements AppLogger {
        public void info(String tag, String message) { }
        public void error(String tag, String message, Throwable error) { }
    }
}
