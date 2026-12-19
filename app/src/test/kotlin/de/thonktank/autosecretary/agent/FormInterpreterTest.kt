package de.thonktank.autosecretary.agent

import de.thonktank.autosecretary.domain.model.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FormInterpreterTest {
    private val today = LocalDate.of(2026, 12, 19)
    private val lookup = object : AssistantTaskLookup {
        override fun candidates(question: String, latestInput: String) = emptyList<AssistantTaskLookup.Name>()
        override fun matches(target: String, latestInput: String) = emptyList<AssistantTaskLookup.Name>()
        override fun definition(id: String): AgentTaskSnapshot? = null
    }
    private val interpreter = FormInterpreter(lookup, today, TaskSlot.MIDDAY)
    private fun ask(text: String, fields: String, previous: AssistantReview? = null) =
        requireNotNull(interpreter.interpret(text, previous, AtomicBoolean(), { _, _ -> }) { prompt, grammar ->
            assertTrue(prompt.contains(text))
            assertTrue(grammar.contains("taskfield"))
            fields
        })

    @Test fun freeTextAndGroupAnswersPreserveTheRest() {
        val first = ask("Garten und Sport stehen ab jetzt täglich an. Brief muss bis 15. Februar fertig sein.",
            """[{"neu":"Garten","Rhythmus":"täglich"},{"neu":"Sport","Rhythmus":"täglich"},{"neu":"Brief","bis":"15. Februar"}]""")
        assertThrows(IllegalArgumentException::class.java) { first.changeSet(today) }
        val answer = ask("Alle morgens außer Brief",
            """[{"Entwurf":"alle","Tageszeit":"morgens","außer":"Brief"}]""", first)
        assertEquals(first.id, answer.id)
        assertEquals(1, answer.revision)
        val items = answer.changeSet(today).operations
        assertEquals(listOf(TaskSlot.MORNING, TaskSlot.MORNING, TaskSlot.MIDDAY), items.map { it.definition.primarySlot() })
        assertEquals(LocalDate.of(2027, 2, 15), items.last().definition.deadlineOn)
    }

    @Test fun quantitiesAndScopedCorrections() {
        val incomplete = ask("Fitnessstudio jeden Freitag morgens. Bankdrücken drei Sätze, 90 Sekunden Pause.",
            """[{"neu":"Fitnessstudio","Wochentage":"Freitag","Tageszeit":"morgens"},{"Schritt":"Bankdrücken","Sätze":"3","Pause":"90 Sekunden"}]""")
        assertFalse(incomplete.rows.single().ready(today))
        val answer = ask("Je zwölf Wiederholungen",
            """[{"Entwurf":"Fitnessstudio"},{"Schritt ändern":"Bankdrücken","Wiederholungen":"12"}]""", incomplete)
        val step = answer.changeSet(today).operations.single().definition.steps.single()
        assertEquals(StepAmount.setsReps(3, 12), step.prescription.amount)
        assertEquals(RestTimerPolicy.custom(90), step.prescription.rest)
    }

    @Test fun inventedQuantitiesAndDuplicatesBlockWrites() {
        val review = ask("Staubsaugen einmalig. Staubsaugen einmalig.",
            """[{"neu":"Staubsaugen","Rhythmus":"einmalig","Dauer":"10 Minuten"},{"neu":"Staubsaugen","Rhythmus":"einmalig"}]""")
        assertNull(review.rows.first().draft.estimatedMinutes)
        assertTrue(review.rows.all { it.needsDecision })
        assertThrows(IllegalArgumentException::class.java) { review.changeSet(today) }
        assertEquals(1, review.copy(rows = listOf(review.rows.last().copy(allowDuplicate = true))).changeSet(today).operations.size)
    }

    @Test fun cancellationDiscardsTheEntireTurn() {
        val token = AtomicBoolean()
        var calls = 0
        assertThrows(IllegalStateException::class.java) {
            interpreter.interpret("lange Eingabe ".repeat(6000), null, token, { _, _ -> }) { _, _ ->
                calls++
                token.set(true)
                """[{"neu":"Eingabe"}]"""
            }
        }
        assertEquals(1, calls)
    }
}
