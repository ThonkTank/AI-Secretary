package de.thonktank.autosecretary;

import static org.junit.Assert.*;

import androidx.lifecycle.ViewModelStore;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.agent.*;
import de.thonktank.autosecretary.data.local.AgentMessageEntity;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.infrastructure.AppLogger;
import de.thonktank.autosecretary.presentation.secretary.SecretaryConversation;
import de.thonktank.autosecretary.presentation.secretary.SecretaryViewModel;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
    private SecretaryConversation owner;
    private ViewModelStore host;
    private Runnable beforePage = () -> {};
    private Runnable beforeDecision = () -> {};
    private boolean failResolution;
    private RoomAgentConversationStore conversation;
    private ExecutorService worker;
    private volatile LocalDate currentDay = DATE;
    private int ids;
    private final RoomTrace trace = RoomTrace.allThreads();
    private boolean failFirst;
    private String response = "Hier ist die Antwort.";
    private Runnable beforeReply = () -> {};
    private boolean failNextOlderRead;
    private boolean failNextProposalRead;
    private final List<List<String>> requests = new CopyOnWriteArrayList<>();

    @Rule public final TemporaryFolder files = new TemporaryFolder();

    @Before public void setup() {
        connect(Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase.class));
    }

    private void connect(RoomDatabase.Builder<AppDatabase> builder) {
        database = builder.allowMainThreadQueries()
                .setQueryCallback(trace, Runnable::run).build();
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
        worker = Executors.newSingleThreadExecutor();
        owner = new SecretaryConversation(new FaultingConversationStore(), app.catalog, app.currentDay(() -> { }),
                (history, day) -> {
                    requests.add(history.stream().map(message -> message.body).toList());
                    beforeReply.run();
                    if (failFirst) {
                        failFirst = false;
                        throw new java.io.IOException("offline");
                    }
                    return response;
                }, codec,
                () -> "message-" + ++ids, new SilentLogger(), worker);
        openHost();
        awaitIdle();
    }

    private void startDayViewModel() throws Exception {
        worker = Executors.newSingleThreadExecutor();
        AgentInference inference = new BundledAssistant(ApplicationProvider.getApplicationContext(),
                new RoomAssistantTaskLookup(database.catalog(), app.catalog.loadAgentTaskCatalog));
        owner = new SecretaryConversation(conversation, app.catalog, app.currentDay(() -> { }),
                inference, new AgentJsonCodec(), () -> "message-" + ++ids, new SilentLogger(), worker);
        openHost();
        awaitIdle();
    }

    private void openHost() {
        host = new ViewModelStore();
        host.put("assistant", new SecretaryViewModel(owner));
    }

    private static class Barrier implements Runnable, AutoCloseable {
        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);
        @Override public void run() {
            entered.countDown();
            try {
                if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Barrier timed out");
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(interrupted);
            }
        }
        void awaitEntry() throws InterruptedException { assertTrue(entered.await(10, TimeUnit.SECONDS)); }
        @Override public void close() { release.countDown(); }
    }

    @Test public void acceptedReplyReachesNextActivityStoreWithoutAnotherRequest() throws Exception {
        startViewModel();
        try (var inference = new Barrier()) {
            beforeReply = inference;
            assertTrue(owner.send("Routine", null));
            inference.awaitEntry();
            host.clear();
            openHost();
            assertVisibleSequence(1, 1);
            var busy = owner.state().getValue();
            assertTrue(busy.sending);
            assertFalse(owner.send("Zweite Nachricht", null));
            owner.retry(busy.messages.get(0).id, null);
        }
        awaitIdle();
        assertEquals(2, conversation.latestMessages(2).size());
        assertVisibleSequence(1, 2);
        assertEquals("assistant", owner.state().getValue().messages.get(1).role);
        assertNull(owner.state().getValue().pendingProposal);
        assertEquals(1, requests.size());
    }

    @Test public void previousProposalCannotDisplaceQuestionDuringHostChange() throws Exception {
        restoreBaselineProposal("rename");
        startViewModel();
        try (var inference = new Barrier()) {
            beforeReply = inference;
            assertTrue(owner.send("Routine", null));
            inference.awaitEntry();
            host.clear();
            openHost();
            owner.confirm("legacy-rename");
            owner.reject("legacy-rename");
            assertEquals("PENDING", conversation.proposal("legacy-rename").status);
        }
        awaitIdle();
        assertVisibleSequence(1, 4);
        assertEquals("PENDING", conversation.proposal("legacy-rename").status);
        assertEquals("assistant", owner.state().getValue().messages.get(3).role);
        try (var decision = new Barrier()) {
            beforeDecision = decision;
            owner.confirm("legacy-rename");
            decision.awaitEntry();
            host.clear();
            openHost();
            owner.reject("legacy-rename");
            owner.confirm("legacy-rename");
            assertFalse(owner.send("Busy", null));
        }
        awaitIdle();
        assertEquals("APPLIED", conversation.proposal("legacy-rename").status);
        assertVisibleSequence(1, 5);
        assertNull(owner.state().getValue().pendingProposal);
        assertTrue(owner.state().getValue().error.isEmpty());
    }

    @Test public void failedInferenceCanBeRetriedAfterHostAndProcessRestart() throws Exception {
        reopenProposalDatabase();
        startViewModel();
        failFirst = true;
        try (var inference = new Barrier()) {
            beforeReply = inference;
            assertTrue(owner.send("Routine", null));
            inference.awaitEntry();
            host.clear();
            openHost();
        }
        awaitIdle();
        assertFalse(owner.state().getValue().sending);
        assertEquals("offline", owner.state().getValue().error);
        var question = owner.state().getValue().messages.get(0);
        reopenProposalDatabase();
        startViewModel();
        assertVisibleSequence(1, 1);
        assertEquals(question.id, owner.state().getValue().messages.get(0).id);
        owner.retry(question.id, null);
        awaitIdle();
        assertVisibleSequence(1, 2);
        assertEquals(2, requests.size());
    }

    @Test public void lastWindowDiscardsOlderPagesAndLateReadWithoutLosingNewPage() throws Exception {
        seedHistory(125);
        startViewModel();
        owner.loadOlderMessages();
        awaitIdle();
        assertVisibleSequence(46, 125);
        var first = host;
        openHost();
        first.clear();
        assertVisibleSequence(46, 125);
        try (var page = new Barrier()) {
            beforePage = page;
            owner.loadOlderMessages();
            page.awaitEntry();
            host.clear();
            assertVisibleSequence(86, 125);
            openHost();
        }
        awaitIdle();
        assertVisibleSequence(86, 125);
        assertFalse(owner.state().getValue().loadingOlderMessages);
        owner.loadOlderMessages();
        awaitIdle();
        assertVisibleSequence(46, 125);
    }

    @Test public void staleRetryReconcilesAReplyAlreadyCommittedInRoom() throws Exception {
        startViewModel();
        failFirst = true;
        owner.send("Routine", null);
        awaitIdle();
        var id = owner.state().getValue().messages.get(0).id;
        assertNotNull(conversation.appendReply(id, "reply", "Fertig", null, null, 2));
        owner.retry(id, null);
        awaitIdle();
        assertVisibleSequence(1, 2);
        assertEquals("Fertig", owner.state().getValue().messages.get(1).body);
        assertEquals(1, requests.size());
    }

    @Test public void committedDecisionIsNotOfferedAgainAfterDetailsReadFailure() throws Exception {
        seedStoredCreateProposal();
        startViewModel();
        failNextProposalRead = true;
        owner.reject("proposal-1");
        awaitIdle();
        assertNull(owner.state().getValue().pendingProposal);
        assertEquals("REJECTED", conversation.proposal("proposal-1").status);
        assertFalse(owner.state().getValue().sending);
    }

    @Test public void rejectedSubmissionReleasesBusyAndReturnsFalse() throws Exception {
        seedHistory(45);
        startViewModel();
        assertFalse(owner.send("  ", null));
        assertFalse(owner.send("x".repeat(AssistantReview.MAX_INPUT + 1), null));
        worker.shutdown();
        owner.loadOlderMessages();
        assertFalse(owner.state().getValue().loadingOlderMessages);
        assertFalse(owner.send("Routine", null));
        assertFalse(owner.state().getValue().sending);
        assertFalse(owner.state().getValue().error.isEmpty());
        assertVisibleSequence(6, 45);
    }

    private AgentInference startMixedDraft(AgentConversationStore store) throws Exception {
        app.catalog.definitions.create(TaskDefinition.basic("Alt", TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of()));
        var interpreter = new FormInterpreter(new RoomAssistantTaskLookup(database.catalog(),
                app.catalog.loadAgentTaskCatalog), DATE, TaskSlot.MIDDAY);
        AgentInference inference = new AgentInference() {
            public String turn(List<AgentConversationStore.Message> history, java.util.function.Supplier<AssistantDay> day) {
                return "Eine Routine ist eine wiederkehrende Aufgabe.";
            }
            public LocalDate today() { return DATE; }
            public AssistantReview checkDuplicates(AssistantReview review) {
                return interpreter.duplicates(review);
            }
            public AssistantReview review(List<AgentConversationStore.Message> history, AssistantReview previous,
                    java.util.concurrent.atomic.AtomicBoolean cancelled, AgentInference.Progress progress) {
                if (history.get(history.size() - 1).body.equals("Was ist eine Routine?")) return null;
                var result = interpreter.interpret(history.get(history.size() - 1).body, previous, cancelled, progress,
                        (prompt, grammar) -> previous == null
                                ? "[{\"neu\":\"Yoga\",\"Rhythmus\":\"täglich\"},{\"löschen\":\"Alt\"}]"
                                : "[{\"Entwurf\":\"Yoga\",\"Tageszeit\":\"abends\"}]");
                beforeReply.run();
                return result;
            }
        };
        worker = Executors.newSingleThreadExecutor();
        owner = new SecretaryConversation(store, app.catalog, app.currentDay(() -> {}), inference,
                new AgentJsonCodec(), () -> "message-" + ++ids, new SilentLogger(), worker);
        openHost();
        awaitIdle();
        return inference;
    }

    @Test public void cancelledDraftCanRetryButCancellationAtCommitIsTooLate() throws Exception {
        startMixedDraft(new FaultingConversationStore());
        try (var inference = new Barrier()) {
            beforeReply = inference;
            assertTrue(owner.send("Yoga täglich und lösche Alt", null));
            inference.awaitEntry();
            owner.cancelAnalysis();
        }
        awaitIdle();
        var cancelled = owner.state().getValue();
        assertEquals("Verarbeitung abgebrochen.", cancelled.error);
        assertFalse(cancelled.sending);
        assertNull(cancelled.review);
        assertVisibleSequence(1, 1);
        assertEquals(1, conversation.latestMessages(2).size());
        assertTrue(database.agent().proposals().isEmpty());

        failNextProposalRead = true;
        try (var commit = new Barrier()) {
            beforeDecision = commit;
            owner.retry(cancelled.messages.get(0).id, null);
            commit.awaitEntry();
            owner.cancelAnalysis();
            assertTrue(owner.state().getValue().sending);
            assertEquals("Vorschläge werden geprüft …", owner.state().getValue().progress);
        }
        awaitIdle();
        var failed = owner.state().getValue();
        assertFalse(failed.sending);
        assertTrue(failed.progress.isEmpty());
        assertEquals("Die Assistentendaten konnten nicht geladen werden.", failed.error);
        assertNull(failed.review);
        assertNull(failed.pendingProposal);
        assertVisibleSequence(1, 2);
        var messages = conversation.latestMessages(3);
        assertEquals(2, messages.size());
        assertEquals(cancelled.messages.get(0).id, messages.get(0).id);
        assertEquals("assistant", messages.get(1).role);
        assertEquals(messages.get(1).id, failed.messages.get(1).id);
        var proposals = database.agent().proposals();
        assertEquals(1, proposals.size());
        var stored = proposals.get(0);
        assertEquals("PENDING", stored.status);
        assertEquals(messages.get(1).id, stored.sourceMessageId);
        assertEquals(0, ReviewCodec.decode(stored.payloadJson).getRevision());

        host.clear();
        openHost();
        awaitIdle();
        var reopened = owner.state().getValue();
        assertEquals(failed.error, reopened.error);
        assertEquals(stored.id, reopened.review.getId());
        assertEquals(0, reopened.review.getRevision());
        assertVisibleSequence(1, 2);
        assertEquals(2, conversation.latestMessages(3).size());
        assertEquals(1, database.agent().proposals().size());
    }

    @Test public void oldestPendingProposalPrecedesTheDraftAndItsCorrection() throws Exception {
        seedStoredCreateProposal();
        startMixedDraft(conversation);
        assertTrue(owner.send("Yoga täglich und lösche Alt", null));
        awaitIdle();
        var proposals = database.agent().proposals();
        assertEquals(2, proposals.size());
        assertTrue(proposals.stream().allMatch(p -> "PENDING".equals(p.status)));
        assertEquals("proposal-1", owner.state().getValue().pendingProposal.id);
        assertNull(owner.state().getValue().review);
        String id = proposals.stream().filter(p -> !p.id.equals("proposal-1")).findFirst().orElseThrow().id;
        assertEquals(0, ReviewCodec.decode(conversation.proposal(id).payloadJson).getRevision());

        owner.reject("proposal-1");
        awaitIdle();
        assertEquals("REJECTED", conversation.proposal("proposal-1").status);
        assertNull(owner.state().getValue().pendingProposal);
        assertEquals(id, owner.state().getValue().review.getId());
        assertEquals(0, owner.state().getValue().review.getRevision());
        assertTrue(owner.send("Abends", null));
        awaitIdle();
        var corrected = owner.state().getValue().review;
        assertEquals(id, corrected.getId());
        assertEquals(1, corrected.getRevision());
        assertTrue(corrected.getRows().get(0).ready(DATE));
        assertEquals(2, database.agent().proposals().size());
        assertEquals("PENDING", conversation.proposal(id).status);
        assertEquals(1, ReviewCodec.decode(conversation.proposal(id).payloadJson).getRevision());
        assertEquals(List.of("Alt"), app.catalog.loadTaskCatalog.execute().items.stream()
                .map(item -> item.task.title).toList());
    }

    @Test public void mixedDraftSurvivesReopeningAndOnlySelectedRevisionCanWrite() throws Exception {
        var inference = startMixedDraft(conversation);
        assertTrue(owner.send("Yoga täglich und lösche Alt", null));
        awaitIdle();
        var first = owner.state().getValue().review;
        assertNotNull(owner.state().getValue().error, first);
        assertFalse(first.getRows().get(1).getSelected());
        assertFalse(first.getRows().get(0).ready(DATE));
        assertTrue(owner.send("Was ist eine Routine?", null));
        awaitIdle();
        assertEquals(ReviewCodec.encode(first), ReviewCodec.encode(owner.state().getValue().review));
        assertEquals("Eine Routine ist eine wiederkehrende Aufgabe.",
                owner.state().getValue().messages.get(3).body);
        assertEquals("PENDING", conversation.proposal(first.getId()).status);
        assertEquals(1, app.catalog.loadTaskCatalog.execute().items.size());
        assertTrue(owner.send("Abends", null));
        awaitIdle();
        stopOwner();
        worker = Executors.newSingleThreadExecutor();
        owner = new SecretaryConversation(conversation, app.catalog, app.currentDay(() -> {}), inference,
                new AgentJsonCodec(), () -> "message-" + ++ids, new SilentLogger(), worker);
        openHost();
        awaitIdle();
        var revised = owner.state().getValue().review;
        assertEquals(1, revised.getRevision());
        assertTrue(revised.getRows().get(0).ready(DATE));
        owner.decideReview(first.getId(), 0, true);
        awaitIdle();
        assertEquals(1, app.catalog.loadTaskCatalog.execute().items.size());
        owner.editReview(new ReviewEdit(first.getId(), 1, 1, ReviewEdit.Toggle.INSTANCE));
        awaitIdle();
        assertEquals(2, owner.state().getValue().review.getRevision());
        app.catalog.definitions.create(TaskDefinition.basic("Yoga", TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of()));
        owner.decideReview(first.getId(), 2, true);
        awaitIdle();
        var collision = owner.state().getValue().review;
        assertEquals(3, collision.getRevision());
        assertTrue(collision.getRows().get(0).getNeedsDecision());
        assertEquals("PENDING", conversation.proposal(first.getId()).status);
        assertEquals(2, app.catalog.loadTaskCatalog.execute().items.size());
        owner.editReview(new ReviewEdit(first.getId(), 3, 0, ReviewEdit.KeepBoth.INSTANCE));
        awaitIdle();
        owner.decideReview(first.getId(), 4, true);
        awaitIdle();
        assertNull(owner.state().getValue().review);
        assertEquals("APPLIED", conversation.proposal(first.getId()).status);
        var items = app.catalog.loadTaskCatalog.execute().items;
        assertEquals(2, items.size());
        assertTrue(items.stream().allMatch(item -> item.task.title.equals("Yoga")));
        assertTrue(items.stream().anyMatch(item -> item.primarySlot() == TaskSlot.EVENING));
    }

    @Test public void failedDecisionRollsBackTaskAndRemainsRetryable() throws Exception {
        seedStoredCreateProposal();
        startViewModel();
        failResolution = true;
        owner.confirm("proposal-1");
        awaitIdle();
        assertTrue(app.catalog.loadTaskCatalog.execute().items.isEmpty());
        assertEquals("PENDING", conversation.proposal("proposal-1").status);
        assertFalse(owner.state().getValue().sending);
        assertVisibleSequence(1, 2);
        failResolution = false;
        owner.confirm("proposal-1");
        awaitIdle();
        assertEquals(1, app.catalog.loadTaskCatalog.execute().items.size());
        assertVisibleSequence(1, 3);
    }

    @Test public void directTodayQuestionIncludesNewDueDefinitionsWithoutOtherReaders() throws Exception {
        app.catalog.definitions.create(TaskDefinition.basic("Morgenroutine",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Wasser trinken")));
        app.catalog.definitions.create(TaskDefinition.basic("Abendroutine",
                TaskSlot.EVENING, Recurrence.DAILY, 1, 0, List.of("Lesen", "Aufräumen")));
        assertTrue(AssistantDay.from(AgendaReference.all(app.today.loadDashboard.execute(DATE), DATE), null).items.isEmpty());

        startDayViewModel();
        owner.send("Was steht heute noch an?", null);
        awaitIdle();
        assertDirectAnswerMatchesPreparedQueue(DATE);
    }

    @Test public void queuedTodayQuestionUsesDayAtActualReadAfterMidnight() throws Exception {
        TaskId task = app.catalog.definitions.create(TaskDefinition.basic("Tagesroutine",
                TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of()));
        app.today.materializeDue.execute();
        RoomRepositoryFixture repository = new RoomRepositoryFixture(database);
        Occurrence previous = repository.today.openOccurrence(task, TaskSlot.MORNING);
        assertNotNull(previous);
        app.today.occurrences.completeOccurrence(previous.id);
        assertTrue(AssistantDay.from(AgendaReference.all(app.today.loadDashboard.execute(DATE), DATE), null).items.isEmpty());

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
            owner.send("Was steht heute noch an?", "OCCURRENCE:" + previous.id);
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
        var state = owner.state().getValue();
        assertFalse(state.sending);
        assertTrue(state.error, state.error.isEmpty());
        assertEquals(2, state.messages.size());
        String actual = state.messages.get(1).body;
        AssistantDay beforeReference = AssistantDay.from(AgendaReference.all(app.today.loadDashboard.execute(date), date), null);

        // Only after capturing the isolated chat reply, establish the reference with the
        // existing application use cases in their normal preparation order.
        app.today.settlePreviousPartialOccurrences.execute();
        app.today.materializeDue.execute();
        app.today.applyComboDecay.execute();
        app.flows.activateReadyFlows.execute();
        AssistantDay expected = AssistantDay.from(AgendaReference.all(app.today.loadDashboard.execute(date), date), null);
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
        stopOwner();
        database.close();
    }

    private void stopOwner() {
        if (worker == null) return;
        host.clear();
        worker.shutdown();
        try {
            assertTrue(worker.awaitTermination(10, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        worker = null;
    }

    @Test public void storedProposalIsReadOnlyUntilConfirmedThenAppliesAtomically() throws Exception {
        seedStoredCreateProposal();
        startViewModel();
        assertNotNull(owner.state().getValue().pendingProposal);
        assertFalse(trace.readSql().stream().anyMatch(sql -> sql.equalsIgnoreCase("SELECT * FROM tasks")
                || RoomTrace.isDashboardCatalog(sql)));
        assertEquals(0, app.catalog.loadTaskCatalog.execute().items.size());
        assertEquals(2, owner.state().getValue().messages.size());

        owner.confirm("proposal-1");
        awaitIdle();
        assertNull(owner.state().getValue().pendingProposal);
        assertEquals(3, owner.state().getValue().messages.size());
        assertEquals(1, app.catalog.loadTaskCatalog.execute().items.size());
        assertEquals("Morgenroutine", app.catalog.loadTaskCatalog.execute().items
                .get(0).task.title);
    }

    @Test public void rejectionSurvivesAnotherConfirmationAttempt() throws Exception {
        seedStoredCreateProposal();
        startViewModel();
        assertNotNull(owner.state().getValue().pendingProposal);
        owner.reject("proposal-1");
        awaitIdle();
        owner.confirm("proposal-1");
        awaitIdle();
        assertFalse(owner.state().getValue().error.isEmpty());
        assertEquals("REJECTED", conversation.proposal("proposal-1").status);
        assertEquals(3, conversation.latestMessages(4).size());
        assertTrue(app.catalog.loadTaskCatalog.execute().items.isEmpty());
    }

    @Test public void previouslyStoredRenameSurvivesReopeningAndReplaysOnce() throws Exception {
        restoreBaselineProposal("rename");
        startViewModel();
        AgentTaskChangeSet pending = owner.state().getValue().pendingProposal;
        assertEquals("legacy-rename", pending.id);
        owner.confirm(pending.id);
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
        AgentTaskChangeSet pending = owner.state().getValue().pendingProposal;
        assertEquals("legacy-delete", pending.id);
        owner.confirm(pending.id);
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
        owner.confirm("legacy-delete");
        awaitIdle();
        assertEquals("STALE", conversation.proposal("legacy-delete").status);
        assertEquals(Integer.valueOf(1), app.catalog.loadTaskCatalog.execute().items.get(0).task.calendar.remainingCount);
    }

    private void reopenProposalDatabase() {
        stopOwner();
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
        assertEquals(TaskId.of("domain-1"), app.catalog.definitions.create(task));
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
        assertReads(new RoomTrace.Statement(LATEST, List.of(41L)));
        assertTrue(owner.state().getValue().hasOlderMessages);
        assertVisibleSequence(9_961, 10_000);

        owner.loadOlderMessages();
        awaitIdle();
        assertReads(new RoomTrace.Statement(OLDER, List.of(9_961L, 41L)));
        assertVisibleSequence(9_921, 10_000);

        failFirst = true;
        owner.send("Routine", null);
        awaitIdle();
        assertReads(new RoomTrace.Statement(LATEST, List.of(20L)));
        assertFalse(owner.state().getValue().error.isEmpty());
        assertVisibleSequence(9_921, 10_001);
        var question = owner.state().getValue().messages.get(80);

        owner.retry(question.id, null);
        awaitIdle();
        assertReads(new RoomTrace.Statement(LATEST, List.of(20L)));
        assertNull(owner.state().getValue().pendingProposal);
        assertVisibleSequence(9_921, 10_002);
        assertEquals(question.id, owner.state().getValue().messages.get(80).id);
        assertEquals(2, requests.size());
        assertEquals(requests.get(0), requests.get(1));
        var history = requests.get(1);
        assertEquals(20, history.size());
        for (int i = 0; i < 19; i++)
            assertEquals("Nachricht " + (9982 + i), history.get(i));
        assertEquals("Routine", history.get(19));

        owner.retry(question.id, null);
        awaitIdle();
        assertReads(new RoomTrace.Statement(LATEST, List.of(20L)));
        assertEquals(2, requests.size());
        assertVisibleSequence(9_921, 10_002);

        for (long cursor = 9_921; cursor > 1; cursor -= 40) {
            owner.loadOlderMessages();
            awaitIdle();
            assertReads(new RoomTrace.Statement(OLDER, List.of(cursor, 41L)));
        }
        assertFalse(owner.state().getValue().hasOlderMessages);
        assertVisibleSequence(1, 10_002);
        owner.loadOlderMessages();
        awaitIdle();
        assertTrue(messageQueries().isEmpty());
    }

    @Test public void loadingOlderMessagesCanRecoverFromAReadFailure() throws Exception {
        seedHistory(45);
        startViewModel();
        failNextOlderRead = true;

        owner.loadOlderMessages();
        awaitIdle();
        var failed = owner.state().getValue();
        assertFalse(failed.loadingOlderMessages);
        assertTrue(failed.hasOlderMessages);
        assertFalse(failed.error.isEmpty());
        assertVisibleSequence(6, 45);

        owner.loadOlderMessages();
        awaitIdle();
        var recovered = owner.state().getValue();
        assertFalse(recovered.loadingOlderMessages);
        assertFalse(recovered.hasOlderMessages);
        assertTrue(recovered.error.isEmpty());
        assertVisibleSequence(1, 45);
    }

    @Test public void proposalReadFailureKeepsTheTurnAndAllowsARefresh() throws Exception {
        seedStoredCreateProposal();
        startViewModel();
        var pendingBeforeReadFailure = owner.state().getValue().pendingProposal;
        failNextProposalRead = true;

        owner.send("Routine", null);
        awaitIdle();
        var failed = owner.state().getValue();
        assertFalse(failed.sending);
        assertFalse(failed.error.isEmpty());
        assertEquals(4, failed.messages.size());
        assertSame(pendingBeforeReadFailure, failed.pendingProposal);
        assertNotNull(conversation.proposal("proposal-1"));

        owner.retry(failed.messages.get(2).id, null);
        awaitIdle();
        var recovered = owner.state().getValue();
        assertTrue(recovered.error.isEmpty());
        assertNotNull(recovered.pendingProposal);
        assertEquals("proposal-1", recovered.pendingProposal.id);
        assertEquals(4, recovered.messages.size());
        assertEquals(1, requests.size());
    }

    // Compatibility fixture: this payload already exists before the current conversation starts.
    private void seedStoredCreateProposal() {
        var proposal = new AgentTaskChangeSet("proposal-1", "Morgenroutine anlegen",
                List.of(AgentTaskOperation.create(TaskDefinition.basic("Morgenroutine",
                        TaskSlot.MORNING, Recurrence.DAILY, 1, 0, List.of("Wasser trinken")))));
        conversation.appendMessage("stored-question", "user", "Routine", 1);
        assertNotNull(conversation.appendReply("stored-question", "stored-reply",
                "Ich habe einen Vorschlag vorbereitet.", proposal.id,
                new AgentJsonCodec().proposal(proposal), 2));
    }

    @Test public void answerTextIsTrimmedAndNeverCreatesAProposal() throws Exception {
        response = "  {\"proposal\":\"Nur zitierter Text\"}\nPfad \\ Rückfrage: \"Grüße 😀\"\n ";
        startViewModel();
        owner.send("Was bedeutet dieser Text?", null);
        awaitIdle();
        var state = owner.state().getValue();
        assertTrue(state.error, state.error.isEmpty());
        assertEquals(2, state.messages.size());
        assertEquals(response.trim(), state.messages.get(1).body);
        assertNull(state.pendingProposal);
        assertNull(state.review);
        assertNull(conversation.pendingProposal());
        assertTrue(app.catalog.loadTaskCatalog.execute().items.isEmpty());
    }

    @Test public void cancelledAnswerDoesNotPersistAndCanBeRetried() throws Exception {
        startViewModel();
        try (var inference = new Barrier()) {
            beforeReply = inference;
            assertTrue(owner.send("Frage", null));
            inference.awaitEntry();
            owner.cancelAnalysis();
        }
        awaitIdle();
        var cancelled = owner.state().getValue();
        assertEquals("Verarbeitung abgebrochen.", cancelled.error);
        assertVisibleSequence(1, 1);
        assertNull(conversation.pendingProposal());
        owner.retry(cancelled.messages.get(0).id, null);
        awaitIdle();
        assertTrue(owner.state().getValue().error.isEmpty());
        assertVisibleSequence(1, 2);
        assertEquals(response, owner.state().getValue().messages.get(1).body);
    }

    @Test public void answerLengthLimitRejectsInvalidTextAndAllowsRetryAtTheBoundary() throws Exception {
        startViewModel();
        for (String invalid : new String[]{null, " \n\t", "x".repeat(8_001), "😀".repeat(4_000) + "x"}) {
            response = invalid;
            owner.send("Frage", null);
            awaitIdle();
            var failed = owner.state().getValue();
            assertFalse(failed.sending);
            assertEquals("Ungültiges Feld: message", failed.error);
            var question = failed.messages.get(failed.messages.size() - 1);
            assertEquals("user", question.role);
            assertNull(conversation.pendingProposal());
            response = " " + "x".repeat(8_000) + " ";
            owner.retry(question.id, null);
            awaitIdle();
            var recovered = owner.state().getValue();
            assertTrue(recovered.error, recovered.error.isEmpty());
            assertEquals("x".repeat(8_000), recovered.messages.get(recovered.messages.size() - 1).body);
        }
        for (String valid : new String[]{"x", "😀".repeat(4_000)}) {
            response = " " + valid + " ";
            owner.send("Frage", null);
            awaitIdle();
            var accepted = owner.state().getValue();
            assertTrue(accepted.error, accepted.error.isEmpty());
            assertEquals(valid, accepted.messages.get(accepted.messages.size() - 1).body);
        }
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
        var messages = owner.state().getValue().messages;
        assertEquals(last - first + 1, messages.size());
        for (int i = 0; i < messages.size(); i++) assertEquals(first + i, messages.get(i).sequence);
    }

    private List<RoomTrace.Statement> messageQueries() {
        return trace.reads().stream().filter(q -> q.sql().startsWith("SELECT * FROM agent_messages")).toList();
    }

    private void assertReads(RoomTrace.Statement expected) {
        var actual = messageQueries();
        assertEquals(List.of(expected), actual);
        trace.clear();
        var plan = actual.get(0).plan(database);
        assertEquals(1, plan.size());
        assertTrue(plan.toString(), plan.get(0).contains("index_agent_messages_sequence"));
    }

    private final class FaultingConversationStore implements AgentConversationStore {
        @Override public <T> T transact(Callable<T> change) {
            beforeDecision.run();
            return conversation.transact(change);
        }

        @Override public List<Message> latestMessages(int limit) {
            return conversation.latestMessages(limit);
        }

        @Override public List<Message> olderMessages(long beforeSequence, int limit) {
            beforePage.run();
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
            return !failResolution && conversation.resolve(id, status, resolvedAt);
        }
    }

    private static final class SilentLogger implements AppLogger {
        public void info(String tag, String message) { }
        public void error(String tag, String message, Throwable error) { }
    }
}
