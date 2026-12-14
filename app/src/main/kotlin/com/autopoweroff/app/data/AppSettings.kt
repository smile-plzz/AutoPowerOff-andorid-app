package com.autopoweroff.app.data

/**
 * Configuration preferences for AutoPowerOff.
 */
data class AppSettings(
    val isEnabled: Boolean = false,
    val idleTimeoutMinutes: Int = 30,
    val powerOffMode: PowerOffMode = PowerOffMode.ACCESSIBILITY_LOCK,
    val warningCountdownSeconds: Int = 30,
    val pauseWhileCharging: Boolean = true,
    val resetOnMovement: Boolean = true,
    val startOnBoot: Boolean = false,
    val inactivityMode: InactivityMode = InactivityMode.SCREEN_OFF,
    val lowBatteryAutoOffEnabled: Boolean = false,
    val lowBatteryThresholdPercent: Int = 5,
    val scheduledAutoOffEnabled: Boolean = false,
    val scheduledHour: Int = 2,
    val scheduledMinute: Int = 0,
    /** Bit mask of enabled days for bedtime, bit 0 = Monday … bit 6 = Sunday. */
    val scheduledDaysMask: Int = ALL_DAYS_MASK,
    val warningSoundEnabled: Boolean = true,
    val warningVibrationEnabled: Boolean = true,
    /** Postpone the idle power action while audio is playing or a call is active. */
    val pauseDuringMediaOrCall: Boolean = true,
    /** Treat taps, scrolls and typing (seen by the accessibility service) as activity. */
    val detectTouchActivity: Boolean = true
) {
    val totalIdleTimeoutSeconds: Long
        get() = idleTimeoutMinutes.toLong() * 60L

    val warningThresholdSeconds: Long
        get() = (totalIdleTimeoutSeconds - warningCountdownSeconds).coerceAtLeast(0L)

    val totalIdleTimeoutMillis: Long
        get() = totalIdleTimeoutSeconds * 1000L

    val warningThresholdMillis: Long
        get() = warningThresholdSeconds * 1000L

    /** Returns a copy with every value clamped to a supported range. */
    fun sanitized(): AppSettings = copy(
        idleTimeoutMinutes = idleTimeoutMinutes.coerceIn(MIN_TIMEOUT_MINUTES, MAX_TIMEOUT_MINUTES),
        warningCountdownSeconds = warningCountdownSeconds.coerceIn(5, 300),
        lowBatteryThresholdPercent = lowBatteryThresholdPercent.coerceIn(1, 50),
        scheduledHour = scheduledHour.coerceIn(0, 23),
        scheduledMinute = scheduledMinute.coerceIn(0, 59),
        scheduledDaysMask = scheduledDaysMask and ALL_DAYS_MASK
    )

    companion object {
        const val ALL_DAYS_MASK = 0b1111111
        const val MIN_TIMEOUT_MINUTES = 1
        const val MAX_TIMEOUT_MINUTES = 24 * 60
    }
}
