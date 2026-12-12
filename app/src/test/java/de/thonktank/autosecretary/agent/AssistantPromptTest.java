package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;
import android.content.Context;
import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import de.thonktank.autosecretary.AppDatabase;
import de.thonktank.autosecretary.data.local.*;
import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.domain.usecase.LoadAgentTaskCatalog;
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
