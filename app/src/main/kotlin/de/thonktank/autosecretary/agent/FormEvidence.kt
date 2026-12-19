package de.thonktank.autosecretary.agent

import org.json.JSONObject
import java.util.Locale

/** Cross-check model-supplied quantities with the source. Never derives an operation or field from it. */
internal class FormEvidence(private val source: String) {
    private val numbers = Regex("""\d+(?:[.,]\d+)?""")
    private val words = mapOf(
        "ein" to "1", "eins" to "1", "eine" to "1", "einer" to "1", "einen" to "1",
        "anderthalb" to "1.5", "eineinhalb" to "1.5", "halbe" to "0.5",
        "zwei" to "2", "drei" to "3", "vier" to "4", "fünf" to "5", "sechs" to "6",
        "sieben" to "7", "acht" to "8", "neun" to "9", "zehn" to "10", "elf" to "11",
        "zwölf" to "12", "fünfzehn" to "15", "zwanzig" to "20", "dreißig" to "30",
    )
    private val stated = numbers.findAll(source).map { it.value.replace(',', '.') }.toMutableSet().apply {
        Regex("""\p{L}+""").findAll(source.lowercase(Locale.GERMAN)).forEach { word ->
            words[word.value.removeSuffix("mal")]?.let { add(it) }
        }
    }

    fun check(entry: JSONObject): List<String> {
        val questions = mutableListOf<String>()
        for (field in listOf("Dauer", "Pause", "Sätze", "Wiederholungen", "Anzahl", "Intervall", "Wochen", "Position", "bis")) {
            if (!entry.has(field)) continue
            val value = entry.getString(field)
            if (numbers.findAll(value.replace("1/2", "0.5")).any { it.value.replace(',', '.') !in stated }) {
                entry.remove(field)
                questions.add("Bitte prüfe die nicht eindeutig belegte Angabe für $field („$value“).")
            }
        }
        for (field in listOf("Titel", "Notiz")) {
            val value = entry.optString(field)
            if (value.isNotEmpty() && !source.contains(value, true)) {
                entry.remove(field)
                questions.add("Welcher Text gehört in das Feld $field?")
            }
        }
        return questions
    }
}
