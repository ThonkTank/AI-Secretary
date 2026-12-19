package de.thonktank.autosecretary

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.thonktank.autosecretary.agent.AssistantReview
import de.thonktank.autosecretary.agent.ReviewRow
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
        val review = AssistantReview("test", 0, drafts.map {
            ReviewRow(AgentTaskOperation.Kind.CREATE, it.title, it)
        })
        assertEquals(137, review.rows.sumOf { it.draft.steps.size })
        val editorDb = database()
        val assistantDb = database()
        try {
            val editor = app(editorDb)
            val agent = app(assistantDb)
            drafts.forEachIndexed { index, draft ->
                editor.catalog.saveTaskConfiguration.createOnce("manual-$index", draft.definition())
            }
            val change = review.changeSet(clock.today())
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
}
