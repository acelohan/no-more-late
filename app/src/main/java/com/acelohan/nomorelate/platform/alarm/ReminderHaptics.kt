package com.acelohan.nomorelate.platform.alarm

/**
 * Vibration patterns for commute reminders. Waveforms start with no initial
 * delay; entries alternate vibrate and pause durations in milliseconds.
 */
object ReminderHaptics {
    /** Gentle double buzz for the get-ready reminder. */
    val PREP_PATTERN = longArrayOf(0, 300, 250, 300)

    /** Urgent triple buzz for the leave-home reminder. */
    val LEAVE_PATTERN = longArrayOf(0, 500, 200, 500, 200, 500)

    /** Buzz-pause loop while the deadline alarm rings. */
    val DEADLINE_PATTERN = longArrayOf(0, 700, 300)

    /** Index into [DEADLINE_PATTERN] where the service loop restarts. */
    const val DEADLINE_REPEAT_INDEX = 0
}
