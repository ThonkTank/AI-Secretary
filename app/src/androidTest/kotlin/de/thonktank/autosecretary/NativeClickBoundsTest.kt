package de.thonktank.autosecretary

import android.graphics.Rect
import androidx.test.uiautomator.StaleObjectException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class NativeClickBoundsTest {
    @Test
    fun replacesMultipleStaleNodesAndWaitsForVisibleBoundsBeforeOneTap() {
        var time = 0L
        var discoveries = 0
        val expected = Rect(10, 20, 30, 40)
        val taps = mutableListOf<Rect>()
        tapNativeWhenReady(
            discoverBounds = {
                when (++discoveries) {
                    1, 2 -> throw StaleObjectException()
                    3 -> null
                    4 -> Rect()
                    else -> expected
                }
            },
            tap = { taps.add(it) },
            failure = { AssertionError("Unexpected timeout") },
            now = { time },
            pause = { time += 40 },
        )
        assertEquals(5, discoveries)
        assertEquals(listOf(expected), taps)
    }

    @Test
    fun unavailableTargetFailsWithinOriginalBudgetWithoutTap() {
        var time = 0L
        var discoveries = 0
        var taps = 0
        val expected = AssertionError("Target not reachable")
        val actual = runCatching {
            tapNativeWhenReady(
                discoverBounds = {
                    discoveries++
                    if (discoveries % 2 == 0) Rect() else throw StaleObjectException()
                },
                tap = { taps++ },
                failure = { expected },
                now = { time },
                pause = { time += 1_000 },
            )
        }.exceptionOrNull()
        assertSame(expected, actual)
        assertEquals(5_000L, time)
        assertEquals(5, discoveries)
        assertEquals(0, taps)
    }

    @Test
    fun actionFailureRemainsVisibleWithoutRediscoveryOrSecondTap() {
        var discoveries = 0
        var taps = 0
        val expected = AssertionError("Tap failed")
        val actual = runCatching {
            tapNativeWhenReady(
                discoverBounds = { discoveries++; Rect(10, 20, 30, 40) },
                tap = { taps++; throw expected },
                failure = { AssertionError("Unexpected timeout") },
                now = { 0L },
                pause = { throw AssertionError("Unexpected retry") },
            )
        }.exceptionOrNull()
        assertSame(expected, actual)
        assertEquals(1, discoveries)
        assertEquals(1, taps)
    }
}
