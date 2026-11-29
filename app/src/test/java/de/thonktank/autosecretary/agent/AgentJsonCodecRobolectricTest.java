package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;

import de.thonktank.autosecretary.DebugPreviewFixtures;
import de.thonktank.autosecretary.domain.model.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public final class AgentJsonCodecRobolectricTest {
    private final AgentJsonCodec codec = new AgentJsonCodec();

    @Test public void requestContainsBoundedHistoryWithoutInventingAProposal() throws Exception {
        java.util.ArrayList<AgentConversationStore.Message> messages = new java.util.ArrayList<>();
        for (int i = 0; i < 24; i++)
            messages.add(new AgentConversationStore.Message("m" + i, i,
                    i % 2 == 0 ? "assistant" : "user", "message " + i, i));
        JSONObject request = new JSONObject(codec.request(messages, Collections.emptyList(),
                java.time.LocalDate.of(2026, 11, 28), de.thonktank.autosecretary.DebugPreviewFixtures.busyDay()));
        assertEquals(1, request.getInt("contractVersion"));
        assertEquals(20, request.getJSONArray("messages").length());
        assertEquals("message 4", request.getJSONArray("messages").getJSONObject(0)
                .getString("content"));
        assertEquals(0, request.getJSONArray("tasks").length());
        String prompt = request.getJSONArray("messages").getJSONObject(19).getString("content");
        assertTrue(prompt.contains("2026-11-28"));
        assertTrue(prompt.contains("Anziehen"));
        assertFalse(prompt.contains("Duschen"));
        assertEquals("message 23", messages.get(23).body);

        AgentJsonCodec.Turn turn = codec.response(
                "{\"contractVersion\":1,\"message\":\"Alles klar.\",\"proposal\":null}");
        assertEquals("Alles klar.", turn.message);
        assertNull(turn.proposal);
    }

    @Test public void fullTaskProposalRoundTripsAndKeepsConfirmationFingerprint() throws Exception {
        TaskStepDefinition step = new TaskStepDefinition(null, 0, "Kniebeugen", 0, 0,
                new StepPrescription(StepAmount.setsReps(3, 8), RestTimerPolicy.custom(75)),
                "ruhig", StepActivationKind.SCHEDULED);
        TaskDefinition definition = new TaskDefinition("Training", 20, TaskSlot.EVENING,
                Recurrence.WEEKDAYS, 1, 0b0001001, TimeOfDay.EVENING.bit,
                TaskBoundKind.N_TIMES, null, null, 12, null, "zu Hause",
                MissedOccurrenceMode.COLLAPSE, List.of(step));
        String fingerprint = "a".repeat(64);
        AgentTaskChangeSet original = new AgentTaskChangeSet("proposal-1", "Training anpassen",
                List.of(AgentTaskOperation.update(TaskId.of("task-1"), fingerprint, definition)));

        AgentTaskChangeSet decoded = codec.proposal(codec.proposal(original));
        assertEquals("proposal-1", decoded.id);
        assertEquals(1, decoded.operations.size());
        AgentTaskOperation operation = decoded.operations.get(0);
        assertEquals(fingerprint, operation.expectedFingerprint);
        assertEquals("Training", operation.definition.title);
        assertEquals(0b0001001, operation.definition.weekdayMask);
        assertEquals(75, operation.definition.steps.get(0).prescription.rest.customSeconds.intValue());
    }

    @Test public void fullCatalogPayloadIsMeasuredSeparatelyFromTheRecentHistory() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 28);
        var today = DebugPreviewFixtures.busyDay();
        List<AgentConversationStore.Message> messages = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            boolean user = i % 2 != 0;
            messages.add(new AgentConversationStore.Message("m" + i, i,
                    user ? "user" : "assistant", user
                    ? "Welche Vorbereitung fehlt noch für den Termin am Donnerstag?"
                    : "Notiere zuerst die offenen Fragen, prüfe die Unterlagen und reserviere 15 Minuten im Kalender.", i));
        }
        String withoutCatalog = codec.request(messages, List.of(), date, today);
        var historyOnly = new JSONObject(withoutCatalog);
        int baselineBytes = utf8Bytes(withoutCatalog);

        List<TaskCatalog.Item> items = new ArrayList<>();
        for (int i = 1; i <= 1_200; i++) items.add(catalogItem(i, date));
        List<AgentTaskSnapshot> catalog = AgentTaskSnapshot.from(new TaskCatalog(items));
        for (int size : new int[]{100, 500, 1_200}) {
            String payload = codec.request(messages, catalog.subList(0, size), date, today);
            var decoded = new JSONObject(payload);
            var tasks = decoded.getJSONArray("tasks");
            assertEquals(size, tasks.length());
            assertEquals(catalog.get(size - 1).id.value, tasks.getJSONObject(size - 1).getString("id"));
            assertEquals(historyOnly.getJSONArray("messages").toString(),
                    decoded.getJSONArray("messages").toString());
            assertEquals(utf8Bytes(tasks.toString()) - 2, utf8Bytes(payload) - baselineBytes);
            System.out.printf("Agent request: tasks=%d, task-array=%d bytes, baseline=%d bytes, total=%d bytes%n",
                    size, utf8Bytes(tasks.toString()), baselineBytes, utf8Bytes(payload));
        }
    }

    private static TaskCatalog.Item catalogItem(int index, LocalDate date) {
        var id = TaskId.of(String.format(Locale.ROOT, "00000000-0042-4000-8000-%012d", index));
        boolean workout = index % 3 == 0;
        var slot = workout ? TaskSlot.EVENING : TaskSlot.MORNING;
        String title = (workout ? "Krafttraining und Beweglichkeit " : "Termin und Unterlagen vorbereiten ") + index;
        var labels = workout
                ? List.of("Fünf Minuten aufwärmen", "Kniebeugen", "Rudern mit Kurzhanteln", "Schulter und Hüfte mobilisieren")
                : List.of("Einladung und Rückfragen lesen", "Ältere Unterlagen prüfen", "Offene Punkte für das Gespräch sammeln");
        List<TaskStepTemplate> steps = new ArrayList<>();
        for (String label : labels) {
            int position = steps.size();
            StepPrescription prescription = workout && (position == 1 || position == 2)
                    ? new StepPrescription(StepAmount.setsReps(3, 8), RestTimerPolicy.custom(75))
                    : StepPrescription.forAmount(StepAmount.none());
            String stepId = String.format(Locale.ROOT, "00000000-0043-4000-8000-%012d", index * 10 + position);
            steps.add(new TaskStepTemplate(stepId,
                    id, position, label, 0, 0, prescription,
                    position == 0 ? "Bei Zeitdruck reichen die wichtigsten Punkte für den ersten Durchgang." : "",
                    StepActivationKind.SCHEDULED));
        }
        var definition = new TaskDefinition(title, workout ? 40 : 25, slot,
                workout ? Recurrence.WEEKDAYS : Recurrence.ONCE, 1, 0b0101010, TimeOfDay.fromSlot(slot).bit,
                TaskBoundKind.FOREVER, null, null, null, workout ? null : date.plusDays(index % 90),
                "Material bereitlegen und das Ergebnis kurz festhalten. Rückfragen bis zum nächsten Termin notieren.",
                List.of());
        return new TaskCatalog.Item(Task.create(id, definition, date, index),
                steps, List.of(new TaskScheduleEntry("schedule-" + index, id, slot, index)));
    }

    private static int utf8Bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8).length;
    }

    @Test public void followUpStepsAndMalformedFingerprintsAreRejected() {
        String invalid = "{\"id\":\"p\",\"summary\":\"x\",\"operations\":[{"
                + "\"kind\":\"DELETE\",\"taskId\":\"t\","
                + "\"expectedFingerprint\":\"short\",\"definition\":null}]}";
        assertThrows(IllegalArgumentException.class, () -> codec.proposal(invalid));
    }
}
