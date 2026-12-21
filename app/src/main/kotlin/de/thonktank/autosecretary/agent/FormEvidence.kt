package de.thonktank.autosecretary.agent

import de.thonktank.autosecretary.Utf16
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Cross-check model-supplied quantities with the source. Never derives an operation or field from it. */
internal class FormEvidence(private val source: String) {
    private val remaining = quantities(source).toMutableList()
    private val original = Scope(source)
    private val unmatchedLines = source.lines().filter { it.any(Char::isLetterOrDigit) }
        .takeIf { it.size > 1 }?.toMutableList()

    private class Scope(text: String) {
        val tokens = letters.findAll(text.lowercase(Locale.GERMAN)).map { it.value }.toList()
        private val stated = quantities(text).toMutableList().apply {
            tokens.mapNotNullTo(this) { words[it.removeSuffix("mal")] }
        }

        fun supports(value: String): Boolean {
            val unused = stated.toMutableList()
            if (!quantities(value).all(unused::remove)) return false
            stated.clear()
            stated.addAll(unused)
            return true
        }
    }

    fun check(entry: JSONObject, line: String? = null): List<String> {
        val questions = mutableListOf<String>()
        // Check a proposed value only. A matching word never creates a field or an operation.
        // Once the model has aligned steps with lines, a step cannot justify the task's schedule.
        val scope = line ?: source
        val evidence = if (line == null) original else Scope(line)
        val tokens = evidence.tokens
        fun verify(field: String, supported: (String) -> Boolean) {
            if (!entry.has(field)) return
            val value = entry.getString(field)
            if (value.lowercase(Locale.GERMAN).split(separators).any { it.isNotBlank() && it != "und" && !supported(it) }) {
                entry.remove(field)
                questions.add("Welche Angabe gilt für $field? „$value“ ist im Text nicht eindeutig belegt.")
            }
        }
        verify("Wochentage") { proposed ->
            val day = weekdays.firstOrNull { proposed.removeSuffix("s") == it || proposed.trimEnd('.') == it.take(2) }
            day != null && tokens.any { it == day.take(2) || it.startsWith(day) }
        }
        verify("Tageszeit") { proposed ->
            val stem = proposed.removeSuffix("s")
            // German "morgen" on its own may mean tomorrow, not the morning slot.
            tokens.any { word ->
                val part = weekdays.firstOrNull(word::startsWith)?.let { word.removePrefix(it) } ?: word
                part == stem + "s" || part == stem && word != "morgen"
            }
        }
        // The model's choice of a recurrence is not a substitute for the user's decision.
        // A date or a verified weekday can still determine the schedule in FormValues.
        val rhythm = entry.optString("Rhythmus").lowercase(Locale.GERMAN)
        val supportedRhythm = when (rhythm) {
            "einmalig", "einmal" -> tokens.any { it == "einmalig" || it == "einmal" }
            "täglich", "jeden tag" -> "täglich" in tokens || scope.contains("jeden Tag", true)
            "wöchentlich" -> "wöchentlich" in tokens
            else -> true // Missing or malformed values are handled by the field validator.
        }
        if (!supportedRhythm) {
            entry.remove("Rhythmus")
            val derived = entry.has("neu") && when (rhythm) {
                "einmalig", "einmal" -> entry.has("bis")
                "wöchentlich" -> entry.has("Wochentage")
                else -> false
            }
            if (!derived) questions.add(FormValues.RHYTHM)
        }
        val date = entry.optString("bis")
        if (date.isNotEmpty() && date.none(Char::isDigit) && date.lowercase(Locale.GERMAN) !in tokens) {
            entry.remove("bis")
            questions.add("Welches Datum ist gemeint?")
        }
        for (field in listOf("Dauer", "Pause", "Sätze", "Wiederholungen", "Anzahl", "Intervall", "Wochen", "Position", "bis")) {
            if (!entry.has(field)) continue
            val value = entry.getString(field)
            if (!evidence.supports(value)) {
                entry.remove(field)
                questions.add("Bitte prüfe die nicht eindeutig belegte Angabe für $field („$value“).")
            }
        }
        for (field in listOf("Titel", "Notiz")) {
            val value = entry.optString(field)
            if (value.isNotEmpty() && !scope.contains(value, true)) {
                entry.remove(field)
                questions.add("Welcher Text gehört in das Feld $field?")
            }
        }
        val step = entry.optString("Schritt").trim()
        if (step.isNotBlank() && !source.contains(step, true))
            questions.add("Passt der vorgeschlagene Schritt „$step“?")
        // Keep counts. An equal number in a note does not account for a missing number in a title.
        for (field in entry.keys()) {
            if (field == "unklar") continue
            val value = entry.getString(field)
            quantities(value).forEach { remaining.remove(it) }
            if (value.isNotBlank()) unmatchedLines?.removeAll { it.contains(value, true) }
        }
        return questions
    }

    fun unassigned(): String? = when {
        remaining.isNotEmpty() -> "Wo gehören diese Zahlen aus deiner Nachricht hin? " + remaining.take(8).joinToString()
        !unmatchedLines.isNullOrEmpty() ->
            "Wurde diese Zeile berücksichtigt? „${Utf16.prefix(unmatchedLines.first().trim(), 120)}“"
        else -> null
    }

    private companion object {
        val numbers = Regex("""\d+(?:[.,]\d+)?""")
        val halfHour = Regex("""(?<![\d/])1/2(?=\s*(?:h\b|Std\b|Stunde))""", RegexOption.IGNORE_CASE)
        fun quantities(text: String) = numbers.findAll(text.replace(halfHour, "0.5")).map { it.value.replace(',', '.') }
        val words = mapOf(
            "ein" to "1", "eins" to "1", "eine" to "1", "einer" to "1", "einen" to "1",
            "anderthalb" to "1.5", "eineinhalb" to "1.5", "halbe" to "0.5",
            "zwei" to "2", "drei" to "3", "vier" to "4", "fünf" to "5", "sechs" to "6",
            "sieben" to "7", "acht" to "8", "neun" to "9", "zehn" to "10", "elf" to "11",
            "zwölf" to "12", "fünfzehn" to "15", "zwanzig" to "20", "dreißig" to "30",
        )
        val letters = Regex("""\p{L}+""")
        val separators = Regex("""[\s,;/+]+""")
        val weekdays = DayOfWeek.values().map {
            it.getDisplayName(TextStyle.FULL, Locale.GERMAN).lowercase(Locale.GERMAN)
        }
    }
}
