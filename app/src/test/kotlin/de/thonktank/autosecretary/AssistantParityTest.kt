package de.thonktank.autosecretary

import de.thonktank.autosecretary.agent.FormInterpreter
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import de.thonktank.autosecretary.domain.model.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AssistantParityTest {
    @Test fun fiftyTasksAnd137StepsHaveTheSameStoredValuesAndTodayOccurrences() {
        val scenario = AssistantParityScenario()
        scenario.verify { lookup, clock, input ->
            val language = FormInterpreter(lookup, clock.today(), TaskSlot.MIDDAY)
            // Repeatable CI contract. Real weights are exercised separately in the installed app.
            requireNotNull(language.interpret(input, null, AtomicBoolean(), { _, _ -> }) { prompt, _ ->
                val reply = JSONArray()
                (0 until 50).filter { prompt.contains(scenario.request(it)) }.forEach { i ->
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
        }
    }

    @Test fun recordedLocalModelRepliesMatchTheManualEditorWithoutCorrections() {
        // Keep duplicate keys in the model output intact until production decoding.
        val recordings = requireNotNull(javaClass.getResourceAsStream("/agent/qwen35-parity.jsonl"))
            .bufferedReader().useLines { lines -> lines.map { JSONArray(it) }.toList() }
        val scenario = AssistantParityScenario()
        scenario.verify { lookup, clock, input ->
            val interpreter = FormInterpreter(lookup, clock.today(), TaskSlot.MIDDAY)
            var index = -1
            var headerChecks = 0
            var attempts = 0
            val result = requireNotNull(interpreter.interpret(input, null, AtomicBoolean(), { done, total ->
                check(total == recordings.size)
                index = done
                attempts = 0
            }) { prompt, _ ->
                val request = scenario.request(index)
                if (prompt.contains(request)) {
                    val column = if (attempts++ == 0) 0 else 2
                    if (recordings[index].isNull(column)) throw IllegalArgumentException("Token budget")
                    recordings[index].getString(column)
                } else {
                    check(prompt.contains(request.substringBefore('\n')))
                    headerChecks++
                    recordings[index].getString(1)
                }
            })
            check(headerChecks > 0)
            result
        }
    }
}
