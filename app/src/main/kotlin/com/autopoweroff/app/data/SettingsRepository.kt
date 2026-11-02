package com.autopoweroff.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface SettingsRepository {
    val settingsFlow: StateFlow<AppSettings>
    fun getSettings(): AppSettings
    fun updateSettings(settings: AppSettings)
    fun setEnabled(enabled: Boolean)
    fun setIdleTimeoutMinutes(minutes: Int)
    fun setPowerOffMode(mode: PowerOffMode)
    fun setWarningCountdownSeconds(seconds: Int)
    fun setPauseWhileCharging(pause: Boolean)
    fun setResetOnMovement(reset: Boolean)
    fun setStartOnBoot(start: Boolean)
    fun setInactivityMode(mode: InactivityMode)
    fun setLowBatteryAutoOffEnabled(enabled: Boolean)
    fun setLowBatteryThresholdPercent(percent: Int)
    fun setScheduledAutoOffEnabled(enabled: Boolean)
    fun setScheduledTime(hour: Int, minute: Int)
    fun setWarningSoundEnabled(enabled: Boolean)
    fun setWarningVibrationEnabled(enabled: Boolean)
}

class DefaultSettingsRepository(context: Context) : SettingsRepository {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _settingsFlow = MutableStateFlow(loadFromPrefs())
    override val settingsFlow: StateFlow<AppSettings> = _settingsFlow.asStateFlow()

    private fun loadFromPrefs(): AppSettings {
        return AppSettings(
            isEnabled = prefs.getBoolean(KEY_ENABLED, false),
            idleTimeoutMinutes = prefs.getInt(KEY_IDLE_TIMEOUT_MINUTES, 30),
            powerOffMode = PowerOffMode.fromName(prefs.getString(KEY_POWER_OFF_MODE, PowerOffMode.ACCESSIBILITY_LOCK.name)),
            warningCountdownSeconds = prefs.getInt(KEY_WARNING_COUNTDOWN_SECONDS, 30),
            pauseWhileCharging = prefs.getBoolean(KEY_PAUSE_WHILE_CHARGING, true),
            resetOnMovement = prefs.getBoolean(KEY_RESET_ON_MOVEMENT, true),
            startOnBoot = prefs.getBoolean(KEY_START_ON_BOOT, false),
            inactivityMode = InactivityMode.fromName(prefs.getString(KEY_INACTIVITY_MODE, InactivityMode.SCREEN_OFF.name)),
            lowBatteryAutoOffEnabled = prefs.getBoolean(KEY_LOW_BATTERY_ENABLED, false),
            lowBatteryThresholdPercent = prefs.getInt(KEY_LOW_BATTERY_THRESHOLD, 5),
            scheduledAutoOffEnabled = prefs.getBoolean(KEY_SCHEDULED_ENABLED, false),
            scheduledHour = prefs.getInt(KEY_SCHEDULED_HOUR, 2),
            scheduledMinute = prefs.getInt(KEY_SCHEDULED_MINUTE, 0),
            warningSoundEnabled = prefs.getBoolean(KEY_WARNING_SOUND, true),
            warningVibrationEnabled = prefs.getBoolean(KEY_WARNING_VIBRATION, true)
        )
    }

    override fun getSettings(): AppSettings = _settingsFlow.value

    override fun updateSettings(settings: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, settings.isEnabled)
            .putInt(KEY_IDLE_TIMEOUT_MINUTES, settings.idleTimeoutMinutes)
            .putString(KEY_POWER_OFF_MODE, settings.powerOffMode.name)
            .putInt(KEY_WARNING_COUNTDOWN_SECONDS, settings.warningCountdownSeconds)
            .putBoolean(KEY_PAUSE_WHILE_CHARGING, settings.pauseWhileCharging)
            .putBoolean(KEY_RESET_ON_MOVEMENT, settings.resetOnMovement)
            .putBoolean(KEY_START_ON_BOOT, settings.startOnBoot)
            .putString(KEY_INACTIVITY_MODE, settings.inactivityMode.name)
            .putBoolean(KEY_LOW_BATTERY_ENABLED, settings.lowBatteryAutoOffEnabled)
            .putInt(KEY_LOW_BATTERY_THRESHOLD, settings.lowBatteryThresholdPercent)
            .putBoolean(KEY_SCHEDULED_ENABLED, settings.scheduledAutoOffEnabled)
            .putInt(KEY_SCHEDULED_HOUR, settings.scheduledHour)
            .putInt(KEY_SCHEDULED_MINUTE, settings.scheduledMinute)
            .putBoolean(KEY_WARNING_SOUND, settings.warningSoundEnabled)
            .putBoolean(KEY_WARNING_VIBRATION, settings.warningVibrationEnabled)
            .apply()
        _settingsFlow.value = settings
    }

    override fun setEnabled(enabled: Boolean) {
        updateSettings(getSettings().copy(isEnabled = enabled))
    }

    override fun setIdleTimeoutMinutes(minutes: Int) {
        updateSettings(getSettings().copy(idleTimeoutMinutes = minutes))
    }

    override fun setPowerOffMode(mode: PowerOffMode) {
        updateSettings(getSettings().copy(powerOffMode = mode))
    }

    override fun setWarningCountdownSeconds(seconds: Int) {
        updateSettings(getSettings().copy(warningCountdownSeconds = seconds))
    }

    override fun setPauseWhileCharging(pause: Boolean) {
        updateSettings(getSettings().copy(pauseWhileCharging = pause))
    }

    override fun setResetOnMovement(reset: Boolean) {
        updateSettings(getSettings().copy(resetOnMovement = reset))
    }

    override fun setStartOnBoot(start: Boolean) {
        updateSettings(getSettings().copy(startOnBoot = start))
    }

    override fun setInactivityMode(mode: InactivityMode) {
        updateSettings(getSettings().copy(inactivityMode = mode))
    }

    override fun setLowBatteryAutoOffEnabled(enabled: Boolean) {
        updateSettings(getSettings().copy(lowBatteryAutoOffEnabled = enabled))
    }

    override fun setLowBatteryThresholdPercent(percent: Int) {
        updateSettings(getSettings().copy(lowBatteryThresholdPercent = percent))
    }

    override fun setScheduledAutoOffEnabled(enabled: Boolean) {
        updateSettings(getSettings().copy(scheduledAutoOffEnabled = enabled))
    }

    override fun setScheduledTime(hour: Int, minute: Int) {
        updateSettings(getSettings().copy(scheduledHour = hour, scheduledMinute = minute))
    }

    override fun setWarningSoundEnabled(enabled: Boolean) {
        updateSettings(getSettings().copy(warningSoundEnabled = enabled))
    }

    override fun setWarningVibrationEnabled(enabled: Boolean) {
        updateSettings(getSettings().copy(warningVibrationEnabled = enabled))
    }

    companion object {
        private const val PREFS_NAME = "auto_power_off_preferences"
        private const val KEY_ENABLED = "key_enabled"
        private const val KEY_IDLE_TIMEOUT_MINUTES = "key_idle_timeout_minutes"
        private const val KEY_POWER_OFF_MODE = "key_power_off_mode"
        private const val KEY_WARNING_COUNTDOWN_SECONDS = "key_warning_countdown_seconds"
        private const val KEY_PAUSE_WHISE_CHARGING = "key_pause_while_charging" // legacy key
        private const val KEY_PAUSE_WHILE_CHARGING = "key_pause_while_charging"
        private const val KEY_RESET_ON_MOVEMENT = "key_reset_on_movement"
        private const val KEY_START_ON_BOOT = "key_start_on_boot"
        private const val KEY_INACTIVITY_MODE = "key_inactivity_mode"
        private const val KEY_LOW_BATTERY_ENABLED = "key_low_battery_enabled"
        private const val KEY_LOW_BATTERY_THRESHOLD = "key_low_battery_threshold"
        private const val KEY_SCHEDULED_ENABLED = "key_scheduled_enabled"
        private const val KEY_SCHEDULED_HOUR = "key_scheduled_hour"
        private const val KEY_SCHEDULED_MINUTE = "key_scheduled_minute"
        private const val KEY_WARNING_SOUND = "key_warning_sound"
        private const val KEY_WARNING_VIBRATION = "key_warning_vibration"

        @Volatile
        private var INSTANCE: DefaultSettingsRepository? = null

        fun getInstance(context: Context): DefaultSettingsRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: DefaultSettingsRepository(context).also { INSTANCE = it }
            }
        }
    }
}
