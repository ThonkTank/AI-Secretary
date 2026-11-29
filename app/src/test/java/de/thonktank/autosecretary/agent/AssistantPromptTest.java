package de.thonktank.autosecretary.agent;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class AssistantPromptTest {
    private static JSONObject task(String id, String name) throws Exception {
        return new JSONObject().put("archived", false).put("id", id).put("fingerprint", "c".repeat(64))
                .put("definition", new JSONObject().put("title", name).put("fallbackSlot", "MORNING")
                        .put("note", "bestehende Notiz"));
    }

    private static AssistantPrompt prompt(String question, JSONArray tasks) throws Exception {
        JSONObject day = new JSONObject().put("date", "2026-11-29").put("today", new JSONArray());
        JSONObject message = new JSONObject().put("role", "user")
                .put("content", question + "\n\nTagesstand der App (Lesekontext):\n" + day);
        return new AssistantPrompt(new JSONObject().put("tasks", tasks)
                .put("messages", new JSONArray().put(message)));
    }

    @Test public void duplicateNameAsksForIdentityBeforeProducingAnOperation() throws Exception {
        JSONArray tasks = new JSONArray().put(task("a", "Einkauf")).put(task("b", "Einkauf"));
        JSONObject rename = new JSONObject().put("umbenennen", "Einkauf").put("neuerTitel", "Markt");
        JSONObject reply = prompt("Benenne Einkauf in Markt um", tasks).response(rename, "proposal");
        assertFalse(reply.has("proposal"));
        assertTrue(reply.getString("message").contains("#b"));
        JSONObject confirmedTarget = prompt("Die Aufgabe #b", tasks).response(rename, "proposal")
                .getJSONObject("proposal").getJSONArray("operations").getJSONObject(0);
        assertEquals("b", confirmedTarget.getString("taskId"));
        assertEquals("c".repeat(64), confirmedTarget.getString("expectedFingerprint"));
        assertEquals("bestehende Notiz", confirmedTarget.getJSONObject("definition").getString("note"));
    }

    @Test public void clarificationRestoresRequestedActionAndExactGermanTitle() throws Exception {
        JSONArray tasks = new JSONArray().put(task("a", "Einkauf")).put(task("b", "Einkauf"));
        String question = "Benenne Einkauf in Wochenendeinkauf um.";
        JSONObject rename = new JSONObject().put("umbenennen", "Einkauf").put("neuerTitel", "Wochenende");
        String choices = prompt(question, tasks).response(rename, "p").getString("message");
        JSONArray messages = new JSONArray().put(new JSONObject().put("role", "user").put("content", question))
                .put(new JSONObject().put("role", "assistant").put("content", choices))
                .put(new JSONObject().put("role", "user").put("content",
                        "#b\n\nTagesstand der App (Lesekontext):\n{\"date\":\"2026-11-29\",\"today\":[]}"));
        AssistantPrompt clarified = new AssistantPrompt(new JSONObject().put("tasks", tasks).put("messages", messages));
        assertTrue(clarified.text().contains(question));
        JSONObject op = clarified.response(rename, "p").getJSONObject("proposal")
                .getJSONArray("operations").getJSONObject(0);
        assertEquals("b", op.getString("taskId"));
        assertEquals("Wochenendeinkauf", op.getJSONObject("definition").getString("title"));
    }

    @Test public void overviewUsesCurrentDataAndLeavesSpecificQuestionsToTheModel() throws Exception {
        JSONArray tasks = new JSONArray();
        assertEquals("Für heute sind keine offenen Aufgaben eingetragen.",
                prompt("Was steht heute noch an?", tasks).todayOverviewIfRequested().getString("message"));
        assertNull(prompt("Was steht heute bei Einkauf an?", tasks).todayOverviewIfRequested());
    }

    @Test public void largeCatalogKeepsNamedTaskWithinPromptBudget() throws Exception {
        JSONArray tasks = new JSONArray();
        for (int i = 0; i < 500; i++) tasks.put(task("id" + i, "Aufgabe Nummer " + i));
        tasks.put(task("ziel", "Gartentor reparieren"));
        AssistantPrompt prompt = prompt("Was weißt du über Gartentor reparieren?", tasks);
        assertTrue(prompt.text().contains("Gartentor reparieren · note=bestehende Notiz"));
        assertTrue(prompt.text().length() < 4000);
    }
}
