package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.Utf16;
import de.thonktank.autosecretary.domain.model.TaskDefinition;
import org.json.JSONException;
import org.json.JSONObject;

import de.thonktank.autosecretary.domain.model.AgentTaskSnapshot;
import de.thonktank.autosecretary.agent.AssistantTaskLookup.Name;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Read-only answers. All proposed mutations go through FormInterpreter and review. */
final class AssistantPrompt {
    static final String GRAMMAR = """
            root ::= "{" (today | answer) "}"
            today ::= "\\"heute\\":true"
            answer ::= "\\"antwort\\":" ws string
            string ::= "\\"" ([^"\\\\\\x00-\\x1F] | "\\\\" ["\\\\/bfnrt])* "\\""
            ws ::= " "?
            """;
    private static final String SYSTEM = """
            Beantworte Fragen auf Deutsch. Nutze nur die bereitgestellten Daten.
            Für heute offene Aufgaben: {"heute":true}
            Sonst: {"antwort":"Kurze Antwort auf Deutsch"}
            Du kannst hier nichts ändern. /no_think
            """;
    private final List<AgentConversationStore.Message> history;
    private final StringBuilder catalogContext = new StringBuilder();
    private final String question;
    private final Supplier<AssistantDay> readDay;
    private AssistantDay day;

    AssistantPrompt(List<AgentConversationStore.Message> history, Supplier<AssistantDay> readDay,
                    AssistantTaskLookup tasks) throws JSONException {
        this.history = history;
        this.readDay = readDay;
        question = history.get(history.size() - 1).body;
        if (isDayQuestion(question)) return;
        String search = question.toLowerCase(Locale.ROOT);
        for (Name candidate : tasks.candidates(question, question)) {
            String name = candidate.title;
            int room = 1100 - catalogContext.length() - 1;
            if (room < name.length()) continue;
            String line = name;
            if (search.contains(name.toLowerCase(Locale.ROOT))) {
                AgentTaskSnapshot snapshot = tasks.definition(candidate.id);
                if (snapshot != null && snapshot.definition.title.equals(name)) {
                    TaskDefinition detail = snapshot.definition;
                    List<String> fields = new ArrayList<>();
                    if (!detail.note.isEmpty()) fields.add("note=" + detail.note);
                    fields.add("recurrence=" + detail.recurrence);
                    if (detail.deadlineOn != null) fields.add("deadlineOn=" + detail.deadlineOn);
                    if (detail.estimatedMinutes != null) fields.add("estimatedMinutes=" + detail.estimatedMinutes);
                    fields.add("fallbackSlot=" + detail.fallbackSlot);
                    for (int i = 0; i < detail.steps.size() && i < 12; i++)
                        fields.add(detail.steps.get(i).text);
                    line += " · " + String.join(" · ", fields);
                }
            }
            catalogContext.append('\n').append(Utf16.prefix(line, room));
        }
    }

    // A direct request for the Today list has an exact answer in the local snapshot.
    JSONObject todayOverviewIfRequested() throws JSONException {
        return isDayQuestion(question) ? reply(openToday()) : null;
    }

    static boolean isDayQuestion(String input) {
        String normalized = input.trim().toLowerCase(Locale.GERMAN).replaceFirst("[?!.]+$", "").trim();
        return switch (normalized) {
            case "was steht heute noch an", "was steht heute an", "was steht noch an",
                 "was ist heute noch offen", "was ist heute offen", "was ist heute noch zu tun" -> true;
            default -> false;
        };
    }

    String text() {
        AssistantDay day = day();
        StringBuilder context = new StringBuilder("Datum: ").append(day.date);
        context.append("\nHeute offen (").append(day.items.size()).append(" Aufgaben):");
        for (var item : day.items) {
            String line = "\n" + item.title + ": " + String.join(", ", item.openSteps);
            if (context.length() + line.length() > 2300) {
                context.append("\nWeitere offene Schritte passen nicht in diesen Auszug.");
                break;
            }
            context.append(line);
        }
        for (var item : day.items)
            if (item.key.equals(day.selectedKey)) context.append("\nIm Fokus: ").append(item.title);
        context.append("\nAufgabenkatalog (Auszug):");
        context.append(catalogContext);
        StringBuilder previous = new StringBuilder();
        for (int i = history.size() - 2; i >= 0; i--) {
            var message = history.get(i);
            String line = message.role + ": " + message.body + "\n";
            if (previous.length() + line.length() > 1300) break;
            previous.insert(0, line);
        }
        String user = context + "\nBisheriges Gespräch:\n" + previous + "\nAktueller Auftrag: " + question;
        return "<|im_start|>system\n" + SYSTEM + "<|im_end|>\n<|im_start|>user\n"
                + user.replace("<|", "‹|") + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n";
    }

    JSONObject response(JSONObject result) throws JSONException {
        if (result.has("heute")) return reply(openToday());
        if (result.has("antwort")) return reply(result.getString("antwort"));
        throw new IllegalArgumentException("Bitte formuliere die Frage noch einmal.");
    }

    private AssistantDay day() {
        if (day == null) day = readDay.get();
        return day;
    }

    private String openToday() throws JSONException {
        AssistantDay day = day();
        if (day.items.isEmpty()) return "Für heute sind keine offenen Aufgaben eingetragen.";
        StringBuilder answer = new StringBuilder("Heute ist noch offen:");
        for (var item : day.items) {
            String line = "\n• " + item.title;
            if (!item.openSteps.isEmpty()) line += " · " + String.join(", ", item.openSteps);
            if (answer.length() + line.length() > 7800) {
                answer.append("\nWeitere offene Schritte findest du unter „Heute“.");
                break;
            }
            answer.append(line);
        }
        return answer.toString();
    }

    private static JSONObject reply(String message) throws JSONException {
        return new JSONObject().put("contractVersion", 1).put("message", message);
    }
}
