package com.autopoweroff.app.domain

import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.InactivityMode
import com.autopoweroff.app.domain.Scheduling.IdleState
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulingTest {

    private val zone = ZoneId.of("UTC")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun idleState_followsPriorities() {
        val on = AppSettings(isEnabled = true)
        assertEquals(IdleState.DISABLED, Scheduling.idleState(AppSettings(), true, false, false))
        assertEquals(IdleState.CHARGING_PAUSED, Scheduling.idleState(on, true, true, false))
        assertEquals(IdleState.ARMED, Scheduling.idleState(on.copy(pauseWhileCharging = false), true, true, false))
        assertEquals(IdleState.WAITING_FOR_ACTIVITY, Scheduling.idleState(on, true, false, true))
        assertEquals(IdleState.WAITING_FOR_SCREEN_OFF, Scheduling.idleState(on, false, false, false))
        assertEquals(IdleState.ARMED, Scheduling.idleState(on, true, false, false))
        assertEquals(IdleState.ARMED, Scheduling.idleState(on.copy(inactivityMode = InactivityMode.ALWAYS), false, false, false))
    }

    @Test
    fun nextBedtime_laterToday() {
        // 2026-12-14 is a Monday.
        val now = at(2026, 12, 14, 20, 0)
        assertEquals(at(2026, 12, 14, 23, 30), Scheduling.nextBedtimeMillis(now, 23, 30, AppSettings.ALL_DAYS_MASK, zone))
    }

    @Test
    fun nextBedtime_rollsToTomorrowWhenPassed() {
        val now = at(2026, 12, 14, 23, 30)
        assertEquals(at(2026, 12, 15, 23, 30), Scheduling.nextBedtimeMillis(now, 23, 30, AppSettings.ALL_DAYS_MASK, zone))
    }

    @Test
    fun nextBedtime_skipsDisabledDays() {
        val weekdays = DayOfWeek.entries.take(5).fold(0) { acc, d -> acc or Scheduling.dayBit(d) }
        // Friday 2026-12-18 after bedtime -> next is Monday 2026-12-21.
        val now = at(2026, 12, 18, 23, 45)
        assertEquals(at(2026, 12, 21, 23, 0), Scheduling.nextBedtimeMillis(now, 23, 0, weekdays, zone))
    }

    @Test
    fun nextBedtime_noDays_returnsNull() {
        assertNull(Scheduling.nextBedtimeMillis(at(2026, 12, 14, 1, 0), 2, 0, 0, zone))
    }

    @Test
    fun lowBattery_firesOnceAndRearms() {
        val s = AppSettings(isEnabled = true, lowBatteryAutoOffEnabled = true, lowBatteryThresholdPercent = 5)
        assertTrue(Scheduling.shouldTriggerLowBattery(s, 5, isCharging = false, alreadyLatched = false))
        assertFalse(Scheduling.shouldTriggerLowBattery(s, 4, isCharging = false, alreadyLatched = true))
        assertFalse(Scheduling.shouldTriggerLowBattery(s, 4, isCharging = true, alreadyLatched = false))
        assertFalse(Scheduling.shouldTriggerLowBattery(s, 6, isCharging = false, alreadyLatched = false))
        assertFalse(Scheduling.shouldTriggerLowBattery(s, -1, isCharging = false, alreadyLatched = false))
        assertFalse(Scheduling.shouldReleaseLowBatteryLatch(s, 7, isCharging = false))
        assertTrue(Scheduling.shouldReleaseLowBatteryLatch(s, 8, isCharging = false))
        assertTrue(Scheduling.shouldReleaseLowBatteryLatch(s, 3, isCharging = true))
    }

    @Test
    fun formatting() {
        assertEquals("05:07", Scheduling.formatDuration(307))
        assertEquals("1:00:05", Scheduling.formatDuration(3605))
        assertEquals("00:00", Scheduling.formatDuration(-3))
        assertEquals("45m", Scheduling.formatMinutesLabel(45))
        assertEquals("2h", Scheduling.formatMinutesLabel(120))
        assertEquals("1h 30m", Scheduling.formatMinutesLabel(90))
    }
}
