package com.autopoweroff.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    class FakeSettingsRepository(initial: AppSettings = AppSettings()) : SettingsRepository {
        private val flow = MutableStateFlow(initial)
        override val settingsFlow: StateFlow<AppSettings> = flow.asStateFlow()
        override fun getSettings(): AppSettings = flow.value
        override fun updateSettings(settings: AppSettings) { flow.value = settings }
    }

    @Test
    fun defaultSettings_areSafeAndValid() {
        val settings = AppSettings()
        assertFalse(settings.isEnabled)
        assertEquals(30, settings.idleTimeoutMinutes)
        assertEquals(PowerOffMode.ACCESSIBILITY_LOCK, settings.powerOffMode)
        assertEquals(30, settings.warningCountdownSeconds)
        assertTrue(settings.pauseWhileCharging)
        assertTrue(settings.resetOnMovement)
        assertTrue(settings.pauseDuringMediaOrCall)
        assertTrue(settings.detectTouchActivity)
        assertFalse(settings.startOnBoot)
        assertEquals(InactivityMode.SCREEN_OFF, settings.inactivityMode)
        assertEquals(AppSettings.ALL_DAYS_MASK, settings.scheduledDaysMask)
        assertEquals(1800L, settings.totalIdleTimeoutSeconds)
        assertEquals(1770L, settings.warningThresholdSeconds)
        assertEquals(1_800_000L, settings.totalIdleTimeoutMillis)
        assertEquals(1_770_000L, settings.warningThresholdMillis)
    }

    @Test
    fun warningThreshold_neverNegative() {
        val settings = AppSettings(idleTimeoutMinutes = 1, warningCountdownSeconds = 120)
        assertEquals(0L, settings.warningThresholdSeconds)
    }

    @Test
    fun sanitized_clampsOutOfRangeValues() {
        val s = AppSettings(
            idleTimeoutMinutes = 0,
            warningCountdownSeconds = 9999,
            lowBatteryThresholdPercent = 90,
            scheduledHour = 30,
            scheduledMinute = -4,
            scheduledDaysMask = 0xFFFF
        ).sanitized()
        assertEquals(AppSettings.MIN_TIMEOUT_MINUTES, s.idleTimeoutMinutes)
        assertEquals(300, s.warningCountdownSeconds)
        assertEquals(50, s.lowBatteryThresholdPercent)
        assertEquals(23, s.scheduledHour)
        assertEquals(0, s.scheduledMinute)
        assertEquals(AppSettings.ALL_DAYS_MASK, s.scheduledDaysMask)
    }

    @Test
    fun repositoryDefaults_updateEveryField() {
        val repository = FakeSettingsRepository()
        repository.setInactivityMode(InactivityMode.ALWAYS)
        repository.setLowBatteryAutoOffEnabled(true)
        repository.setLowBatteryThresholdPercent(10)
        repository.setScheduledAutoOffEnabled(true)
        repository.setScheduledTime(3, 30)
        repository.setScheduledDaysMask(0b0011111)
        repository.setWarningSoundEnabled(false)
        repository.setWarningVibrationEnabled(false)
        repository.setPauseDuringMediaOrCall(false)
        repository.setDetectTouchActivity(false)
        repository.setIdleTimeoutMinutes(100_000)

        val updated = repository.getSettings()
        assertEquals(InactivityMode.ALWAYS, updated.inactivityMode)
        assertTrue(updated.lowBatteryAutoOffEnabled)
        assertEquals(10, updated.lowBatteryThresholdPercent)
        assertTrue(updated.scheduledAutoOffEnabled)
        assertEquals(3, updated.scheduledHour)
        assertEquals(30, updated.scheduledMinute)
        assertEquals(0b0011111, updated.scheduledDaysMask)
        assertFalse(updated.warningSoundEnabled)
        assertFalse(updated.warningVibrationEnabled)
        assertFalse(updated.pauseDuringMediaOrCall)
        assertFalse(updated.detectTouchActivity)
        assertEquals(AppSettings.MAX_TIMEOUT_MINUTES, updated.idleTimeoutMinutes)
    }

    @Test
    fun enums_fromName_fallBackSafely() {
        assertEquals(InactivityMode.SCREEN_OFF, InactivityMode.fromName("UNKNOWN"))
        assertEquals(InactivityMode.ALWAYS, InactivityMode.fromName("always"))
        assertEquals(PowerOffMode.ACCESSIBILITY_LOCK, PowerOffMode.fromName(null))
        assertEquals(PowerOffMode.ACCESSIBILITY_POWER_OFF, PowerOffMode.fromName("ACCESSIBILITY_POWER_OFF"))
    }

    @Test
    fun logEvent_roundTripsAndRejectsGarbage() {
        val event = LogEvent(1234L, EventType.FAILED, "Root shutdown failed\nsecond line")
        val decoded = LogEvent.decode(event.encode())!!
        assertEquals(1234L, decoded.timestampMillis)
        assertEquals(EventType.FAILED, decoded.type)
        assertEquals("Root shutdown failed second line", decoded.message)
        assertNull(LogEvent.decode("not an event"))
    }
}
