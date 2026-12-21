package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;
import android.content.Context;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class BundledAssistantInstrumentationTest {
    @Test @SdkSuppress(minSdkVersion = 35)
    public void installedWeightsAnswerGermanQuestionAndProposeNewTask() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        AgentInference assistant = de.thonktank.autosecretary.AutoSecretaryApplication.from(context)
                .container().agentInference;
        var day = new AssistantDay(java.time.LocalDate.of(2026, 11, 29), java.util.List.of(
                new AssistantDay.Item("OCCURRENCE:e", "Einkauf", java.util.List.of("Brot kaufen"))), null);
        AgentJsonCodec.Turn today = ask(assistant, day, "Was steht heute noch an?");
        assertNull(today.proposal);
        assertTrue(today.message, today.message.contains("Brot"));
        long start = SystemClock.elapsedRealtime();
        var question = new AgentConversationStore.Message("q", 1, "user", "Lege eine Aufgabe Staubsaugen an.", 0);
        var readings = new java.util.ArrayList<Integer>();
        AssistantReview create = assistant.review(java.util.List.of(question), null,
                new java.util.concurrent.atomic.AtomicBoolean(), new AgentInference.Progress() {
                    @Override public void accept(Integer done, Integer total) { }
                    @Override public void onInput(int percent) { readings.add(percent); }
                });
        android.util.Log.i("BundledAssistantTest", "First model proposal incl. extraction in ms: "
                + (SystemClock.elapsedRealtime() - start));
        assertNotNull(create);
        assertFalse(readings.isEmpty());
        assertEquals(100, (int) readings.get(readings.size() - 1));
        assertEquals(1, create.getRows().size());
        var row = create.getRows().get(0);
        assertEquals("Staubsaugen", row.getDraft().title);
        assertNull(row.getDraft().estimatedMinutes);
        assertFalse(row.getQuestions().isEmpty());
        if ("50".equals(InstrumentationRegistry.getArguments().getString("assistantParity"))) {
            AssistantDeviceParity.run(context);
        }
        if ("true".equals(InstrumentationRegistry.getArguments().getString("assistantEveryday"))) {
            AssistantDeviceParity.everyday(context);
        }
    }

    private static AgentJsonCodec.Turn ask(AgentInference assistant, AssistantDay day, String text)
            throws Exception {
        var question = new AgentConversationStore.Message("q", 1, "user", text, 0);
        return new AgentJsonCodec().response(assistant.turn(java.util.List.of(question), () -> day));
    }
}
