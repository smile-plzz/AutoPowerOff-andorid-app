package com.autopoweroff.app.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    private class FakeSettingsRepository(initialSettings: AppSettings = AppSettings()) : SettingsRepository {
        private val _flow = MutableStateFlow(initialSettings)
        override val settingsFlow: StateFlow<AppSettings> = _flow.asStateFlow()

        override fun getSettings(): AppSettings = _flow.value
        override fun updateSettings(settings: AppSettings) { _flow.value = settings }
        override fun setEnabled(enabled: Boolean) { updateSettings(getSettings().copy(isEnabled = enabled)) }
        override fun setIdleTimeoutMinutes(minutes: Int) { updateSettings(getSettings().copy(idleTimeoutMinutes = minutes)) }
        override fun setPowerOffMode(mode: PowerOffMode) { updateSettings(getSettings().copy(powerOffMode = mode)) }
        override fun setWarningCountdownSeconds(seconds: Int) { updateSettings(getSettings().copy(warningCountdownSeconds = seconds)) }
        override fun setPauseWhileCharging(pause: Boolean) { updateSettings(getSettings().copy(pauseWhileCharging = pause)) }
        override fun setResetOnMovement(reset: Boolean) { updateSettings(getSettings().copy(resetOnMovement = reset)) }
        override fun setStartOnBoot(start: Boolean) { updateSettings(getSettings().copy(startOnBoot = start)) }
        override fun setInactivityMode(mode: InactivityMode) { updateSettings(getSettings().copy(inactivityMode = mode)) }
        override fun setLowBatteryAutoOffEnabled(enabled: Boolean) { updateSettings(getSettings().copy(lowBatteryAutoOffEnabled = enabled)) }
        override fun setLowBatteryThresholdPercent(percent: Int) { updateSettings(getSettings().copy(lowBatteryThresholdPercent = percent)) }
        override fun setScheduledAutoOffEnabled(enabled: Boolean) { updateSettings(getSettings().copy(scheduledAutoOffEnabled = enabled)) }
        override fun setScheduledTime(hour: Int, minute: Int) { updateSettings(getSettings().copy(scheduledHour = hour, scheduledMinute = minute)) }
        override fun setWarningSoundEnabled(enabled: Boolean) { updateSettings(getSettings().copy(warningSoundEnabled = enabled)) }
        override fun setWarningVibrationEnabled(enabled: Boolean) { updateSettings(getSettings().copy(warningVibrationEnabled = enabled)) }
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
        assertFalse(settings.startOnBoot)
        assertEquals(InactivityMode.SCREEN_OFF, settings.inactivityMode)
        assertFalse(settings.lowBatteryAutoOffEnabled)
        assertEquals(5, settings.lowBatteryThresholdPercent)
        assertFalse(settings.scheduledAutoOffEnabled)

        assertEquals(1800L, settings.totalIdleTimeoutSeconds)
        assertEquals(1770L, settings.warningThresholdSeconds)
        assertEquals(1800000L, settings.totalIdleTimeoutMillis)
        assertEquals(1770000L, settings.warningThresholdMillis)
    }

    @Test
    fun calculations_handleCustomIntervalsCorrectly() {
        val settings = AppSettings(
            idleTimeoutMinutes = 15,
            warningCountdownSeconds = 60
        )
        assertEquals(900L, settings.totalIdleTimeoutSeconds)
        assertEquals(840L, settings.warningThresholdSeconds)
        assertEquals(900000L, settings.totalIdleTimeoutMillis)
        assertEquals(840000L, settings.warningThresholdMillis)
    }

    @Test
    fun fakeRepository_updatesAllNewSettings() {
        val repository = FakeSettingsRepository()
        repository.setInactivityMode(InactivityMode.ALWAYS)
        repository.setLowBatteryAutoOffEnabled(true)
        repository.setLowBatteryThresholdPercent(10)
        repository.setScheduledAutoOffEnabled(true)
        repository.setScheduledTime(3, 30)
        repository.setWarningSoundEnabled(false)
        repository.setWarningVibrationEnabled(false)

        val updated = repository.getSettings()
        assertEquals(InactivityMode.ALWAYS, updated.inactivityMode)
        assertTrue(updated.lowBatteryAutoOffEnabled)
        assertEquals(10, updated.lowBatteryThresholdPercent)
        assertTrue(updated.scheduledAutoOffEnabled)
        assertEquals(3, updated.scheduledHour)
        assertEquals(30, updated.scheduledMinute)
        assertFalse(updated.warningSoundEnabled)
        assertFalse(updated.warningVibrationEnabled)
    }

    @Test
    fun inactivityMode_fromName_fallbackToScreenOff() {
        assertEquals(InactivityMode.SCREEN_OFF, InactivityMode.fromName("UNKNOWN"))
        assertEquals(InactivityMode.ALWAYS, InactivityMode.fromName("ALWAYS"))
        assertEquals(InactivityMode.SCREEN_OFF, InactivityMode.fromName("SCREEN_OFF"))
    }
}
