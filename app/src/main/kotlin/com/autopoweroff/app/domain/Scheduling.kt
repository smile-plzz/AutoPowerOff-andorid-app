package com.autopoweroff.app.domain

import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.InactivityMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Pure scheduling rules, kept free of Android types so they can be unit tested.
 */
object Scheduling {

    /** Why the idle countdown is or is not running. */
    enum class IdleState { DISABLED, CHARGING_PAUSED, WAITING_FOR_SCREEN_OFF, WAITING_FOR_ACTIVITY, ARMED }

    fun idleState(
        settings: AppSettings,
        isScreenOff: Boolean,
        isCharging: Boolean,
        awaitingActivity: Boolean
    ): IdleState = when {
        !settings.isEnabled -> IdleState.DISABLED
        isCharging && settings.pauseWhileCharging -> IdleState.CHARGING_PAUSED
        awaitingActivity -> IdleState.WAITING_FOR_ACTIVITY
        settings.inactivityMode == InactivityMode.SCREEN_OFF && !isScreenOff -> IdleState.WAITING_FOR_SCREEN_OFF
        else -> IdleState.ARMED
    }

    /** Bit for [day] in [AppSettings.scheduledDaysMask] (Monday = bit 0). */
    fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1)

    /**
     * Next wall-clock time (epoch millis) the bedtime action should fire, or null when no day is selected.
     */
    fun nextBedtimeMillis(
        nowMillis: Long,
        hour: Int,
        minute: Int,
        daysMask: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (daysMask and AppSettings.ALL_DAYS_MASK == 0) return null
        val now = ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), zone)
        for (offset in 0..7) {
            val candidate = now.toLocalDate().plusDays(offset.toLong())
                .atTime(hour, minute)
                .atZone(zone)
            if (!candidate.isAfter(now)) continue
            if (daysMask and dayBit(candidate.dayOfWeek) != 0) {
                return candidate.toInstant().toEpochMilli()
            }
        }
        return null
    }

    /** Low battery fires once per discharge; it re-arms after charging or gaining [REARM_MARGIN] points. */
    fun shouldTriggerLowBattery(
        settings: AppSettings,
        batteryPercent: Int,
        isCharging: Boolean,
        alreadyLatched: Boolean
    ): Boolean = settings.isEnabled &&
        settings.lowBatteryAutoOffEnabled &&
        !isCharging &&
        !alreadyLatched &&
        batteryPercent in 0..settings.lowBatteryThresholdPercent

    fun shouldReleaseLowBatteryLatch(settings: AppSettings, batteryPercent: Int, isCharging: Boolean): Boolean =
        isCharging || batteryPercent > settings.lowBatteryThresholdPercent + REARM_MARGIN

    const val REARM_MARGIN = 2

    fun formatDuration(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    fun formatMinutesLabel(minutes: Int): String = when {
        minutes % 60 == 0 -> "${minutes / 60}h"
        minutes > 60 -> "${minutes / 60}h ${minutes % 60}m"
        else -> "${minutes}m"
    }
}
