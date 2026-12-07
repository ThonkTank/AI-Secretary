package de.thonktank.autosecretary

import de.thonktank.autosecretary.domain.model.FlowDelayPolicy
import org.junit.Assert.*
import org.junit.Test

class FlowWaitInputTest {
    @Test fun openingChoosesTheExistingDisplayUnitWithoutChangingTheDelay() {
        listOf(
            Triple(0L, "0", FlowWaitUnit.MINUTES),
            Triple(60_000L, "1", FlowWaitUnit.MINUTES),
            Triple(90_000L, "1.5", FlowWaitUnit.MINUTES),
            Triple(3_600_000L, "1", FlowWaitUnit.HOURS),
            Triple(86_400_000L, "1", FlowWaitUnit.DAYS),
        ).forEach { (millis, amount, unit) ->
            val policy = FlowDelayPolicy.fixed(millis)
            val input = FlowWaitInput.fromPolicy(policy)
            assertEquals(amount, input.amountText)
            assertEquals(unit, input.unit)
            assertFalse(input.askOnStart)
            assertEquals(policy, input.toPolicy())
        }
    }

    @Test fun openingAndSubmittingPreservesSubMinuteMilliseconds() {
        listOf(1L, 1_234L, 59_999L, FlowDelayPolicy.MAX_DELAY_MILLIS - 1).forEach { millis ->
            val input = FlowWaitInput.fromPolicy(FlowDelayPolicy.fixed(millis))
            assertEquals(millis, input.toPolicy().defaultDelayMillis)
        }
    }

    @Test fun fractionalAmountsAcceptCommaAndDotInEveryUnit() {
        listOf(
            Triple(FlowWaitUnit.MINUTES, "1.5", 90_000L),
            Triple(FlowWaitUnit.HOURS, "1.25", 4_500_000L),
            Triple(FlowWaitUnit.DAYS, "0.5", 43_200_000L),
        ).forEach { (unit, amount, millis) ->
            listOf(amount, amount.replace('.', ',')).forEach { text ->
                assertEquals(millis, FlowWaitInput(text, unit, false).toPolicy().defaultDelayMillis)
            }
        }
    }

    @Test fun fractionalMillisecondsKeepHalfUpRounding() {
        assertEquals(1L, FlowWaitInput("0.0000249", FlowWaitUnit.MINUTES, false).toPolicy().defaultDelayMillis)
        assertEquals(2L, FlowWaitInput("0.000025", FlowWaitUnit.MINUTES, false).toPolicy().defaultDelayMillis)
    }

    @Test fun unchangedEffectiveDelayPreservesBothRememberedAndDefaultValues() {
        val previous = FlowDelayPolicy.rememberLast(60_000L).remember(3_600_000L)
        val input = FlowWaitInput.fromPolicy(previous)
        assertEquals("1", input.amountText)
        assertEquals(FlowWaitUnit.HOURS, input.unit)
        assertTrue(input.askOnStart)
        assertSame(previous, input.toPolicy(previous))
        assertSame(previous, input.copy(amountText = "60,0", unit = FlowWaitUnit.MINUTES).toPolicy(previous))
    }

    @Test fun changingTheDelayOrModeCreatesTheRequestedPolicy() {
        val previous = FlowDelayPolicy.rememberLast(60_000L).remember(120_000L)
        val input = FlowWaitInput.fromPolicy(previous)
        assertEquals(FlowDelayPolicy.rememberLast(180_000L), input.copy(amountText = "3").toPolicy(previous))
        assertEquals(FlowDelayPolicy.fixed(120_000L), input.copy(askOnStart = false).toPolicy(previous))
        assertEquals(FlowDelayPolicy.rememberLast(120_000L), input.toPolicy(FlowDelayPolicy.fixed(120_000L)))
    }

    @Test fun domainBoundsApplyToTheConvertedDuration() {
        listOf(false, true).forEach { ask ->
            assertEquals(0L, FlowWaitInput("0", FlowWaitUnit.DAYS, ask).toPolicy().defaultDelayMillis)
            assertEquals(FlowDelayPolicy.MAX_DELAY_MILLIS,
                FlowWaitInput("30", FlowWaitUnit.DAYS, ask).toPolicy().defaultDelayMillis)
            assertThrows(IllegalArgumentException::class.java) {
                FlowWaitInput("-1", FlowWaitUnit.MINUTES, ask).toPolicy()
            }
            assertThrows(IllegalArgumentException::class.java) {
                FlowWaitInput("43200.00002", FlowWaitUnit.MINUTES, ask).toPolicy()
            }
        }
    }

    @Test fun incompleteAndInvalidInputIsKeptRawUntilSubmission() {
        listOf("", "-", "1,,2", " 1 ", "roh 🪴 \uD83D").forEach { text ->
            val input = FlowWaitInput(text, FlowWaitUnit.MINUTES, false)
            assertEquals(text, input.amountText)
            assertThrows(NumberFormatException::class.java) { input.toPolicy() }
            assertEquals(text, input.amountText)
        }
        assertThrows(ArithmeticException::class.java) {
            FlowWaitInput("1e100", FlowWaitUnit.DAYS, false).toPolicy()
        }
    }
}
