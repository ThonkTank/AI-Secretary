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
}
