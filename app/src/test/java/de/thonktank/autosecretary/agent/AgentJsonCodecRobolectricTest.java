package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;

import de.thonktank.autosecretary.domain.model.*;
import java.util.Collections;
import java.util.List;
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
            messages.add(new AgentConversationStore.Message("m" + i,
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

    @Test public void followUpStepsAndMalformedFingerprintsAreRejected() {
        String invalid = "{\"id\":\"p\",\"summary\":\"x\",\"operations\":[{"
                + "\"kind\":\"DELETE\",\"taskId\":\"t\","
                + "\"expectedFingerprint\":\"short\",\"definition\":null}]}";
        assertThrows(IllegalArgumentException.class, () -> codec.proposal(invalid));
    }
}
