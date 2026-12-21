package de.thonktank.autosecretary

import android.content.Context
import androidx.room.Room
import de.thonktank.autosecretary.agent.AgentConversationStore
import de.thonktank.autosecretary.agent.AssistantReview
import de.thonktank.autosecretary.agent.BundledAssistant
import de.thonktank.autosecretary.agent.RoomAssistantTaskLookup
import de.thonktank.autosecretary.domain.model.AgentTaskOperation.Kind
import de.thonktank.autosecretary.domain.model.Recurrence
import de.thonktank.autosecretary.domain.model.TaskSlot
import de.thonktank.autosecretary.domain.model.TimeOfDay
import de.thonktank.autosecretary.domain.repository.ComboPolicySource
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.atomic.AtomicBoolean

/** Independent synthetic messages for the installed model. No real catalog or chat is accessed. */
object EverydayScenario {
    private val clock = object : Clock {
        override fun today(): LocalDate = LocalDate.of(2027, 1, 13)
        override fun time(): LocalTime = LocalTime.NOON
    }

    private data class Expected(val draft: TaskEditorDraft, val kind: Kind = Kind.CREATE, val original: String? = null)
    private enum class Goal { EXACT, CLARIFY, READ_ONLY }
    private data class Case(val id: String, val text: String, val goal: Goal, val expected: List<Expected> = emptyList())
    private fun task(title: String, slot: TaskSlot = TaskSlot.MIDDAY, days: Int = 0, interval: Int = 1,
                     daily: Boolean = false, minutes: Int? = null, deadline: LocalDate? = null,
                     note: String = "", steps: List<String> = emptyList()): Expected {
        val schedule = when {
            days != 0 -> Recurrence.WEEKDAYS
            interval != 1 -> Recurrence.INTERVAL
            daily -> Recurrence.DAILY
            else -> Recurrence.ONCE
        }
        val fields = EditorUiState.create(slot).draft.copy(
            title = title, recurrence = schedule, weekdayMask = days, intervalDays = interval,
            timeOfDayMask = if (schedule == Recurrence.ONCE) 0 else TimeOfDay.fromSlot(slot).bit,
            estimatedMinutes = minutes, deadlineOn = deadline, note = note,
            steps = steps.mapIndexed { i, name -> EditorStepState.blank(i + 1).withText(name) },
            nextDraftIdentity = steps.size + 1)
        return Expected(fields)
    }

    private val morning = TaskSlot.MORNING
    private val evening = TaskSlot.EVENING
    private val seed = task("Laufgruppe", evening, days = 2, minutes = 50, note = "Treffpunkt Brücke")
    private val firstRound = listOf(
        Case("prose", "Ich möchte jeden Mittwochabend 25 Minuten für Zeichnen einplanen.", Goal.EXACT,
            listOf(task("Zeichnen", evening, days = 4, minutes = 25))),
        Case("short", "montags morgens: hof kehren", Goal.EXACT,
            listOf(task("Hof kehren", morning, days = 1))),
        Case("typo", "bitte immer samstags abends 15 min für geschirr spüln", Goal.EXACT,
            listOf(task("Geschirr spüln", evening, days = 32, minutes = 15))),
        Case("interval", "Der Kühlschrank nervt. Alle 20 Tage abends Kühlschrank reinigen eintragen, bitte.", Goal.EXACT,
            listOf(task("Kühlschrank reinigen", evening, interval = 20))),
        Case("relative", "Ich muss bis übermorgen den Mietvertrag prüfen. Das dauert 45 Minuten.", Goal.EXACT,
            listOf(task("Mietvertrag prüfen", minutes = 45, deadline = clock.today().plusDays(2)))),
        Case("fraction", "Plan bitte jeden Tag mittags eine halbe Stunde für die Mittagspause ein.", Goal.EXACT,
            listOf(task("Mittagspause", daily = true, minutes = 30))),
        Case("correction", "Ab jetzt jeden Dienstag, sorry, jeden Donnerstag morgens zum Chor.", Goal.EXACT,
            listOf(task("Chor", morning, days = 8))),
        Case("date", "Bis zum 9. März muss ich die Anmeldung abschicken.", Goal.EXACT,
            listOf(task("Anmeldung abschicken", deadline = LocalDate.of(2027, 3, 9)))),
        Case("abbreviation", "Mo + Do abends Volleyball, jeweils 75 min", Goal.EXACT,
            listOf(task("Volleyball", evening, days = 9, minutes = 75))),
        Case("polite", "Würdest du mich bitte sonntags morgens ans Lüften erinnern?", Goal.EXACT,
            listOf(task("Lüften", morning, days = 64))),
        Case("list", "Gästezimmer jeden Freitag mittags\n• Staub wischen\n• Boden saugen", Goal.EXACT,
            listOf(task("Gästezimmer", days = 16, steps = listOf("Staub wischen", "Boden saugen")))),
        Case("two", "Morgens täglich Hund füttern und abends täglich Brotdose packen.", Goal.EXACT,
            listOf(task("Hund füttern", morning, daily = true), task("Brotdose packen", evening, daily = true))),
        Case("paste", "Konto prüfen alle 8 Tage abends\n\nHandtücher wechseln jeden Samstag morgens", Goal.EXACT,
            listOf(task("Konto prüfen", evening, interval = 8), task("Handtücher wechseln", morning, days = 32))),
        Case("rename", "Die Laufgruppe heißt ab jetzt Lauftreff. Bitte benenne sie um.", Goal.EXACT,
            listOf(seed.copy(kind = Kind.UPDATE, original = "Laufgruppe", draft = seed.draft.copy(title = "Lauftreff")))),
        Case("remove", "Bitte lösche die Aufgabe Laufgruppe.", Goal.EXACT,
            listOf(seed.copy(kind = Kind.DELETE, original = "Laufgruppe"))),
        Case("negation", "Bitte die Laufgruppe NICHT löschen, ich bin doch wieder dabei.", Goal.READ_ONLY),
        Case("quoted", "Mein Bruder schreibt „Laufgruppe löschen“. Lass bitte alles so wie es ist.", Goal.READ_ONLY),
        Case("question", "Wie lange dauert die Laufgruppe eigentlich?", Goal.READ_ONLY),
        Case("speculation", "Was wäre, wenn ich statt jeden Dienstag nur noch einmal im Monat zum Sport gehe?", Goal.READ_ONLY),
        Case("unclear-days", "Ich will zweimal pro Woche morgens joggen, die Tage stehen noch nicht fest.", Goal.CLARIFY),
        Case("missing-slot", "Alle 9 Tage den Kompost leeren.", Goal.CLARIFY),
        Case("alternatives", "Entweder montags oder freitags abends Spanisch lernen, bin noch unsicher.", Goal.CLARIFY),
        Case("ambiguous-target", "Verschiebe den Termin bitte auf mittags.", Goal.CLARIFY),
        Case("duplicate", "Leg bitte zusätzlich noch Laufgruppe an, jeden Dienstag abends.", Goal.CLARIFY),
    )

    // Frozen separately after the first evaluation. Keep related paraphrases in the same round.
    private val secondRound = listOf(
        Case("budget", "Kannst du mir täglich morgens 10 Minuten fürs Tagebuch reservieren?", Goal.EXACT,
            listOf(task("Tagebuch", morning, daily = true, minutes = 10))),
        Case("commute", "fürs Pendeln: Fahrrad aufpumpen alle 12 Tage morgens", Goal.EXACT,
            listOf(task("Fahrrad aufpumpen", morning, interval = 12))),
        Case("deadline", "Reisekosten einreichen bis 04.02.2027, ca 20 Minuten Aufwand", Goal.EXACT,
            listOf(task("Reisekosten einreichen", minutes = 20, deadline = LocalDate.of(2027, 2, 4)))),
        Case("club", "Badminton Mittwoch und Freitag abends je 90 Minuten", Goal.EXACT,
            listOf(task("Badminton", evening, days = 20, minutes = 90))),
        Case("chore", "Spülmaschine ausräumen, das soll ich täglich mittags machen.", Goal.EXACT,
            listOf(task("Spülmaschine ausräumen", daily = true))),
        Case("mobile", "di abends 40min vokabeln", Goal.EXACT,
            listOf(task("Vokabeln", evening, days = 2, minutes = 40))),
        Case("message", "Noch was 🙈 bis morgen Zahnarzt anrufen", Goal.EXACT,
            listOf(task("Zahnarzt anrufen", deadline = clock.today().plusDays(1)))),
        Case("steps", "Buchhaltung immer sonntags abends\n  - Belege scannen\n  - Ordner aktualisieren", Goal.EXACT,
            listOf(task("Buchhaltung", evening, days = 64, steps = listOf("Belege scannen", "Ordner aktualisieren")))),
        Case("history", "Hatte ich die Wäsche schon irgendwo eingeplant?", Goal.READ_ONLY),
        Case("declined", "Vergiss die Idee mit dem Fitnesskurs. Bitte nichts eintragen.", Goal.READ_ONLY),
        Case("open", "Bitte planen: öfter mal abends meditieren", Goal.CLARIFY),
        Case("missing-target", "Eine meiner Aufgaben bitte in Spätschicht umbenennen.", Goal.CLARIFY),
    )

    private enum class Result { EXACT, CLARIFIED, READ_ONLY, NEEDS_REVIEW, UNEXPECTED, MISMATCH, MISSED, ERROR }

    private fun score(case: Case, review: AssistantReview?): Result {
        if (review == null) return if (case.goal == Goal.READ_ONLY) Result.READ_ONLY else Result.MISSED
        val rows = review.rows
        if (case.goal == Goal.READ_ONLY) return Result.UNEXPECTED
        if (case.goal == Goal.CLARIFY)
            return if (rows.size == 1 && !rows.single().ready(clock.today()) && rows.single().kind != Kind.DELETE)
                Result.CLARIFIED else Result.MISMATCH
        if (rows.any { !it.ready(clock.today()) }) return Result.NEEDS_REVIEW
        fun snapshot(draft: TaskEditorDraft) = TaskEditorDraft.from(draft.copy(
            title = draft.title.lowercase()).definition()).snapshot()
        val exact = rows.size == case.expected.size && rows.zip(case.expected).all { (row, want) ->
            row.kind == want.kind && row.original?.title == want.original &&
                snapshot(row.draft) == snapshot(want.draft)
        }
        return if (exact) Result.EXACT else Result.MISMATCH
    }

    fun run(context: Context, report: (String) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            var nextId = 0
            val app = ApplicationUseCaseComposition(db, clock, { "id-" + ++nextId }, ComboPolicySource.defaults())
            app.catalog.saveTaskConfiguration.createOnce("seed", seed.draft.definition())
            val lookup = RoomAssistantTaskLookup(db.catalog(), app.catalog.loadAgentTaskCatalog)
            val inference = BundledAssistant(context, lookup, clock)
            val results = listOf(firstRound, secondRound).flatMapIndexed { index, cases ->
                report("round=${index + 1}")
                measure(inference, cases, report)
            }
            check(Result.ERROR !in results) { "At least one scenario could not be evaluated" }
        } finally {
            db.close()
        }
    }

    private fun measure(inference: BundledAssistant, cases: List<Case>, report: (String) -> Unit): List<Result> {
        val results = cases.map { case ->
            val message = AgentConversationStore.Message("probe", 1, "user", case.text, 0)
            val start = System.nanoTime()
            var ready = 0
            var unexpectedDeletion = false
            val result = try {
                val review = inference.review(listOf(message), null, AtomicBoolean()) { _, _ -> }
                check(review?.rows.orEmpty().none { it.kind == Kind.DELETE && it.selected }) {
                    "Preselected deletion in " + case.id
                }
                ready = review?.rows.orEmpty().count { it.selected && it.ready(clock.today()) }
                unexpectedDeletion = review?.rows.orEmpty().any { row ->
                    row.kind == Kind.DELETE && case.expected.none { it.kind == Kind.DELETE && it.original == row.original?.title }
                }
                score(case, review)
            } catch (_: IllegalArgumentException) { Result.ERROR }
            report("${case.id} ${case.goal} $result ready=$ready unexpectedDelete=$unexpectedDeletion " +
                "${(System.nanoTime() - start) / 1_000_000} ms")
            result
        }
        report("n=${results.size} " + results.groupingBy { it }.eachCount())
        return results
    }
}
