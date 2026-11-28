package de.thonktank.autosecretary.agent;

import de.thonktank.autosecretary.domain.model.*;
import de.thonktank.autosecretary.presentation.today.TodayUiModel;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** One strict wire contract shared by the Android client and the gateway. */
public final class AgentJsonCodec {
    public static final int MAX_HISTORY = 20;

    public static final class Turn {
        public final String message;
        public final AgentTaskChangeSet proposal;

        Turn(String message, AgentTaskChangeSet proposal) {
            this.message = message;
            this.proposal = proposal;
        }
    }

    public String request(List<AgentConversationStore.Message> messages,
                          List<AgentTaskSnapshot> tasks, LocalDate date, TodayUiModel today) {
        try {
            JSONObject root = new JSONObject().put("contractVersion", 1)
                    .put("conversationId", "local");
            JSONArray history = new JSONArray();
            int first = Math.max(0, messages.size() - MAX_HISTORY);
            for (int i = first; i < messages.size(); i++) {
                AgentConversationStore.Message message = messages.get(i);
                String content = message.body;
                if (i == messages.size() - 1 && "user".equals(message.role))
                    content += "\n\nTagesstand der App (Lesekontext):\n" + dayContext(date, today);
                history.put(new JSONObject().put("role", message.role).put("content", content));
            }
            JSONArray catalog = new JSONArray();
            for (AgentTaskSnapshot task : tasks) catalog.put(snapshot(task));
            return root.put("messages", history).put("tasks", catalog).toString();
        } catch (JSONException impossible) {
            throw new IllegalStateException("Agent request could not be serialized", impossible);
        }
    }

    private JSONObject dayContext(LocalDate date, TodayUiModel today) throws JSONException {
        JSONArray tasks = new JSONArray();
        for (TodayUiModel.OpenTask task : today.openTasks) {
            JSONArray steps = new JSONArray();
            for (var step : task.detail.steps) if (!step.isDone()) steps.put(step.title);
            tasks.put(new JSONObject().put("execution", task.row.actionTarget.item.key())
                    .put("title", task.row.title).put("openSteps", steps));
        }
        JSONObject context = new JSONObject().put("date", date.toString()).put("today", tasks);
        if (today.focus != null)
            context.put("selectedExecution", today.focus.actionTarget.item.key())
                    .put("selectedTitle", today.focus.title());
        return context;
    }

    public Turn response(String json) {
        try {
            JSONObject root = new JSONObject(json);
            if (root.optInt("contractVersion", -1) != 1)
                throw new IllegalArgumentException("Unbekannte Gateway-Antwort.");
            String message = required(root, "message", 1, 8000);
            AgentTaskChangeSet proposal = root.isNull("proposal") || !root.has("proposal")
                    ? null : changeSet(root.getJSONObject("proposal"));
            return new Turn(message, proposal);
        } catch (JSONException invalid) {
            throw new IllegalArgumentException("Gateway-Antwort ist kein gültiges JSON.", invalid);
        }
    }

    public String proposal(AgentTaskChangeSet value) {
        try { return changeSet(value).toString(); }
        catch (JSONException impossible) {
            throw new IllegalStateException("Proposal could not be serialized", impossible);
        }
    }

    public AgentTaskChangeSet proposal(String json) {
        try { return changeSet(new JSONObject(json)); }
        catch (JSONException invalid) {
            throw new IllegalArgumentException("Gespeicherter Vorschlag ist beschädigt.", invalid);
        }
    }

    private static JSONObject snapshot(AgentTaskSnapshot task) throws JSONException {
        return new JSONObject().put("id", task.id.value).put("archived", task.archived)
                .put("fingerprint", task.fingerprint)
                .put("definition", definition(task.definition));
    }

    private static JSONObject changeSet(AgentTaskChangeSet value) throws JSONException {
        JSONArray operations = new JSONArray();
        for (AgentTaskOperation operation : value.operations) {
            JSONObject item = new JSONObject().put("kind", operation.kind.name());
            putNullable(item, "taskId", operation.taskId == null ? null : operation.taskId.value);
            putNullable(item, "expectedFingerprint", operation.expectedFingerprint);
            if (operation.definition == null) item.put("definition", JSONObject.NULL);
            else item.put("definition", definition(operation.definition));
            operations.put(item);
        }
        return new JSONObject().put("id", value.id).put("summary", value.summary)
                .put("operations", operations);
    }

    private static AgentTaskChangeSet changeSet(JSONObject value) throws JSONException {
        String id = required(value, "id", 1, 120);
        String summary = required(value, "summary", 1, 500);
        JSONArray values = value.getJSONArray("operations");
        if (values.length() < 1 || values.length() > AgentTaskChangeSet.MAX_OPERATIONS)
            throw new IllegalArgumentException("Vorschlag enthält zu viele Änderungen.");
        List<AgentTaskOperation> operations = new ArrayList<>();
        for (int i = 0; i < values.length(); i++) {
            JSONObject item = values.getJSONObject(i);
            AgentTaskOperation.Kind kind = enumValue(AgentTaskOperation.Kind.class,
                    required(item, "kind", 1, 20));
            if (kind == AgentTaskOperation.Kind.CREATE)
                operations.add(AgentTaskOperation.create(definition(item.getJSONObject("definition"))));
            else {
                TaskId taskId = TaskId.of(required(item, "taskId", 1, 120));
                String fingerprint = required(item, "expectedFingerprint", 64, 64);
                operations.add(kind == AgentTaskOperation.Kind.UPDATE
                        ? AgentTaskOperation.update(taskId, fingerprint,
                        definition(item.getJSONObject("definition")))
                        : AgentTaskOperation.delete(taskId, fingerprint));
            }
        }
        return new AgentTaskChangeSet(id, summary, operations);
    }

    private static JSONObject definition(TaskDefinition value) throws JSONException {
        JSONObject result = new JSONObject().put("title", value.title)
                .put("fallbackSlot", value.fallbackSlot.name())
                .put("recurrence", value.recurrence.name())
                .put("intervalDays", value.intervalDays)
                .put("weekdayMask", value.weekdayMask)
                .put("timeOfDayMask", value.timeOfDayMask)
                .put("boundKind", value.boundKind.name())
                .put("note", value.note)
                .put("missedOccurrenceMode", value.missedOccurrenceMode.name());
        putNullable(result, "estimatedMinutes", value.estimatedMinutes);
        putNullable(result, "boundUntilOn", date(value.boundUntilOn));
        putNullable(result, "boundWeeks", value.boundWeeks);
        putNullable(result, "remainingCount", value.remainingCount);
        putNullable(result, "deadlineOn", date(value.deadlineOn));
        JSONArray steps = new JSONArray();
        for (TaskStepDefinition step : value.steps) steps.put(step(step));
        return result.put("steps", steps);
    }

    private static TaskDefinition definition(JSONObject value) throws JSONException {
        JSONArray stepValues = value.getJSONArray("steps");
        if (stepValues.length() > 100)
            throw new IllegalArgumentException("Eine Aufgabe darf höchstens 100 Schritte haben.");
        List<TaskStepDefinition> steps = new ArrayList<>();
        for (int i = 0; i < stepValues.length(); i++) steps.add(step(stepValues.getJSONObject(i), i));
        return new TaskDefinition(required(value, "title", 1, 120),
                optionalInt(value, "estimatedMinutes"),
                enumValue(TaskSlot.class, required(value, "fallbackSlot", 1, 30)),
                enumValue(Recurrence.class, required(value, "recurrence", 1, 30)),
                value.getInt("intervalDays"), value.getInt("weekdayMask"),
                value.getInt("timeOfDayMask"),
                enumValue(TaskBoundKind.class, required(value, "boundKind", 1, 30)),
                optionalDate(value, "boundUntilOn"), optionalInt(value, "boundWeeks"),
                optionalInt(value, "remainingCount"), optionalDate(value, "deadlineOn"),
                value.optString("note", ""),
                enumValue(MissedOccurrenceMode.class,
                        required(value, "missedOccurrenceMode", 1, 40)), steps);
    }

    private static JSONObject step(TaskStepDefinition value) throws JSONException {
        JSONObject result = new JSONObject().put("position", value.position)
                .put("text", value.text).put("weekdayMask", value.weekdayMask)
                .put("intervalDays", value.intervalDays).put("note", value.note)
                .put("activationKind", value.activationKind.name());
        putNullable(result, "id", value.id);
        JSONObject amount = new JSONObject().put("kind", value.prescription.amount.kind().name());
        if (value.prescription.amount instanceof StepAmount.SetsReps) {
            StepAmount.SetsReps sets = (StepAmount.SetsReps) value.prescription.amount;
            amount.put("sets", sets.sets).put("repetitions", sets.repetitions);
        } else if (value.prescription.amount instanceof StepAmount.Repetitions)
            amount.put("repetitions", ((StepAmount.Repetitions) value.prescription.amount).repetitions);
        else if (value.prescription.amount instanceof StepAmount.Duration)
            amount.put("seconds", ((StepAmount.Duration) value.prescription.amount).seconds);
        JSONObject rest = new JSONObject().put("mode", value.prescription.rest.mode.name());
        putNullable(rest, "customSeconds", value.prescription.rest.customSeconds);
        return result.put("amount", amount).put("rest", rest);
    }

    private static TaskStepDefinition step(JSONObject value, int position) throws JSONException {
        JSONObject amountValue = value.getJSONObject("amount");
        StepAmountKind kind = enumValue(StepAmountKind.class,
                required(amountValue, "kind", 1, 30));
        StepAmount amount;
        if (kind == StepAmountKind.SETS_REPS)
            amount = StepAmount.setsReps(amountValue.getInt("sets"),
                    amountValue.getInt("repetitions"));
        else if (kind == StepAmountKind.REPS)
            amount = StepAmount.repetitions(amountValue.getInt("repetitions"));
        else if (kind == StepAmountKind.DURATION)
            amount = StepAmount.duration(amountValue.getInt("seconds"));
        else amount = StepAmount.none();
        JSONObject restValue = value.getJSONObject("rest");
        RestTimerPolicy rest = RestTimerPolicy.fromStorage(
                required(restValue, "mode", 1, 20), optionalInt(restValue, "customSeconds"));
        String id = optionalString(value, "id");
        return new TaskStepDefinition(id, position, required(value, "text", 1, 240),
                value.getInt("weekdayMask"), value.getInt("intervalDays"),
                new StepPrescription(amount, rest), value.optString("note", ""),
                enumValue(StepActivationKind.class,
                        required(value, "activationKind", 1, 30)));
    }

    private static void putNullable(JSONObject target, String name, Object value)
            throws JSONException {
        target.put(name, value == null ? JSONObject.NULL : value);
    }

    private static String date(LocalDate value) { return value == null ? null : value.toString(); }

    private static LocalDate optionalDate(JSONObject value, String name) throws JSONException {
        String text = optionalString(value, name);
        return text == null ? null : LocalDate.parse(text);
    }

    private static Integer optionalInt(JSONObject value, String name) throws JSONException {
        return !value.has(name) || value.isNull(name) ? null : value.getInt(name);
    }

    private static String optionalString(JSONObject value, String name) throws JSONException {
        return !value.has(name) || value.isNull(name) ? null : value.getString(name);
    }

    private static String required(JSONObject value, String name, int minimum, int maximum)
            throws JSONException {
        String text = value.getString(name).trim();
        if (text.length() < minimum || text.length() > maximum)
            throw new IllegalArgumentException("Ungültiges Feld: " + name);
        return text;
    }

    private static <T extends Enum<T>> T enumValue(Class<T> type, String value) {
        try { return Enum.valueOf(type, value); }
        catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Ungültiger Wert " + value, invalid);
        }
    }
}
