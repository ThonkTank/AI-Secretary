package de.thonktank.autosecretary.agent

import de.thonktank.autosecretary.EditorStepState
import de.thonktank.autosecretary.TaskEditorDraft
import de.thonktank.autosecretary.domain.model.*
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** Unit and range checks on individual model fields. Never scans a user message for commands. */
internal class FormValues(private val day: LocalDate, private val values: Map<String, String>) {
    val questions = mutableListOf<String>()

    private fun <T> read(name: String, convert: (String) -> T?): T? {
        val raw = values[name]?.trim() ?: return null
        val parsed = try { convert(raw) } catch (_: java.time.DateTimeException) { null }
        if (parsed == null) questions.add("Was bedeutet „$raw“ bei $name?")
        return parsed
    }

    private fun count(name: String): Int? = read(name) {
        val unit = when (name) {
            "Intervall" -> "Tage?"
            "Wochen" -> "Wochen?"
            "Anzahl" -> "Mal|Termine?"
            "Sätze" -> "Sätze|Satz"
            else -> "Wiederholungen|Wdh\\.?"
        }
        Regex("""(\d+)(?:\s+(?:$unit))?""", RegexOption.IGNORE_CASE).matchEntire(it)
            ?.groupValues?.get(1)?.toIntOrNull()?.takeIf { n -> n > 0 }
    }

    private fun seconds(name: String): Int? = read(name) { raw ->
        val text = raw.lowercase(Locale.GERMAN).removePrefix("ca.").trim().replace(',', '.')
            .replace("1/2", "0.5")
        val unit = Regex("""(\d+(?:\.\d+)?)\s*(stunden?|std\.?|h|minuten?|min\.?|m|sekunden?|sek\.?|s)""")
        if (text.replace(unit, "").replace("und", "").isNotBlank()) return@read null
        val total = unit.findAll(text).sumOf {
            val scale = when (it.groupValues[2]) {
                "stunde", "stunden", "std", "std.", "h" -> 3600
                "minute", "minuten", "min", "min.", "m" -> 60
                else -> 1
            }
            it.groupValues[1].toDouble() * scale
        }
        total.toInt().takeIf { it > 0 && it.toDouble() == total }
    }

    fun hasValidDuration(): Boolean = seconds("Dauer") != null

    private fun date(input: String): LocalDate? {
        val raw = input.lowercase(Locale.GERMAN)
        when (raw) {
            "heute" -> return day
            "morgen" -> return day.plusDays(1)
            "übermorgen" -> return day.plusDays(2)
        }
        if (raw.matches(Regex("""\d{4}-\d\d-\d\d"""))) return LocalDate.parse(raw)
        val parts = raw.split(Regex("""[.\s/]+""")).filter(String::isNotEmpty)
        if (parts.size !in 2..3) return null
        val number = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: Month.values().firstOrNull {
            it.getDisplayName(TextStyle.FULL, Locale.GERMAN).lowercase(Locale.GERMAN) == parts[1]
        }?.value ?: return null
        if (parts.size == 3) return LocalDate.of(parts[2].toIntOrNull() ?: return null, month, number)
        val candidate = LocalDate.of(day.year, month, number)
        return if (candidate.isBefore(day)) candidate.plusYears(1) else candidate
    }

    private fun mask(name: String, parse: (String) -> Int?): Int? = read(name) { input ->
        val parts = input.lowercase(Locale.GERMAN).split(Regex("""[\s,;/+]+""")).filter { it.isNotBlank() && it != "und" }
        var result = 0
        for (part in parts) result = result or (parse(part.trimEnd('.')) ?: return@read null)
        result.takeIf { it != 0 }
    }

    private fun weekdays() = mask("Wochentage") {
        when (it.removeSuffix("s")) {
            "mo", "montag" -> 1
            "di", "dienstag" -> 2
            "mi", "mittwoch" -> 4
            "do", "donnerstag" -> 8
            "fr", "freitag" -> 16
            "sa", "samstag" -> 32
            "so", "sonntag" -> 64
            "wochenende" -> 96
            else -> null
        }
    }

    fun task(old: TaskEditorDraft, creating: Boolean): TaskEditorDraft {
        var draft = old
        val weeks = count("Wochen")
        val times = count("Anzahl")
        val until = read("bis", ::date)
        val days = weekdays()
        val interval = count("Intervall")
        val slots = mask("Tageszeit") {
            when (it) {
                "morgen", "morgens", "vormittags" -> TimeOfDay.MORNING.bit
                "mittag", "mittags" -> TimeOfDay.MIDDAY.bit
                "abend", "abends" -> TimeOfDay.EVENING.bit
                "später", "nachts" -> TimeOfDay.NIGHT.bit
                else -> null
            }
        }
        val rhythm = read("Rhythmus") {
            when (it.lowercase(Locale.GERMAN)) {
                "einmalig", "einmal" -> Recurrence.ONCE
                "täglich", "jeden tag" -> Recurrence.DAILY
                "wöchentlich" -> Recurrence.WEEKDAYS
                else -> null
            }
        }
        if (listOfNotNull(days, interval, rhythm?.takeIf { it != Recurrence.WEEKDAYS }).size > 1)
            questions.add("Welcher der genannten Rhythmen soll gelten?")
        if (listOfNotNull(weeks, times, until).size > 1) questions.add("Welche Laufzeit soll gelten?")
        val recurrence = when {
            days != null -> Recurrence.WEEKDAYS
            interval != null -> Recurrence.INTERVAL
            rhythm != null -> rhythm
            creating && until != null -> Recurrence.ONCE
            else -> old.recurrence
        }
        if (creating && rhythm == null && days == null && interval == null && until == null)
            questions.add(RHYTHM)
        if (recurrence == Recurrence.WEEKDAYS && days == null && old.weekdayMask == 0) questions.add(DAYS)
        if (recurrence == Recurrence.ONCE && (weeks != null || times != null || (slots?.countOneBits() ?: 0) > 1))
            questions.add("Soll sich diese Aufgabe wiederholen?")
        if (recurrence != Recurrence.ONCE && slots == null && (creating || old.recurrence == Recurrence.ONCE))
            questions.add(TIME)
        if (recurrence != old.recurrence && !creating) {
            if (recurrence == Recurrence.ONCE && old.boundKind != TaskBoundKind.FOREVER ||
                recurrence != Recurrence.ONCE && old.deadlineOn != null)
                questions.add("Wie soll die bisherige Frist beim Rhythmuswechsel behandelt werden?")
        }
        val timeMask = slots ?: old.timeOfDayMask
        draft = draft.copy(
            title = values["Titel"] ?: old.title,
            note = values["Notiz"] ?: old.note,
            slot = TimeOfDay.earliestSlot(timeMask, old.slot),
            recurrence = recurrence,
            weekdayMask = if (recurrence == Recurrence.WEEKDAYS) days ?: old.weekdayMask else 0,
            intervalDays = if (recurrence == Recurrence.INTERVAL) interval ?: old.intervalDays else 1,
            timeOfDayMask = if (recurrence == Recurrence.ONCE) 0 else timeMask,
        )
        if (recurrence == Recurrence.ONCE) {
            draft = draft.copy(deadlineOn = until ?: old.deadlineOn, boundKind = TaskBoundKind.FOREVER,
                boundUntilOn = null, boundWeeks = null, remainingCount = null)
        } else if (until != null || weeks != null || times != null) {
            draft = draft.copy(deadlineOn = null, boundKind = when {
                weeks != null -> TaskBoundKind.FOR_WEEKS
                times != null -> TaskBoundKind.N_TIMES
                else -> TaskBoundKind.UNTIL_DATE
            }, boundWeeks = weeks, boundUntilOn = weeks?.let { day.plusWeeks(it.toLong()) } ?: until,
                remainingCount = times)
        } else draft = draft.copy(deadlineOn = null)
        seconds("Dauer")?.let {
            if (it % 60 != 0) questions.add("Wie viele ganze Minuten soll die Aufgabe dauern?")
            else draft = draft.copy(estimatedMinutes = it / 60)
        }
        read("Rückstand") {
            when (it.lowercase(Locale.GERMAN)) {
                "sammeln" -> MissedOccurrenceMode.ACCUMULATE
                "bündeln" -> MissedOccurrenceMode.COLLAPSE
                else -> null
            }
        }?.let { draft = draft.copy(missedOccurrenceMode = it) }
        values["unklar"]?.let(questions::add)
        return draft
    }

    fun step(old: EditorStepState, recurring: Boolean): EditorStepState {
        var step = old
        values["Titel"]?.let { step = step.withText(it) }
        values["Notiz"]?.let { step = step.withNote(it) }
        val days = weekdays()
        val interval = count("Intervall")
        if (days != null && interval != null) questions.add("Wochentage oder Intervall für diesen Schritt?")
        if (!recurring && (days != null || interval != null)) questions.add("Welchen Rhythmus hat die zugehörige Aufgabe?")
        if (days != null) step = step.withWeekdayMask(days)
        if (interval != null) step = step.withIntervalDays(interval)
        val amount = old.prescription.amount
        val sets = count("Sätze")
        val reps = count("Wiederholungen")
        val duration = seconds("Dauer")
        if (duration != null && (sets != null || reps != null)) questions.add("Dauer oder Wiederholungen?")
        if (sets != null || reps != null && amount is StepAmount.SetsReps) {
            val before = amount as? StepAmount.SetsReps
            val n = reps ?: before?.repetitions ?: 0
            if (n == 0) questions.add("Wie viele Wiederholungen pro Satz bei „${step.text}“?")
            step = step.withAmount(StepAmount.setsReps(sets ?: requireNotNull(before).sets, n))
        } else if (reps != null) step = step.withAmount(StepAmount.repetitions(reps))
        else if (duration != null) step = step.withAmount(StepAmount.duration(duration))
        values["Pause"]?.let { pause ->
            val rest = when (pause.lowercase(Locale.GERMAN)) {
                "aus", "keine", "ohne" -> RestTimerPolicy.off()
                "standard" -> RestTimerPolicy.inherit()
                else -> seconds("Pause")?.let { RestTimerPolicy.custom(it) }
            }
            if (step.prescription.amount !is StepAmount.SetsReps) questions.add("Zu welchen Sätzen gehört die Pause?")
            else if (rest != null) step = step.withRestTimerPolicy(rest)
        }
        values["unklar"]?.let(questions::add)
        return step
    }

    companion object {
        const val RHYTHM = "Einmalig oder regelmäßig?"
        const val DAYS = "An welchen Wochentagen?"
        const val TIME = "Zu welcher Tageszeit?"
    }
}
