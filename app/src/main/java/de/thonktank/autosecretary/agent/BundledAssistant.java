package de.thonktank.autosecretary.agent;

import android.content.Context;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import de.thonktank.autosecretary.Clock;
import de.thonktank.autosecretary.TaskEditorViewModel;
import java.util.function.Supplier;
import org.json.JSONException;
import org.json.JSONObject;

/** All model and conversation data are read from the installed application or its private storage. */
public final class BundledAssistant implements AgentInference {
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
            AssistantReview previous, AtomicBoolean cancelled, Progress progress) throws IOException {
        String input = history.get(history.size() - 1).body;
        if (AssistantPrompt.isDayQuestion(input)) return null;
        try {
            progress.accept(0, 0);
            String path = BundledModel.file(app, cancelled).getPath();
            return interpreter().interpret(input, previous, cancelled, progress,
                    (prompt, grammar) -> NativeInference.reply(path, prompt, grammar, cancelled, progress::onInput));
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
            String output = NativeInference.reply(BundledModel.file(app, cancelled).getPath(), prompt.text(), AssistantPrompt.GRAMMAR, cancelled);
            return prompt.response(new JSONObject(output)).toString();
        } catch (IllegalStateException inferenceFailed) {
            throw new IOException(inferenceFailed.getMessage(), inferenceFailed);
        } catch (JSONException invalid) {
            throw new IOException("Die lokale Antwort konnte nicht gelesen werden.", invalid);
        } catch (LinkageError unavailable) {
            throw new IOException("Die Modelllaufzeit konnte nicht geladen werden.", unavailable);
        }
    }

}
