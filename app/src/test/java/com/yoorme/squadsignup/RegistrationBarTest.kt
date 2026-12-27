package com.yoorme.squadsignup

import com.yoorme.squadsignup.ui.events.RegistrationBar
import org.junit.Assert.assertEquals
import org.junit.Test

class RegistrationBarTest {
    private fun checkBar(count: Int, substitutes: Int, expected: List<Int>) {
        val bar = RegistrationBar(count, substitutes)
        assertEquals(expected, listOf(bar.registered, bar.reserves, bar.empty))
    }

    @Test fun partialRosterLeavesUnusedSpace() {
        checkBar(0, 0, listOf(0, 0, 20))
        checkBar(3, 9, listOf(3, 9, 8))
        checkBar(8, 1, listOf(8, 1, 11))
    }

    @Test fun reservesOnlyFillRemainingSlots() {
        checkBar(0, 30, listOf(0, 20, 0))
        checkBar(15, 5, listOf(15, 5, 0))
        checkBar(18, 9, listOf(18, 2, 0))
    }

    @Test fun registeredPlayersAlwaysTakePriority() {
        checkBar(20, 9, listOf(20, 0, 0))
        checkBar(25, 2, listOf(20, 0, 0))
    }
}
