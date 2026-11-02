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
    val warningSoundEnabled: Boolean = true,
    val warningVibrationEnabled: Boolean = true
) {
    val totalIdleTimeoutSeconds: Long
        get() = idleTimeoutMinutes.toLong() * 60L

    val warningThresholdSeconds: Long
        get() = (totalIdleTimeoutSeconds - warningCountdownSeconds).coerceAtLeast(0L)

    val totalIdleTimeoutMillis: Long
        get() = totalIdleTimeoutSeconds * 1000L

    val warningThresholdMillis: Long
        get() = warningThresholdSeconds * 1000L
}
