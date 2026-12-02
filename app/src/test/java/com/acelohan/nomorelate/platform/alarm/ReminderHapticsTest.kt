package com.acelohan.nomorelate.platform.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderHapticsTest {
    @Test fun `patterns start immediately and contain vibration`() {
        val patterns = listOf(
            ReminderHaptics.PREP_PATTERN,
            ReminderHaptics.LEAVE_PATTERN,
            ReminderHaptics.DEADLINE_PATTERN,
        )
        for (pattern in patterns) {
            assertTrue(pattern.size >= 3)
            assertTrue(pattern.size >= 2)
            assertEquals(0L, pattern[0])
            assertTrue(pattern.any { it < 0 }.not())
            assertTrue(pattern.any { it > 0 })
        }
    }

    @Test fun `leave reminder is more urgent than get-ready`() {
        assertTrue(ReminderHaptics.LEAVE_PATTERN.sum() > ReminderHaptics.PREP_PATTERN.sum())
    }

    @Test fun `deadline loop restarts inside its pattern`() {
        val pattern = ReminderHaptics.DEADLINE_PATTERN
        assertTrue(ReminderHaptics.DEADLINE_REPEAT_INDEX in pattern.indices)
    }
}
