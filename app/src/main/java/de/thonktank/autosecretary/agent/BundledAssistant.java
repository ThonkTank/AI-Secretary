package de.thonktank.autosecretary.agent;

import android.content.Context;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.TaskEditorViewModel;
import java.util.function.Supplier;
import org.json.JSONException;
import org.json.JSONObject;

/** All model and conversation data are read from the installed application or its private storage. */
public final class BundledAssistant implements AgentInference {
    private static final String MODEL = "Qwen3.5-0.8B-Q6_K.gguf";
    private static final long MODEL_BYTES = 639029504L;
    private final Context app;

    private final AssistantTaskLookup tasks;
    private final Clock clock;

    public BundledAssistant(Context app, AssistantTaskLookup tasks) {
        this(app, tasks, new de.thonktank.autosecretary.SystemClock(
                new de.thonktank.autosecretary.SystemZoneIdProvider()));
    }

    public BundledAssistant(Context app, AssistantTaskLookup tasks, Clock clock) {
        this.app = app.getApplicationContext();
        this.tasks = tasks;
        this.clock = clock;
    }

    private FormInterpreter interpreter() {
        return new FormInterpreter(tasks, clock.today(), TaskEditorViewModel.defaultSlot(clock.time()));
    }

    @Override public AssistantReview checkDuplicates(AssistantReview review) {
        return interpreter().duplicates(review);
    }

    @Override public java.time.LocalDate today() { return clock.today(); }

    @Override public AssistantReview choose(AssistantReview review, int index, String choice) {
        return interpreter().choose(review, index, choice);
    }

    @Override public synchronized AssistantReview review(List<AgentConversationStore.Message> history,
            AssistantReview previous, AtomicBoolean cancelled, BiConsumer<Integer, Integer> progress) throws IOException {
        String input = history.get(history.size() - 1).body;
        if (AssistantPrompt.isDayQuestion(input)) return null;
        try {
            progress.accept(0, 0);
            String path = modelFile(cancelled).getPath();
            return interpreter().interpret(input, previous, cancelled, progress,
                    (prompt, grammar) -> NativeInference.reply(path, prompt, grammar, cancelled));
        } catch (IllegalStateException failure) {
            throw new IOException(failure.getMessage(), failure);
        } catch (LinkageError unavailable) {
            throw new IOException("Die Modelllaufzeit konnte nicht geladen werden.", unavailable);
        }
    }

    @Override public String turn(List<AgentConversationStore.Message> history, Supplier<AssistantDay> day) throws IOException {
        return answer(history, day, new AtomicBoolean());
    }

    @Override public synchronized String answer(List<AgentConversationStore.Message> history, Supplier<AssistantDay> day,
                                                AtomicBoolean cancelled) throws IOException {
        try {
            AssistantPrompt prompt = new AssistantPrompt(history, day, tasks);
            JSONObject today = prompt.todayOverviewIfRequested();
            if (today != null) return today.toString();
            String output = NativeInference.reply(modelFile(cancelled).getPath(), prompt.text(), AssistantPrompt.GRAMMAR, cancelled);
            return prompt.response(new JSONObject(output)).toString();
        } catch (IllegalStateException inferenceFailed) {
            throw new IOException(inferenceFailed.getMessage(), inferenceFailed);
        } catch (JSONException invalid) {
            throw new IOException("Die lokale Antwort konnte nicht gelesen werden.", invalid);
        } catch (LinkageError unavailable) {
            throw new IOException("Die Modelllaufzeit konnte nicht geladen werden.", unavailable);
        }
    }

    private File modelFile(AtomicBoolean cancelled) throws IOException {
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
                if (cancelled.get()) throw new IOException("Verarbeitung abgebrochen.");
                destination.write(buffer, 0, read);
                count += read;
            }
            if (count != MODEL_BYTES) throw new IOException("Das installierte Modell ist unvollständig.");
            model.finishWrite(destination);
            // The previous private copy is a reproducible cache. Retire it only after successful extraction.
            new AtomicFile(new File(app.getNoBackupFilesDir(), "Qwen3-0.6B-Q8_0.gguf")).delete();
        } catch (IOException | RuntimeException failure) {
            model.failWrite(destination);
            throw failure;
        }
        return file;
    }
}
