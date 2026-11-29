package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;
import android.content.Context;
import android.os.SystemClock;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class BundledAssistantInstrumentationTest {
    @Test @SdkSuppress(minSdkVersion = 35, maxSdkVersion = 35)
    public void installedWeightsAnswerGermanQuestionAndProposeNewTask() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        BundledAssistant assistant = new BundledAssistant(context);
        JSONObject day = new JSONObject().put("date", "2026-11-29").put("today", new JSONArray()
                .put(new JSONObject().put("title", "Einkauf").put("openSteps", new JSONArray().put("Brot kaufen"))));
        AgentJsonCodec.Turn today = ask(assistant, day, "Was steht heute noch an?");
        assertNull(today.proposal);
        assertTrue(today.message, today.message.contains("Brot"));
        long start = SystemClock.elapsedRealtime();
        AgentJsonCodec.Turn create = ask(assistant, day, "Lege eine Aufgabe Staubsaugen an.");
        android.util.Log.i("BundledAssistantTest", "First model proposal incl. extraction in ms: "
                + (SystemClock.elapsedRealtime() - start));
        assertNotNull(create.message, create.proposal);
        assertEquals("Staubsaugen", create.proposal.operations.get(0).definition.title);
    }

    private static AgentJsonCodec.Turn ask(BundledAssistant assistant, JSONObject day, String text)
            throws Exception {
        JSONObject message = new JSONObject().put("role", "user")
                .put("content", text + "\n\nTagesstand der App (Lesekontext):\n" + day);
        String request = new JSONObject().put("tasks", new JSONArray()).put("messages",
                new JSONArray().put(message)).toString();
        return new AgentJsonCodec().response(assistant.turn(request));
    }
}
