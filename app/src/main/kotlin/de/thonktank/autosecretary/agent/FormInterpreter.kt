package de.thonktank.autosecretary.agent

import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.Utf16
import de.thonktank.autosecretary.EditorUiState
import de.thonktank.autosecretary.TaskEditorDraft
import de.thonktank.autosecretary.domain.model.AgentTaskOperation.Kind
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskSlot
import android.util.JsonReader
import java.io.StringReader
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.function.BiConsumer

/** Turns a sequence of constrained model decisions into editable, non-executable drafts. */
class FormInterpreter(
    private val catalog: AssistantTaskLookup,
    private val day: LocalDate,
    private val slot: TaskSlot,
) {
    fun interface Model { fun generate(prompt: String, grammar: String): String }

    fun interpret(input: String, previous: AssistantReview?, cancelled: AtomicBoolean,
                  progress: BiConsumer<Int, Int>, model: Model): AssistantReview? {
        require(input.length <= AssistantReview.MAX_INPUT)
        val rows = previous?.rows?.toMutableList() ?: mutableListOf()
        val parts = split(input)
        val groups = mutableListOf<Group>()
        var last: Group? = null
        for ((index, part) in parts.withIndex()) {
            check(!cancelled.get()) { "Verarbeitung abgebrochen." }
            progress.accept(index, parts.size)
            val context = buildString {
                if (previous != null) {
                    append("Offene Vorschau. Beziehe Antworten mit Entwurf auf: ")
                    val relevant = previous.rows.sortedBy {
                        when {
                            it.draft.title.isNotBlank() && part.contains(it.draft.title, true) -> 0
                            it.selected && it.questions.isNotEmpty() -> 1
                            else -> 2
                        }
                    }
                    append(Utf16.prefix(relevant.joinToString("; ") {
                        (it.draft.title + " " + it.questions.joinToString()).trim()
                    }, 650))
                    append("\nAntwort: ")
                }
                if (last != null && bullet.containsMatchIn(part)) append("Fortsetzung für ${Utf16.prefix(last.title, 120)}:\n")
            }
            val result = generateSection(part, context, model, cancelled)
            check(!cancelled.get()) { "Verarbeitung abgebrochen." }
            if (previous == null) {
                if (result.length() == 1 && result.getJSONObject(0).has("Frage"))
                    checkRequest(part, result, model)
                else refineHeader(part, result, model)
            }
            check(!cancelled.get()) { "Verarbeitung abgebrochen." }
            val evidence = FormEvidence(part)
            val lines = alignedLines(part, result)
            val start = groups.size
            for (i in 0 until result.length()) {
                val entry = result.getJSONObject(i)
                val checks = evidence.check(entry, lines?.get(i))
                if (checks.isNotEmpty()) entry.warn(checks.joinToString(" "))
                val action = actions.single { entry.has(it) }
                when (action) {
                    "Frage", "Rückfrage" -> {
                        if (action == "Frage" && parts.size == 1 && result.length() == 1) return null
                        val question = if (action == "Frage") "Ist dieser Abschnitt eine Frage oder eine weitere Aufgabe?"
                            else entry.getString(action)
                        if (previous != null) throw IllegalArgumentException(question)
                        last = Group("neu", "", part, JSONArray().put(JSONObject()
                            .put("neu", "").put("unklar", question)))
                        groups.add(last)
                    }
                    "Schritt", "Schritt ändern", "Schritt entfernen" -> {
                        val group = last ?: throw IllegalArgumentException("Zu welcher Aufgabe gehört dieser Schritt?")
                        if (i == 0) group.source += "\n" + part
                        group.entries.put(entry)
                    }
                    else -> {
                        last = Group(action, entry.getString(action).trim(), part, JSONArray().put(entry))
                        groups.add(last)
                    }
                }
            }
            evidence.unassigned()?.let { warning ->
                val touched = groups.drop(start).ifEmpty { listOfNotNull(last) }
                touched.forEach { it.entries.getJSONObject(0).warn(warning) }
            }
        }
        progress.accept(parts.size, parts.size)
        for (group in groups) {
            check(!cancelled.get())
            val entry = group.entries.getJSONObject(0)
            val title = group.title
            if (group.action == "Entwurf") {
                val except = entry.optString("außer")
                val matching = rows.indices.filter {
                    val row = rows[it]
                    (title.equals("alle", true) || key(row.draft.title) == key(title)) &&
                        row.kind != Kind.DELETE && !row.needsTarget &&
                        (except.isEmpty() || !row.draft.title.contains(except, true))
                }
                require(matching.isNotEmpty() && (matching.size == 1 || title.equals("alle", true))) {
                    "Welche Aufgabe in der Vorschau meinst du mit „$title“?"
                }
                if (except.isNotEmpty()) require(rows.count { it.draft.title.contains(except, true) } == 1) {
                    "Welche Aufgabe soll ausgenommen werden?"
                }
                matching.forEach { rows[it] = apply(rows[it], group.entries, false) }
                continue
            }
            val kind = when (group.action) {
                "neu" -> Kind.CREATE
                "ändern" -> Kind.UPDATE
                "löschen" -> Kind.DELETE
                else -> error("Unbekannter Auftrag")
            }
            val blank = EditorUiState.create(slot).draft.copy(title = title, recurrence = Recurrence.ONCE,
                timeOfDayMask = 0, intervalDays = 1)
            val row = ReviewRow(kind, group.source, blank)
            if (kind == Kind.CREATE) {
                rows.add(apply(row, group.entries, true))
                continue
            }
            val matches = catalog.matches(title, group.source)
            if (matches.size != 1 || title.isBlank() || !group.source.contains(title, true)) {
                val candidates = matches.ifEmpty { catalog.candidates(title, group.source).take(8) }
                rows.add(row.copy(pendingFields = group.entries.toString(),
                    questions = listOf("Welche bestehende Aufgabe ist mit „$title“ gemeint?"),
                    choices = candidates.map { "${it.title} · ${it.slot} · #${it.id}" }))
                continue
            }
            val id = matches.single().id
            val prior = rows.indexOfFirst { it.target == id }
            if (prior >= 0) {
                require(kind == Kind.UPDATE && rows[prior].kind == Kind.UPDATE) {
                    "„$title“ wurde mehrfach zum Löschen oder zugleich zum Ändern vorgeschlagen. Was soll gelten?"
                }
                rows[prior] = apply(rows[prior], group.entries, false)
            } else rows.add(bind(row, id, group.entries))
        }
        require(groups.isNotEmpty()) { "Welche Aufgaben möchtest du planen?" }
        return duplicates(AssistantReview(previous?.id ?: UUID.randomUUID().toString(),
            (previous?.revision ?: -1) + 1, rows))
    }

    private fun bind(row: ReviewRow, id: String, entries: JSONArray): ReviewRow {
        val snapshot = requireNotNull(catalog.definition(id)) { "Die Aufgabe ist nicht mehr verfügbar." }
        val original = TaskEditorDraft.from(snapshot.definition)
        val bound = row.copy(target = id, original = original, draft = original, fingerprint = snapshot.fingerprint,
            choices = emptyList(), questions = emptyList(), pendingFields = "", selected = row.kind != Kind.DELETE)
        return if (row.kind == Kind.DELETE) bound else apply(bound, entries, false)
    }

    fun choose(review: AssistantReview, index: Int, choice: String): AssistantReview {
        val row = review.rows[index]
        require(row.needsTarget && choice in row.choices)
        val id = choice.substringAfterLast(" · #")
        require(review.rows.none { it.target == id }) { "Diese Aufgabe ist schon in der Vorschau." }
        return duplicates(review.replace(index, bind(row, id, JSONArray(row.pendingFields))))
    }

    fun duplicates(review: AssistantReview): AssistantReview {
        val titles = review.rows.filter { it.kind == Kind.CREATE }.groupingBy { key(it.draft.title) }.eachCount()
        val found = catalog.duplicates(titles.keys)
        return review.copy(rows = review.rows.map {
            val name = key(it.draft.title)
            it.copy(duplicate = it.kind == Kind.CREATE && (name in found || (titles[name] ?: 0) > 1))
        })
    }

    private fun apply(row: ReviewRow, entries: JSONArray, creating: Boolean): ReviewRow {
        val first = entries.getJSONObject(0)
        val task = FormValues(day, fields(first))
        var draft = task.task(row.draft, creating)
        val questions = row.questions.filterNot {
            when (it) {
                FormValues.RHYTHM -> listOf("Rhythmus", "Wochentage", "Intervall", "bis").any(first::has)
                FormValues.TIME -> first.has("Tageszeit") || draft.recurrence == Recurrence.ONCE
                FormValues.DAYS -> first.has("Wochentage")
                else -> false
            }
        }.toMutableList()
        questions.addAll(task.questions)
        if (creating && !row.source.contains(row.draft.title, true))
            questions.add("Passt der vorgeschlagene Titel „${row.draft.title}“?")
        val steps = draft.steps.toMutableList()
        var next = draft.nextDraftIdentity
        for (i in 1 until entries.length()) {
            val item = entries.getJSONObject(i)
            val action = actions.single { item.has(it) }
            val name = item.getString(action).trim()
            if (action == "Schritt") {
                if (name.isBlank() && creating) continue
                if (name.isBlank() || name.length > 240) questions.add("Bitte prüfe den Schritttitel (1 bis 240 Zeichen).")
            }
            val oldIndex = if (action == "Schritt") null else steps.indices.singleOrNull { key(steps[it].text) == key(name) }
            if (oldIndex == null && action != "Schritt") {
                questions.add("Welcher Schritt ist mit „$name“ gemeint?")
                continue
            }
            val old = if (oldIndex == null) EditorStepState.blank(next++).withText(name)
                else steps.removeAt(oldIndex)
            if (action == "Schritt entfernen") continue
            val step = FormValues(day, fields(item))
            val position = item.optString("Position").toIntOrNull()?.minus(1) ?: oldIndex ?: steps.size
            if (position !in 0..steps.size) questions.add("An welche Position gehört „$name“?")
            val value = step.step(old, draft.recurrence != Recurrence.ONCE)
            if (value.prescription.amount.isValid()) questions.removeAll { it.endsWith("pro Satz bei „$name“?") }
            steps.add(position.coerceIn(0, steps.size), value)
            questions.addAll(step.questions)
        }
        if (creating && steps.size > 100) questions.add("Bitte prüfe die mehr als 100 erkannten Schritte.")
        draft = draft.copy(steps = steps, nextDraftIdentity = next)
        if (draft.recurrence == Recurrence.ONCE && steps.any { it.intervalDays != null || it.weekdayMask != 0 })
            questions.add("Schrittrhythmen benötigen eine wiederkehrende Aufgabe.")
        if (row.kind == Kind.UPDATE && draft.snapshot() == row.original?.snapshot())
            questions.add("Was soll an „${draft.title}“ geändert werden?")
        return row.copy(draft = draft, questions = questions.distinct(),
            allowDuplicate = row.allowDuplicate && draft.title == row.draft.title)
    }

    private fun fields(item: JSONObject) = item.keys().asSequence().filterNot { it in actions }
        .associateWith { item.getString(it) }

    private fun generateSection(source: String, context: String, model: Model, cancelled: AtomicBoolean): JSONArray {
        // The native runtime reports its token budget as an argument error. Retry that
        // section once with a shorter-answer instruction. Never retry a cancellation.
        for (request in listOf(context, context + "Antworte kurz. Jede Aufgabe und jeden Schritt nur einmal ausgeben.\n")) {
            check(!cancelled.get()) { "Verarbeitung abgebrochen." }
            try {
                val response = model.generate(FormPrompt.text(source, request, false), FormPrompt.GRAMMAR)
                val entries = decode(response, source)
                if (entries.length() > 0) return entries
            } catch (_: java.io.IOException) {
                // Incomplete JSON cannot safely be used as a partial instruction.
            } catch (_: IllegalArgumentException) {
                // The prompt or answer exceeded the local model's limit.
            }
        }
        return JSONArray().put(JSONObject().put("Rückfrage",
            "Bitte prüfe diesen Abschnitt. Die Modellantwort war unvollständig."))
    }

    // A polite request can look like a question. A conflicting second reading may only
    // offer a single new draft for explicit review, never modify an existing task.
    private fun checkRequest(source: String, entries: JSONArray, model: Model) {
        val answer = try {
            decode(model.generate(FormPrompt.text(source, "", true), FormPrompt.GRAMMAR), source)
        } catch (_: java.io.IOException) { return }
          catch (_: IllegalArgumentException) { return }
        if (answer.length() != 1) return
        val task = answer.getJSONObject(0)
        if (task.optString("neu").isBlank() || actions.any { it != "neu" && task.has(it) }) return
        task.warn("Soll daraus eine Aufgabe werden? Bitte prüfe Titel und Zeitplan im Editor.")
        entries.put(0, task)
    }

    // Narrow the evidence scope only after the model has aligned the heading and each step.
    private fun alignedLines(source: String, entries: JSONArray): List<String>? {
        val lines = source.lines().filter(String::isNotBlank)
        if (lines.size < 2 || lines.size != entries.length()) return null
        val head = entries.getJSONObject(0)
        val title = head.optString("neu")
        val first = lines.first()
        if (title.isBlank() || !first.contains(title, true)) return null
        if ((1 until lines.size).any { i ->
                val name = entries.getJSONObject(i).optString("Schritt")
                name.isBlank() || !lines[i].contains(name, true)
            }) return null
        return lines
    }

    private fun refineHeader(source: String, entries: JSONArray, model: Model) {
        val head = entries.getJSONObject(0)
        val title = head.optString("neu")
        if (title.isBlank()) return
        val single = entries.length() == 1 && '\n' !in source && source.contains(title, true)
        val first = if (single) source else alignedLines(source, entries)?.first() ?: return
        val original = FormEvidence(first)
        original.check(JSONObject(head.toString()))
        if (original.unassigned() == null) return
        val candidate = try {
            decode(model.generate(FormPrompt.header(first), FormPrompt.HEADER_GRAMMAR), first).optJSONObject(0)
        } catch (_: java.io.IOException) { null }
          catch (_: IllegalArgumentException) { null } ?: return
        val proposed = candidate.optString("neu")
        if (!proposed.startsWith(title, true) || !first.contains(proposed, true)) return
        val checked = FormEvidence(first)
        if (checked.check(candidate).isNotEmpty() || checked.unassigned() != null) return
        // Do not discard any field previously quoted verbatim from the source.
        for (field in head.keys()) {
            val value = head.getString(field)
            if (field != "neu" && (single || first.contains(value, true)) && candidate.optString(field) != value) return
        }
        if (head.has("unklar")) candidate.warn(head.getString("unklar"))
        entries.put(0, candidate)
    }

    // JSONObject silently overwrites repeated keys. Preserve such conflicts as a review question.
    private fun decode(raw: String, source: String): JSONArray = JsonReader(StringReader(raw)).use { reader ->
        val array = JSONArray()
        val durations = mutableMapOf<Int, MutableSet<String>>()
        reader.beginArray()
        while (reader.hasNext()) {
            reader.beginObject()
            val entry = JSONObject()
            val conflicts = mutableSetOf<String>()
            while (reader.hasNext()) {
                val name = reader.nextName()
                val value = reader.nextString()
                if (!entry.has(name)) {
                    entry.put(name, value)
                } else if (name == "Dauer") {
                    durations.getOrPut(array.length()) { mutableSetOf(entry.getString(name)) }.add(value)
                } else conflicts.add(name)
            }
            reader.endObject()
            if (conflicts.isNotEmpty()) entry.warn("Welche Angabe gilt für ${conflicts.joinToString()}?")
            array.put(entry)
        }
        reader.endArray()
        if (durations.isNotEmpty()) {
            val lines = alignedLines(source, array)
            for ((index, options) in durations) {
                // A step duration cannot support a conflicting task estimate, or vice versa.
                val scope = lines?.get(index) ?: source
                val supported = options.singleOrNull { supportedDuration(scope, it) }
                val entry = array.getJSONObject(index)
                if (supported == null) entry.warn("Welche Dauer soll gelten?")
                else entry.put("Dauer", supported)
            }
        }
        array
    }

    private fun supportedDuration(source: String, raw: String): Boolean {
        val duration = JSONObject().put("Dauer", raw)
        return FormEvidence(source).check(duration).isEmpty() &&
            FormValues(day, mapOf("Dauer" to raw)).hasValidDuration()
    }

    private fun JSONObject.warn(message: String) {
        put("unklar", (optString("unklar") + " " + message).trim())
    }

    private data class Group(val action: String, val title: String, var source: String, val entries: JSONArray)

    companion object {
        private val actions = setOf("neu", "ändern", "löschen", "Entwurf", "Schritt", "Schritt ändern",
            "Schritt entfernen", "Frage", "Rückfrage")

        @JvmStatic fun key(value: String) = value.trim().lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")

        /** Bound each model call without cutting a UTF-16 pair. Only layout determines the cuts. */
        internal fun split(text: String): List<String> {
            val result = mutableListOf<String>()
            val block = StringBuilder()
            var gap = false
            var previousBullet = false
            var previousIndent = 0
            fun flush() {
                result.addAll(splitParagraph(block.toString()))
                block.clear()
            }
            for (line in text.lineSequence()) {
                if (line.isBlank()) {
                    gap = true
                    continue
                }
                val stripped = line.trimStart()
                val isBullet = bullet.containsMatchIn(stripped)
                val indent = line.length - stripped.length
                // Keep a heading with its bullets even when pasted with an extra blank line.
                if (block.isNotEmpty() && ((!isBullet && (gap || previousBullet && indent == 0)) ||
                        (indent == 0 && previousIndent > 0) || (gap && isBullet && previousBullet && indent == 0)))
                    flush()
                if (block.isNotEmpty()) block.append('\n')
                block.append(line)
                previousBullet = isBullet
                previousIndent = indent
                gap = false
            }
            flush()
            return result
        }

        private val bullet = Regex("""^(?:[-*•+]|\d+[.)])\s+""")

        private fun splitParagraph(text: String): List<String> {
            val result = mutableListOf<String>()
            var start = 0
            while (start < text.length) {
                var end = (start + 620).coerceAtMost(text.length)
                if (end < text.length) {
                    val part = text.substring(start, end)
                    val cut = listOf("\n\n", "\n", ". ", " ").firstNotNullOfOrNull { sep ->
                        part.lastIndexOf(sep).takeIf { it > 0 }?.plus(sep.length)
                    }
                    if (cut != null) end = start + cut
                    if (text[end - 1].isHighSurrogate()) end--
                }
                text.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let(result::add)
                start = end
            }
            return result
        }
    }
}
