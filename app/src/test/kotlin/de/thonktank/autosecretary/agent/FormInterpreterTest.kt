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

    @Test fun layoutKeepsHeadingsWithStepsWithoutImposingACommandSyntax() {
        val sections = FormInterpreter.split("A\r\n\r\n- B\r\n- C\r\nD\r\n  • E\r\n  • F\n\nG")
        assertEquals(listOf("A\n- B\n- C", "D\n  • E\n  • F", "G"), sections)
        val large = "L".repeat(619) + "🌳" + "k".repeat(350)
        val blocks = FormInterpreter.split(large)
        assertTrue(blocks.all { it.length <= 620 && !it.last().isHighSurrogate() })
        assertEquals(large, blocks.joinToString(""))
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

    @Test fun missingNumbersAndUnclearSectionsStayVisibleBesideValidTasks() {
        val replies = listOf(
            """[{"neu":"Brief","Rhythmus":"einmalig"}]""",
            """[{"neu":"Brief","Rhythmus":"einmalig"}]""",
            """[{"Rückfrage":"Welche der beiden Tätigkeiten?"}]""",
            """[{"neu":"Lesen","Rhythmus":"einmalig"}]""",
        ).iterator()
        val input = "Brief einmalig, 20 Minuten\n\nUnd eine von beiden\n\nLesen einmalig"
        val review = requireNotNull(interpreter.interpret(input, null, AtomicBoolean(), { _, _ -> }) { _, _ ->
            replies.next()
        })
        assertEquals(3, review.rows.size)
        assertTrue(review.rows[0].questions.any { it.contains("20") })
        assertEquals("Und eine von beiden", review.rows[1].source)
        assertTrue(review.rows[1].questions.contains("Welche der beiden Tätigkeiten?"))
        assertEquals(listOf(false, false, true), review.rows.map { it.ready(today) })
        assertThrows(IllegalArgumentException::class.java) { review.changeSet(today) }
        val chosen = review.copy(rows = review.rows.mapIndexed { i, row -> row.copy(selected = i == 2) })
        assertEquals("Lesen", chosen.changeSet(today).operations.single().definition.title)
    }

    @Test fun unmentionedTargetRequiresAChoiceEvenWhenItsNameExists() {
        val names = object : AssistantTaskLookup by lookup {
            override fun matches(target: String, latestInput: String) =
                listOf(AssistantTaskLookup.Name("real", "Fahrrad", "MORNING"))
        }
        val review = requireNotNull(FormInterpreter(names, today, TaskSlot.MIDDAY).interpret(
            "Die alte Routine brauche ich nicht mehr", null, AtomicBoolean(), { _, _ -> }) { _, _ ->
            """[{"löschen":"Fahrrad"}]"""
        })
        assertTrue(review.rows.single().needsTarget)
        assertFalse(review.rows.single().selected)
        assertThrows(IllegalArgumentException::class.java) { review.changeSet(today) }
    }

    @Test fun questionRecheckCanOnlyOfferAnUnconfirmedNewDraft() {
        val text = "Erinnere mich bitte jeden Sonntag morgens daran, die Pflanzen zu gießen."
        fun recheck(second: String): AssistantReview? {
            var calls = 0
            return interpreter.interpret(text, null, AtomicBoolean(), { _, _ -> }) { prompt, _ ->
                assertTrue(prompt.contains(text))
                if (++calls == 1) """[{"Frage":"Pflanzen"}]""" else second
            }.also { assertEquals(2, calls) }
        }
        val result = requireNotNull(recheck("""[{"neu":"Pflanzen gießen","Wochentage":"Sonntag","Tageszeit":"morgens"}]"""))
        val row = result.rows.single()
        assertEquals(64, row.draft.weekdayMask)
        assertEquals(TaskSlot.MORNING, row.draft.slot)
        assertTrue(row.questions.any { it.contains("Zeitplan") })
        assertThrows(IllegalArgumentException::class.java) { result.changeSet(today) }
        assertNull(recheck("""[{"Frage":"Termin"}]"""))
        assertNull(recheck("""[{"löschen":"Pflanzen"}]"""))
        assertNull(recheck("""[{"ändern":"Pflanzen","Tageszeit":"morgens"}]"""))
        assertNull(recheck("""[{"neu":"Pflanzen"},{"löschen":"Pflanzen"}]"""))
    }

    @Test fun focusedCheckCanCompleteANewHeadingButCannotReplaceSteps() {
        val input = "Kurs 2 – alle 5 Tage morgens, 7 Termine, 40 Minuten\n- Lesen, 10 Minuten"
        val output = listOf(
            """[{"neu":"Kurs","Tageszeit":"morgens","Dauer":"40 Minuten"},{"Schritt":"Lesen","Dauer":"10 Minuten"}]""",
            """[{"neu":"Kurs 2","Intervall":"5","Tageszeit":"morgens","Anzahl":"7","Dauer":"40 Minuten"}]""",
        ).iterator()
        var calls = 0
        val proposal = requireNotNull(interpreter.interpret(input, null, AtomicBoolean(), { _, _ -> }) { prompt, grammar ->
            if (++calls == 2) {
                assertEquals(FormPrompt.HEADER_GRAMMAR, grammar)
                assertFalse(prompt.contains("Lesen, 10 Minuten"))
            }
            output.next()
        })
        assertEquals(2, calls)
        val task = proposal.changeSet(today).operations.single().definition
        assertEquals("Kurs 2", task.title)
        assertEquals(5, task.intervalDays)
        assertEquals(7, task.remainingCount)
        assertEquals(StepAmount.duration(600), task.steps.single().prescription.amount)
    }

    @Test fun durationAndWeekLimitRequireSeparateSupportedValues() {
        val replies = listOf(
            """[{"neu":"Yoga","Wochentage":"Mittwoch","Tageszeit":"abends","Dauer":"2 Wochen","Dauer":"40 Minuten"},{"Schritt":"Dehnen"}]""",
            """[{"neu":"Yoga","Wochentage":"Mittwoch","Tageszeit":"abends","Wochen":"2","Dauer":"40 Minuten"}]""",
        ).iterator()
        val review = requireNotNull(interpreter.interpret("Yoga mittwochs abends für 2 Wochen, 40 Minuten\n- Dehnen",
            null, AtomicBoolean(), { _, _ -> }) { _, _ -> replies.next() })
        val task = review.changeSet(today).operations.single().definition
        assertEquals(2, task.boundWeeks)
        assertEquals(40, task.estimatedMinutes)
        val conflict = ask("Yoga einmalig 20 oder 40 Minuten",
            """[{"neu":"Yoga","Rhythmus":"einmalig","Dauer":"20 Minuten","Dauer":"40 Minuten"}]""")
        assertFalse(conflict.rows.single().ready(today))
    }

    @Test fun theSameQuantityCannotSupportTwoIndependentFields() {
        val invalid = ask("Tauchen täglich morgens 8 Minuten",
            """[{"neu":"Tauchen","Rhythmus":"täglich","Tageszeit":"morgens","Dauer":"8 Minuten","Anzahl":"8"}]""")
        assertThrows(IllegalArgumentException::class.java) { invalid.changeSet(today) }
        val half = ask("Schach täglich morgens für 1/2 Stunde",
            """[{"neu":"Schach","Rhythmus":"täglich","Tageszeit":"morgens","Dauer":"0,5 Stunden"}]""")
        assertEquals(30, half.changeSet(today).operations.single().definition.estimatedMinutes)
    }

    @Test fun aModelDefaultIsNotEvidenceForAnyRecurrence() {
        for (rhythm in listOf("einmalig", "täglich", "wöchentlich")) {
            val result = ask("Morgens bitte Papierkram erledigen, wie oft weiß ich später.",
                """[{"neu":"Papierkram","Tageszeit":"morgens","Rhythmus":"$rhythm"}]""")
            assertFalse(result.rows.single().ready(today))
            assertThrows(IllegalArgumentException::class.java) { result.changeSet(today) }
        }
        val deadline = ask("Bescheinigung bis morgen",
            """[{"neu":"Bescheinigung","Rhythmus":"einmalig","bis":"morgen"}]""")
        assertEquals(today.plusDays(1), deadline.changeSet(today).operations.single().definition.deadlineOn)
    }

    @Test fun aSecondReadingCanRecoverMissingNumbersInProseButCannotReplaceASchedule() {
        fun review(day: String): ReviewRow {
            val replies = listOf(
                """[{"neu":"Schreiben","Wochentage":"Montag","Tageszeit":"abends"}]""",
                """[{"neu":"Schreiben","Wochentage":"$day","Tageszeit":"abends","Dauer":"35 Minuten"}]""",
            ).iterator()
            return requireNotNull(interpreter.interpret(
                "Statt Dienstag bitte montags abends 35 Minuten zum Schreiben eintragen.", null,
                AtomicBoolean(), { _, _ -> }) { _, _ -> replies.next() }).rows.single()
        }
        assertEquals(35, review("Montag").draft.estimatedMinutes)
        val conflict = review("Dienstag")
        assertFalse(conflict.ready(today))
        assertEquals(1, conflict.draft.weekdayMask)
    }

    @Test fun proposedWeekdaysMustBeSupportedEvenWhenOnlyOneOfThemIsInvented() {
        val days = java.time.DayOfWeek.values()
        val labels = days.map { it.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.GERMAN) }
        for ((i, day) in labels.withIndex()) {
            val text = "An ${day.take(2)}. und ${labels[(i + 1) % 7]}abend ist Chor"
            fun result(other: Int) = ask(text,
                """[{"neu":"Chor","Wochentage":"$day, ${labels[(i + other) % 7]}","Tageszeit":"abends"}]""")
            assertTrue(result(1).rows.single().ready(today))
            val mismatch = result(2)
            assertEquals(0, mismatch.rows.single().draft.weekdayMask)
            assertThrows(IllegalArgumentException::class.java) { mismatch.changeSet(today) }
        }
    }

    @Test fun ungroundedScheduleAndDetailsBorrowedFromAnotherLineAreFlagged() {
        val vague = ask("Möchte öfter schwimmen",
            """[{"neu":"schwimmen","Rhythmus":"täglich","Tageszeit":"mittags","bis":"heute"}]""")
        val draft = vague.rows.single().draft
        assertNull(draft.deadlineOn)
        assertEquals(0, draft.timeOfDayMask)
        assertThrows(IllegalArgumentException::class.java) { vague.changeSet(today) }
        val mixed = ask("Küche täglich abends\n- Ofen montags 15 Minuten",
            """[{"neu":"Küche","Wochentage":"Montag","Tageszeit":"abends","Dauer":"15 Minuten"},{"Schritt":"Ofen","Wochentage":"Montag","Dauer":"15 Minuten"}]""")
        assertNull(mixed.rows.single().draft.estimatedMinutes)
        assertEquals(0, mixed.rows.single().draft.weekdayMask)
        assertFalse(mixed.rows.single().ready(today))
        val relative = ask("Steuer bis übermorgen",
            """[{"neu":"Steuer","bis":"übermorgen","Tageszeit":"morgens"}]""")
        assertFalse(relative.rows.single().ready(today))
    }

    @Test fun missingTextAndQuestionsInListsCannotVanishOrDiscardOtherTasks() {
        val partial = ask("Tiere täglich morgens\n- Füttern\n- Streu wechseln",
            """[{"neu":"Tiere","Rhythmus":"täglich","Tageszeit":"morgens"},{"Schritt":"Füttern"}]""")
        assertTrue(partial.rows.single().questions.any { it.contains("Streu wechseln") })
        val sequence = listOf("""[{"Frage":"Fehlt etwas?"}]""", """[{"Frage":"Fehlt etwas?"}]""",
            """[{"neu":"Duschen","Tageszeit":"abends","Rhythmus":"täglich"}]""").iterator()
        val list = requireNotNull(interpreter.interpret("Fehlt etwas?\n\nDuschen täglich abends", null,
            AtomicBoolean(), { _, _ -> }) { _, _ -> sequence.next() })
        assertEquals(listOf(false, true), list.rows.map { it.ready(today) })
        assertEquals("Fehlt etwas?", list.rows.first().source)
    }

    @Test fun conflictingFieldsAreNeverOverwrittenSilently() {
        val proposal = ask("Malen einmalig morgens oder abends",
            """[{"neu":"Malen","Rhythmus":"einmalig","Tageszeit":"morgens","Tageszeit":"abends"}]""")
        assertTrue(proposal.rows.single().questions.any { it.contains("Tageszeit") })
        assertThrows(IllegalArgumentException::class.java) { proposal.changeSet(today) }
    }
}
