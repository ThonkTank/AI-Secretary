package de.thonktank.autosecretary.agent;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.json.JSONException;
import org.json.JSONObject;

/** All model and conversation data are read from the installed application or its private storage. */
public final class BundledAssistant implements AgentInference {
    private static final String MODEL = "Qwen3-0.6B-Q8_0.gguf";
    private static final long MODEL_BYTES = 639446688L;
    private final Context app;

    private final AssistantTaskLookup tasks;

    public BundledAssistant(Context app, AssistantTaskLookup tasks) {
        this.app = app.getApplicationContext();
        this.tasks = tasks;
    }

    @Override public synchronized String turn(List<AgentConversationStore.Message> history, Supplier<AssistantDay> day) throws IOException {
        try {
            AssistantPrompt prompt = new AssistantPrompt(history, day, tasks);
            JSONObject today = prompt.todayOverviewIfRequested();
            if (today != null) return today.toString();
            String output = NativeInference.reply(modelFile().getPath(), prompt.text(), prompt.grammar());
            return prompt.response(new JSONObject(output), UUID.randomUUID().toString()).toString();
        } catch (IllegalStateException inferenceFailed) {
            throw new IOException(inferenceFailed.getMessage(), inferenceFailed);
        } catch (JSONException invalid) {
            throw new IOException("Die lokale Antwort konnte nicht gelesen werden.", invalid);
        } catch (LinkageError unavailable) {
            throw new IOException("Die Modelllaufzeit konnte nicht geladen werden.", unavailable);
        }
    }

    private File modelFile() throws IOException {
        // llama.cpp maps the weights from a regular file. AtomicFile also recovers interrupted extraction.
        File file = new File(app.getNoBackupFilesDir(), MODEL);
        if (file.length() == MODEL_BYTES) return file;
        AtomicFile model = new AtomicFile(file);
        FileOutputStream destination = model.startWrite();
        try (InputStream source = app.getAssets().open("assistant/" + MODEL)) {
            byte[] buffer = new byte[256 * 1024];
            int read;
            long count = 0;
            while ((read = source.read(buffer)) != -1) {
                destination.write(buffer, 0, read);
                count += read;
            }
            if (count != MODEL_BYTES) throw new IOException("Das installierte Modell ist unvollständig.");
            model.finishWrite(destination);
        } catch (IOException | RuntimeException failure) {
            model.failWrite(destination);
            throw failure;
        }
        return file;
    }
}
