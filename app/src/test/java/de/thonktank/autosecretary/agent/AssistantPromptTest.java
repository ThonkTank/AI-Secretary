package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;
import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.data.local.*;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.usecase.ApplyAgentTaskChangeSet;
import de.thonktank.autosecretary.domain.usecase.CreateTask;
import de.thonktank.autosecretary.domain.usecase.IdGenerator;
import de.thonktank.autosecretary.domain.usecase.LoadAgentTaskCatalog;
import de.thonktank.autosecretary.domain.usecase.MaterializeDueOccurrences;
import de.thonktank.autosecretary.domain.repository.ComboPolicySource;
import de.thonktank.autosecretary.domain.usecase.FlowProgression;
import de.thonktank.autosecretary.domain.usecase.RewardAccounting;
import de.thonktank.autosecretary.domain.usecase.StepExecutionService;
import de.thonktank.autosecretary.domain.usecase.TodayExecution;
import de.thonktank.autosecretary.domain.usecase.UpdateTask;
import de.thonktank.autosecretary.domain.usecase.LoadTaskCatalog;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class AssistantPromptTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 29);
    private final AssistantDay day = new AssistantDay(DATE, List.of(
            new AssistantDay.Item("OCCURRENCE:1", "Bewegen", List.of("Anziehen"))), null);
    private int dayReads;
    private final List<TaskId> loaded = new ArrayList<>();
    private AppDatabase database;
    private RoomCatalogRepository tasks;
    private AssistantTaskLookup lookup;

    @Before public void open() {
        Context context = ApplicationProvider.getApplicationContext();
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase.class).allowMainThreadQueries().build();
        tasks = new RoomCatalogRepository(database);
        var transactions = new RoomTransactionRunner(database);
        var catalog = new LoadTaskCatalog(tasks, new RoomStepRepository(database, transactions), transactions);
        lookup = new RoomAssistantTaskLookup(database.catalog(), new LoadAgentTaskCatalog(ids -> {
            loaded.addAll(ids);
            return catalog.forIds(ids);
        }));
    }

    @After public void close() { database.close(); }

    @Test public void clarificationOnlyOffersCompleteReferencesThatCanBeSelected() throws Exception {
        String title = "A".repeat(TaskTitle.MAX_LENGTH);
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 64; i++) {
            String id = new java.util.UUID(0, i).toString();
            task(id, title, i);
            ids.add(id);
        }
        String question = "Lösche " + title;
        JSONObject delete = new JSONObject().put("löschen", title);
        var result = new AgentJsonCodec().response(prompt(question).response(delete, "p").toString());
        assertNull(result.proposal);
        List<String> offered = result.message.lines().filter(line -> line.contains(" · #"))
                .map(line -> line.substring(line.lastIndexOf('#') + 1)).toList();
        assertTrue(offered.size() > 1 && offered.size() < ids.size());
        for (String id : offered) assertTrue("Incomplete reference " + id, ids.contains(id));
        assertTrue(loaded.isEmpty());

        String last = offered.get(offered.size() - 1);
        var followUp = new AssistantPrompt(List.of(msg("user", question), msg("assistant", result.message),
                msg("user", "#" + last)), this::readDay, lookup);
        var change = followUp.response(delete, "p").getJSONObject("proposal").getJSONArray("operations");
        assertEquals(last, change.getJSONObject(0).getString("taskId"));
        assertEquals(List.of(TaskId.of(last)), loaded);
    }

    @Test public void catalogExcerptDoesNotSplitTheLastSupplementaryCharacter() throws Exception {
        String prefix = "Routine · recurrence=ONCE · fallbackSlot=MORNING · ";
        String label = "a".repeat(1098 - prefix.length()) + "🌳";
        createRoutine(List.of(label));
        String text = prompt("Was weißt du über Routine?").text();
        assertTrue(text.contains(prefix));
        assertTrue(java.nio.charset.StandardCharsets.UTF_8.newEncoder().canEncode(text));
    }


    private void task(String id, String title, int order) {
        TaskId key = TaskId.of(id);
        var def = TaskDefinition.basic(title, TaskSlot.MORNING, Recurrence.ONCE, 1, 0, List.of());
        tasks.insertTask(Task.create(key, def, DATE, order));
        tasks.putScheduleEntries(List.of(new TaskScheduleEntry("s-" + id, key, TaskSlot.MORNING, order)));
    }

    private static AgentConversationStore.Message msg(String role, String text) {
        return new AgentConversationStore.Message("m", 1, role, text, 0);
    }

    private AssistantPrompt prompt(String question) throws Exception {
        return new AssistantPrompt(List.of(msg("user", question)), this::readDay, lookup);
    }

    private AssistantDay readDay() {
        dayReads++;
        return day;
    }

    @Test public void directCommandsSkipDayReadsAndBothTodayAnswerPathsReadOncePerTurn() throws Exception {
        for (String command : List.of("Erstelle Blumen gießen", "Benenne A in B um", "Ergänze bei A Milch", "Lösche A")) {
            AssistantPrompt direct = prompt(command);
            assertNull(direct.todayOverviewIfRequested());
            direct.text();
        }
        assertEquals(0, dayReads);
        assertTrue(prompt("Was steht heute noch an?").todayOverviewIfRequested().getString("message").contains("Anziehen"));
        assertEquals(1, dayReads);

        AssistantPrompt free = prompt("Wobei kannst du mir helfen?");
        assertTrue(free.text().contains("Bewegen: Anziehen"));
        assertTrue(free.response(new JSONObject().put("heute", true), "p").getString("message").contains("Anziehen"));
        assertEquals(2, dayReads);
    }

    @Test public void dayAndCreateSkipAllCatalogQueries() throws Exception {
        lookup = new AssistantTaskLookup() {
            @Override public List<Name> candidates(String question, String latest) {
                throw new AssertionError("Unexpected catalog search");
            }
            @Override public List<Name> matches(String target, String latest) {
                throw new AssertionError("Unexpected target search");
            }
            @Override public AgentTaskSnapshot definition(String id) {
                throw new AssertionError("Unexpected definition read");
            }
        };
        assertTrue(prompt("Was steht heute noch an?").todayOverviewIfRequested().getString("message").contains("Anziehen"));
        assertTrue(prompt("Erstelle eine Aufgabe Blumen gießen").grammar().contains("root ::= \"{\" create"));
    }

    @Test public void clarificationLoadsOnlyChosenDuplicateAndKeepsOriginalCommand() throws Exception {
        task("a", "Einkauf", 1);
        task("b", "Einkauf", 2);
        String question = "Benenne Einkauf in Wochenendeinkauf um.";
        JSONObject rename = new JSONObject().put("umbenennen", "Einkauf").put("neuerTitel", "Wochenende");
        String choices = prompt(question).response(rename, "p").getString("message");
        assertTrue(choices.contains("#a") && choices.contains("#b"));
        assertTrue(loaded.isEmpty());
        var clarified = new AssistantPrompt(List.of(msg("user", question), msg("assistant", choices),
                msg("user", "#b")), this::readDay, lookup);
        assertTrue(clarified.text().contains(question));
        var op = clarified.response(rename, "p").getJSONObject("proposal").getJSONArray("operations").getJSONObject(0);
        assertEquals("b", op.getString("taskId"));
        assertEquals("Wochenendeinkauf", op.getJSONObject("definition").getString("title"));
        assertEquals(64, op.getString("expectedFingerprint").length());
        assertEquals(List.of(TaskId.of("b")), loaded);
    }

    @Test public void lateUnicodeTitleGetsDetailsWithoutLoadingOtherDefinitions() throws Exception {
        database.runInTransaction(() -> {
            for (int i = 0; i < 1200; i++) task("id" + i, "Termin Nummer " + i, i);
            task("ziel", "Öl für die Tür", 1200);
        });
        String text = prompt("Was weißt du über ÖL FÜR DIE TÜR?").text();
        assertTrue(text.contains("Öl für die Tür"));
        assertTrue(text.length() < 4000);
        assertEquals(List.of(TaskId.of("ziel")), loaded);
    }

    @Test public void renameAcceptsAnExistingLongStepTitle() throws Exception {
        assertRenamePreservesDefinition(List.of("a".repeat(241)));
    }

    @Test public void renameAcceptsMoreThanOneHundredExistingSteps() throws Exception {
        assertRenamePreservesDefinition(stepTitles(101));
    }

    @Test public void appendAcceptsOneHundredExistingSteps() throws Exception {
        assertAppendPreservesDefinition(stepTitles(100));
    }

    @Test public void appendAcceptsMoreThanOneHundredExistingSteps() throws Exception {
        assertAppendPreservesDefinition(stepTitles(101));
    }

    @Test public void createLimitsOnlyNormalizedNewSteps() throws Exception {
        List<String> titles = stepTitles(100);
        titles.set(0, "  " + "a".repeat(240) + "  ");
        titles.add("   ");
        var accepted = createProposal(titles);
        assertEquals(100, accepted.steps.size());
        assertEquals("a".repeat(240), accepted.steps.get(0).text);
        assertTrue(createProposal(List.of()).steps.isEmpty());
        assertTrue(createProposal(List.of("", "   ")).steps.isEmpty());

        assertThrows(IllegalArgumentException.class, () -> createProposal(stepTitles(101)));
        assertThrows(IllegalArgumentException.class, () -> createProposal(List.of("a".repeat(241))));
    }

    @Test public void appendLimitsOnlyTheNewStepAndRejectsBlankInput() throws Exception {
        var before = createRoutine(List.of("a".repeat(241)));
        var accepted = appendProposal("  " + "b".repeat(240) + "  ");
        assertEquals(before.definition.steps.get(0), accepted.steps.get(0));
        assertEquals("b".repeat(240), accepted.steps.get(1).text);
        assertThrows(IllegalArgumentException.class, () -> appendProposal("b".repeat(241)));
        assertThrows(IllegalArgumentException.class, () -> appendProposal("   "));
        assertEquals(before.fingerprint, lookup.definition(before.id.value).fingerprint);
    }

    private TaskDefinition createProposal(List<String> titles) throws Exception {
        JSONObject reply = prompt("Erstelle Aufgabe Neu").response(new JSONObject()
                .put("anlegen", "Neu").put("schritte", new org.json.JSONArray(titles)), "p");
        return new AgentJsonCodec().response(reply.toString()).proposal.operations.get(0).definition;
    }

    private TaskDefinition appendProposal(String title) throws Exception {
        JSONObject reply = prompt("Ergänze bei Routine einen Schritt").response(new JSONObject()
                .put("ergänzen", "Routine").put("schritt", title), "p");
        return new AgentJsonCodec().response(reply.toString()).proposal.operations.get(0).definition;
    }

    @Test public void largeExistingTaskCanBeRenamedAndExtendedAfterProposalPersistence() throws Exception {
        var transactions = new RoomTransactionRunner(database);
        var steps = new RoomStepRepository(database, transactions);
        var today = new RoomTodayRepository(database);
        var clock = new de.thonktank.autosecretary.Clock() {
            @Override public LocalDate today() { return DATE; }
            @Override public java.time.LocalTime time() { return java.time.LocalTime.NOON; }
        };
        var sequence = new java.util.concurrent.atomic.AtomicInteger();
        IdGenerator ids = () -> "large-" + sequence.incrementAndGet();
        var create = new CreateTask(tasks, steps, today, transactions, clock, ids);
        var update = new UpdateTask(tasks, steps, today, transactions, ids, clock);
        var catalog = new LoadTaskCatalog(tasks, steps, transactions);
        var apply = new ApplyAgentTaskChangeSet(transactions, clock, create, update,
                new de.thonktank.autosecretary.domain.usecase.DeleteTask(tasks, transactions),
                new LoadAgentTaskCatalog(catalog::forIds), new RoomTaskWriteReceipts(database.catalog()));

        List<TaskStepDefinition> definitions = new ArrayList<>();
        for (int i = 0; i < 101; i++) {
            StepPrescription prescription = switch (i) {
                case 1 -> new StepPrescription(StepAmount.setsReps(3, 8), RestTimerPolicy.custom(75));
                case 2 -> StepPrescription.forAmount(StepAmount.duration(90));
                case 3 -> StepPrescription.forAmount(StepAmount.repetitions(5));
                default -> StepPrescription.forAmount(StepAmount.none());
            };
            definitions.add(new TaskStepDefinition(null, i, i == 0 ? "a".repeat(241) : "Schritt " + i,
                    0, 0, prescription, "Notiz " + i, StepActivationKind.SCHEDULED));
        }
        TaskId id = create.execute(new TaskDefinition("Routine", 30, TaskSlot.MORNING, Recurrence.DAILY,
                1, 0, TimeOfDay.MORNING.bit, TaskBoundKind.FOREVER, null, null, null, null,
                "Aufgabennotiz", definitions));
        var placements = new RoomTodayPlacementRepository(database.todayPlacements());
        new MaterializeDueOccurrences(tasks, steps, today, placements,
                new RoomFlowRepository(database), transactions, clock, ids).execute();
        var occurrence = today.openOccurrence(id, TaskSlot.MORNING);
        assertNotNull(occurrence);
        List<OccurrenceStep> execution = steps.occurrenceSteps(occurrence.id);
        assertEquals(101, execution.size());
        String completedId = execution.get(0).id;
        new TodayExecution(tasks, steps, today, placements, transactions, clock,
                new RewardAccounting(tasks, today, ComboPolicySource.defaults()), FlowProgression.NONE, StepExecutionService.RestPause.NONE)
                .steps.toggleStep(completedId);
        assertTrue(steps.findOccurrenceStep(completedId).done);
        int xp = today.xp();

        AgentTaskSnapshot before = lookup.definition(id.value);
        String renameQuestion = "Benenne Routine in Neue Routine um";
        JSONObject rename = prompt(renameQuestion).response(new JSONObject()
                .put("umbenennen", "Routine").put("neuerTitel", "Neue Routine"), "rename");
        persistAndConfirm(renameQuestion, rename, before, transactions, apply);
        AgentTaskSnapshot renamed = lookup.definition(id.value);
        assertEquals(AgentJsonCodec.definition(before.definition).put("title", "Neue Routine").toString(),
                AgentJsonCodec.definition(renamed.definition).toString());
        assertTrue(steps.findOccurrenceStep(completedId).done);
        assertEquals(xp, today.xp());

        String appendQuestion = "Ergänze bei Neue Routine Wasser trinken";
        JSONObject append = prompt(appendQuestion).response(new JSONObject()
                .put("ergänzen", "Neue Routine").put("schritt", "Wasser trinken"), "append");
        persistAndConfirm(appendQuestion, append, renamed, transactions, apply);
        AgentTaskSnapshot appended = lookup.definition(id.value);
        assertEquals(102, appended.definition.steps.size());
        var newStep = appended.definition.steps.get(101);
        assertNotNull(newStep.id);
        assertEquals("Wasser trinken", newStep.text);
        assertEquals(101, newStep.position);
        var retained = AgentJsonCodec.definition(appended.definition);
        retained.getJSONArray("steps").remove(101);
        assertEquals(AgentJsonCodec.definition(renamed.definition).toString(), retained.toString());
        assertEquals(occurrence.id, today.openOccurrence(id, TaskSlot.MORNING).id);
        assertEquals(execution.stream().map(step -> step.id).toList(),
                steps.occurrenceSteps(occurrence.id).stream().map(step -> step.id).toList());
        assertTrue(steps.findOccurrenceStep(completedId).done);
        assertEquals(xp, today.xp());
    }

    private void persistAndConfirm(String question, JSONObject reply, AgentTaskSnapshot before,
                                   RoomTransactionRunner transactions, ApplyAgentTaskChangeSet apply) {
        var codec = new AgentJsonCodec();
        var turn = codec.response(reply.toString());
        assertNotNull(turn.proposal);
        assertEquals(before.fingerprint, turn.proposal.operations.get(0).expectedFingerprint);
        String id = turn.proposal.id;
        String payload = codec.proposal(turn.proposal);
        var store = new RoomAgentConversationStore(database, transactions);
        store.appendMessage(id + "-question", "user", question, 1);
        assertNotNull(store.appendReply(id + "-question", id + "-reply", turn.message, id, payload, 2));
        var reloaded = new RoomAgentConversationStore(database, transactions);
        var pending = reloaded.pendingProposal();
        assertNotNull(pending);
        assertEquals(id, pending.id);
        assertEquals(payload, pending.payloadJson);
        assertEquals(before.fingerprint, lookup.definition(before.id.value).fingerprint);

        reloaded.transact(() -> {
            assertEquals(AgentTaskChangeResult.Status.APPLIED,
                    apply.execute(codec.proposal(pending.payloadJson)).status);
            assertTrue(reloaded.resolve(id, "APPLIED", 3));
            return null;
        });
        assertNull(reloaded.pendingProposal());
        assertEquals("APPLIED", reloaded.proposal(id).status);
        assertEquals(AgentTaskChangeResult.Status.APPLIED,
                apply.execute(codec.proposal(pending.payloadJson)).status);
    }

    private static List<String> stepTitles(int count) {
        List<String> titles = new ArrayList<>();
        for (int i = 0; i < count; i++) titles.add("Schritt " + i);
        return titles;
    }

    private AgentTaskSnapshot createRoutine(List<String> titles) {
        var transactions = new RoomTransactionRunner(database);
        var clock = new de.thonktank.autosecretary.Clock() {
            @Override public LocalDate today() { return DATE; }
            @Override public java.time.LocalTime time() { return java.time.LocalTime.NOON; }
        };
        var ids = new java.util.concurrent.atomic.AtomicInteger();
        var create = new de.thonktank.autosecretary.domain.usecase.CreateTask(tasks,
                new RoomStepRepository(database, transactions), new RoomTodayRepository(database),
                transactions, clock, () -> "routine-" + ids.incrementAndGet());
        TaskId id = create.execute(TaskDefinition.basic("Routine", TaskSlot.MORNING,
                Recurrence.ONCE, 1, 0, titles));
        AgentTaskSnapshot snapshot = lookup.definition(id.value);
        assertNotNull(snapshot);
        assertEquals(titles, snapshot.definition.steps.stream().map(step -> step.text).toList());
        return snapshot;
    }

    private void assertRenamePreservesDefinition(List<String> titles) throws Exception {
        AgentTaskSnapshot before = createRoutine(titles);
        JSONObject reply = prompt("Benenne Routine in Neue Routine um").response(
                new JSONObject().put("umbenennen", "Routine").put("neuerTitel", "Neue Routine"), "p");
        assertTrue(reply.has("proposal"));
        var proposal = new AgentJsonCodec().response(reply.toString()).proposal;
        assertNotNull(proposal);
        var operation = proposal.operations.get(0);
        assertEquals(before.id, operation.taskId);
        assertEquals(before.fingerprint, operation.expectedFingerprint);
        var expected = AgentJsonCodec.definition(before.definition).put("title", "Neue Routine");
        assertEquals(expected.toString(), AgentJsonCodec.definition(operation.definition).toString());
        assertEquals(before.fingerprint, lookup.definition(before.id.value).fingerprint);
    }

    private void assertAppendPreservesDefinition(List<String> titles) throws Exception {
        AgentTaskSnapshot before = createRoutine(titles);
        JSONObject reply = prompt("Ergänze bei Routine Wasser trinken").response(
                new JSONObject().put("ergänzen", "Routine").put("schritt", "Wasser trinken"), "p");
        assertTrue(reply.has("proposal"));
        var proposal = new AgentJsonCodec().response(reply.toString()).proposal;
        assertNotNull(proposal);
        var operation = proposal.operations.get(0);
        assertEquals(before.id, operation.taskId);
        assertEquals(before.fingerprint, operation.expectedFingerprint);
        assertEquals(titles.size() + 1, operation.definition.steps.size());
        assertEquals(before.definition.steps, operation.definition.steps.subList(0, titles.size()));
        var appended = operation.definition.steps.get(titles.size());
        assertEquals("Wasser trinken", appended.text);
        assertEquals(titles.size(), appended.position);
        assertNull(appended.id);
        assertEquals(before.fingerprint, lookup.definition(before.id.value).fingerprint);
    }
}
