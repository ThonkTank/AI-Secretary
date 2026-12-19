package de.thonktank.autosecretary

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.thonktank.autosecretary.agent.ReviewCodec
import de.thonktank.autosecretary.agent.FormInterpreter
import de.thonktank.autosecretary.agent.RoomAssistantTaskLookup
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import de.thonktank.autosecretary.domain.model.*
import de.thonktank.autosecretary.domain.repository.ComboPolicySource
import de.thonktank.autosecretary.editor.TaskEditorStateReducer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistantParityTest {
    private val clock = object : Clock {
        override fun today(): LocalDate = LocalDate.of(2026, 12, 21)
        override fun time(): LocalTime = LocalTime.NOON
    }

    private fun database() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext(), AppDatabase::class.java
    ).allowMainThreadQueries().build()

    private fun app(db: AppDatabase): ApplicationUseCaseComposition {
        var next = 0
        return ApplicationUseCaseComposition(db, clock, { "id-" + ++next }, ComboPolicySource.defaults())
    }

    // Build the expected result independently of the interpreter and the proposal codec.
    private fun manual(i: Int): TaskEditorDraft {
        var state = EditorUiState.create(TaskSlot.MORNING)
        fun input(action: TaskEditorAction) {
            state = TaskEditorStateReducer.reduce(state, action, clock.today()).state
        }
        input(TaskEditorAction.title("Training $i"))
        input(TaskEditorAction.duration(45 + i))
        input(TaskEditorAction.note("Plan $i"))
        when (i % 4) {
            0 -> {
                input(TaskEditorAction.recurrence(Recurrence.ONCE))
                input(TaskEditorAction.toggleTime(TimeOfDay.EVENING))
                input(TaskEditorAction.deadline(clock.today().plusDays(1)))
            }
            1 -> {
                input(TaskEditorAction.recurrence(Recurrence.WEEKDAYS))
                input(TaskEditorAction.toggleWeekday(4))
                input(TaskEditorAction.toggleWeekday(16))
                input(TaskEditorAction.boundKind(TaskBoundKind.FOR_WEEKS))
                input(TaskEditorAction.boundWeeks(6))
            }
            2 -> {
                input(TaskEditorAction.recurrence(Recurrence.INTERVAL))
                input(TaskEditorAction.interval(14))
                input(TaskEditorAction.boundKind(TaskBoundKind.N_TIMES))
                input(TaskEditorAction.boundCount(12))
            }
            else -> {
                input(TaskEditorAction.toggleTime(TimeOfDay.EVENING))
                input(TaskEditorAction.missedOccurrences(MissedOccurrenceMode.ACCUMULATE))
            }
        }
        val steps = mutableListOf(
            EditorStepState.blank(1).withText("Aufwärmen").withAmount(StepAmount.duration(600)),
            EditorStepState.blank(2).withText("Bankdrücken").withAmount(StepAmount.setsReps(3, 12))
                .withRestTimerPolicy(RestTimerPolicy.custom(90)).withNote("Langsam"),
        )
        if (i % 4 != 0) steps.add(EditorStepState.blank(3).withText("Rudern")
            .withAmount(StepAmount.repetitions(10)).withWeekdayMask(1))
        state = state.withDraft(state.draft.copy(steps = steps, nextDraftIdentity = steps.size + 1))
        assertEquals(TaskEditorStateReducer.Effect.SAVE,
            TaskEditorStateReducer.reduce(state, TaskEditorAction.save(), clock.today()).effect)
        return state.draft
    }

    @Test fun fiftyTasksAnd137StepsHaveTheSameStoredValuesAndTodayOccurrences() {
        val drafts = (0 until 50).map(::manual)
        val editorDb = database()
        val assistantDb = database()
        try {
            val editor = app(editorDb)
            val agent = app(assistantDb)
            val language = FormInterpreter(RoomAssistantTaskLookup(assistantDb.catalog(),
                agent.catalog.loadAgentTaskCatalog), clock.today(), TaskSlot.MIDDAY)
            val input = drafts.indices.joinToString("\n\n") { request(it) }
            assertTrue(input.length > 5068)
            // Repeatable CI contract. Real weights are exercised separately in the installed app.
            val review = requireNotNull(language.interpret(input, null, AtomicBoolean(), { _, _ -> }) { prompt, _ ->
                val reply = JSONArray()
                drafts.indices.filter { prompt.contains(request(it)) }.forEach { i ->
                    val task = JSONObject().put("neu", "Training $i").put("Dauer", "${45 + i} Minuten")
                        .put("Notiz", "Plan $i")
                    when (i % 4) {
                        0 -> task.put("Rhythmus", "einmalig").put("Tageszeit", "abends").put("bis", "morgen")
                        1 -> task.put("Wochentage", "Mo, Mi und Fr").put("Tageszeit", "morgens").put("Wochen", "6")
                        2 -> task.put("Intervall", "14").put("Tageszeit", "morgens").put("Anzahl", "12")
                        else -> task.put("Rhythmus", "täglich").put("Tageszeit", "morgens und abends")
                            .put("Rückstand", "sammeln")
                    }
                    reply.put(task)
                    reply.put(JSONObject().put("Schritt", "Aufwärmen").put("Dauer", "10 Minuten"))
                    reply.put(JSONObject().put("Schritt", "Bankdrücken").put("Sätze", "3")
                        .put("Wiederholungen", "12").put("Pause", "90 Sekunden").put("Notiz", "Langsam"))
                    if (i % 4 != 0) reply.put(JSONObject().put("Schritt", "Rudern")
                        .put("Wiederholungen", "10").put("Wochentage", "Montag"))
                }
                reply.toString()
            })
            assertEquals(50, review.rows.size)
            assertEquals(137, review.rows.sumOf { it.draft.steps.size })
            drafts.forEachIndexed { index, draft ->
                editor.catalog.saveTaskConfiguration.createOnce("manual-$index", draft.definition())
            }
            val change = ReviewCodec.decode(ReviewCodec.encode(review)).changeSet(clock.today())
            val result = agent.catalog.applyAgentTaskChangeSet.execute(change)
            assertEquals(50, result.createdTaskIds.size)
            assertEquals(result.createdTaskIds, agent.catalog.applyAgentTaskChangeSet.execute(change).createdTaskIds)
            editor.currentDay {}.prepare()
            agent.currentDay {}.prepare()
            // Identical deterministic ID sequences also let us compare cross-table references.
            for (table in listOf("tasks", "task_steps", "task_schedule_entries", "occurrences", "occurrence_steps")) {
                fun rows(db: AppDatabase) = db.openHelper.readableDatabase
                    .query("SELECT * FROM $table ORDER BY id").use { cursor ->
                        buildList {
                            while (cursor.moveToNext()) add((0 until cursor.columnCount).map { cursor.getString(it) })
                        }
                    }
                assertEquals(table, rows(editorDb), rows(assistantDb))
            }
        } finally {
            editorDb.close()
            assistantDb.close()
        }
    }

    private fun request(index: Int): String {
        val whenDue = when (index % 4) {
            0 -> "einmalig abends bis morgen"
            1 -> "Mo, Mi und Fr morgens für 6 Wochen"
            2 -> "alle 14 Tage morgens, 12 Termine"
            else -> "täglich morgens und abends, Rückstände sammeln"
        }
        return "Training $index – $whenDue, ${45 + index} Minuten, Notiz: Plan $index\n" +
            "- Aufwärmen, 10 Minuten\n- Bankdrücken, 3×12, 90 Sekunden Pause, Notiz: Langsam" +
            if (index % 4 != 0) "\n- Rudern, 10 Wiederholungen, nur montags" else ""
    }
}
