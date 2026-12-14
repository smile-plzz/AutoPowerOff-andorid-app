package com.autopoweroff.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface SettingsRepository {
    val settingsFlow: StateFlow<AppSettings>
    fun getSettings(): AppSettings
    fun updateSettings(settings: AppSettings)

    fun update(transform: (AppSettings) -> AppSettings) = updateSettings(transform(getSettings()).sanitized())

    fun setEnabled(enabled: Boolean) = update { it.copy(isEnabled = enabled) }
    fun setIdleTimeoutMinutes(minutes: Int) = update { it.copy(idleTimeoutMinutes = minutes) }
    fun setPowerOffMode(mode: PowerOffMode) = update { it.copy(powerOffMode = mode) }
    fun setWarningCountdownSeconds(seconds: Int) = update { it.copy(warningCountdownSeconds = seconds) }
    fun setPauseWhileCharging(pause: Boolean) = update { it.copy(pauseWhileCharging = pause) }
    fun setResetOnMovement(reset: Boolean) = update { it.copy(resetOnMovement = reset) }
    fun setStartOnBoot(start: Boolean) = update { it.copy(startOnBoot = start) }
    fun setInactivityMode(mode: InactivityMode) = update { it.copy(inactivityMode = mode) }
    fun setLowBatteryAutoOffEnabled(enabled: Boolean) = update { it.copy(lowBatteryAutoOffEnabled = enabled) }
    fun setLowBatteryThresholdPercent(percent: Int) = update { it.copy(lowBatteryThresholdPercent = percent) }
    fun setScheduledAutoOffEnabled(enabled: Boolean) = update { it.copy(scheduledAutoOffEnabled = enabled) }
    fun setScheduledTime(hour: Int, minute: Int) = update { it.copy(scheduledHour = hour, scheduledMinute = minute) }
    fun setScheduledDaysMask(mask: Int) = update { it.copy(scheduledDaysMask = mask) }
    fun setWarningSoundEnabled(enabled: Boolean) = update { it.copy(warningSoundEnabled = enabled) }
    fun setWarningVibrationEnabled(enabled: Boolean) = update { it.copy(warningVibrationEnabled = enabled) }
    fun setPauseDuringMediaOrCall(enabled: Boolean) = update { it.copy(pauseDuringMediaOrCall = enabled) }
    fun setDetectTouchActivity(enabled: Boolean) = update { it.copy(detectTouchActivity = enabled) }
}

class DefaultSettingsRepository(context: Context) : SettingsRepository {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _settingsFlow = MutableStateFlow(loadFromPrefs())
    override val settingsFlow: StateFlow<AppSettings> = _settingsFlow.asStateFlow()

    private fun loadFromPrefs(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            isEnabled = prefs.getBoolean(KEY_ENABLED, d.isEnabled),
            idleTimeoutMinutes = prefs.getInt(KEY_IDLE_TIMEOUT_MINUTES, d.idleTimeoutMinutes),
            powerOffMode = PowerOffMode.fromName(prefs.getString(KEY_POWER_OFF_MODE, d.powerOffMode.name)),
            warningCountdownSeconds = prefs.getInt(KEY_WARNING_COUNTDOWN_SECONDS, d.warningCountdownSeconds),
            pauseWhileCharging = prefs.getBoolean(KEY_PAUSE_WHILE_CHARGING, d.pauseWhileCharging),
            resetOnMovement = prefs.getBoolean(KEY_RESET_ON_MOVEMENT, d.resetOnMovement),
            startOnBoot = prefs.getBoolean(KEY_START_ON_BOOT, d.startOnBoot),
            inactivityMode = InactivityMode.fromName(prefs.getString(KEY_INACTIVITY_MODE, d.inactivityMode.name)),
            lowBatteryAutoOffEnabled = prefs.getBoolean(KEY_LOW_BATTERY_ENABLED, d.lowBatteryAutoOffEnabled),
            lowBatteryThresholdPercent = prefs.getInt(KEY_LOW_BATTERY_THRESHOLD, d.lowBatteryThresholdPercent),
            scheduledAutoOffEnabled = prefs.getBoolean(KEY_SCHEDULED_ENABLED, d.scheduledAutoOffEnabled),
            scheduledHour = prefs.getInt(KEY_SCHEDULED_HOUR, d.scheduledHour),
            scheduledMinute = prefs.getInt(KEY_SCHEDULED_MINUTE, d.scheduledMinute),
            scheduledDaysMask = prefs.getInt(KEY_SCHEDULED_DAYS, d.scheduledDaysMask),
            warningSoundEnabled = prefs.getBoolean(KEY_WARNING_SOUND, d.warningSoundEnabled),
            warningVibrationEnabled = prefs.getBoolean(KEY_WARNING_VIBRATION, d.warningVibrationEnabled),
            pauseDuringMediaOrCall = prefs.getBoolean(KEY_PAUSE_MEDIA_CALL, d.pauseDuringMediaOrCall),
            detectTouchActivity = prefs.getBoolean(KEY_DETECT_TOUCH, d.detectTouchActivity)
        ).sanitized()
    }

    override fun getSettings(): AppSettings = _settingsFlow.value

    @Synchronized
    override fun updateSettings(settings: AppSettings) {
        prefs.edit {
            putBoolean(KEY_ENABLED, settings.isEnabled)
            putInt(KEY_IDLE_TIMEOUT_MINUTES, settings.idleTimeoutMinutes)
            putString(KEY_POWER_OFF_MODE, settings.powerOffMode.name)
            putInt(KEY_WARNING_COUNTDOWN_SECONDS, settings.warningCountdownSeconds)
            putBoolean(KEY_PAUSE_WHILE_CHARGING, settings.pauseWhileCharging)
            putBoolean(KEY_RESET_ON_MOVEMENT, settings.resetOnMovement)
            putBoolean(KEY_START_ON_BOOT, settings.startOnBoot)
            putString(KEY_INACTIVITY_MODE, settings.inactivityMode.name)
            putBoolean(KEY_LOW_BATTERY_ENABLED, settings.lowBatteryAutoOffEnabled)
            putInt(KEY_LOW_BATTERY_THRESHOLD, settings.lowBatteryThresholdPercent)
            putBoolean(KEY_SCHEDULED_ENABLED, settings.scheduledAutoOffEnabled)
            putInt(KEY_SCHEDULED_HOUR, settings.scheduledHour)
            putInt(KEY_SCHEDULED_MINUTE, settings.scheduledMinute)
            putInt(KEY_SCHEDULED_DAYS, settings.scheduledDaysMask)
            putBoolean(KEY_WARNING_SOUND, settings.warningSoundEnabled)
            putBoolean(KEY_WARNING_VIBRATION, settings.warningVibrationEnabled)
            putBoolean(KEY_PAUSE_MEDIA_CALL, settings.pauseDuringMediaOrCall)
            putBoolean(KEY_DETECT_TOUCH, settings.detectTouchActivity)
        }
        _settingsFlow.value = settings
    }

    companion object {
        private const val PREFS_NAME = "auto_power_off_preferences"
        private const val KEY_ENABLED = "key_enabled"
        private const val KEY_IDLE_TIMEOUT_MINUTES = "key_idle_timeout_minutes"
        private const val KEY_POWER_OFF_MODE = "key_power_off_mode"
        private const val KEY_WARNING_COUNTDOWN_SECONDS = "key_warning_countdown_seconds"
        private const val KEY_PAUSE_WHILE_CHARGING = "key_pause_while_charging"
        private const val KEY_RESET_ON_MOVEMENT = "key_reset_on_movement"
        private const val KEY_START_ON_BOOT = "key_start_on_boot"
        private const val KEY_INACTIVITY_MODE = "key_inactivity_mode"
        private const val KEY_LOW_BATTERY_ENABLED = "key_low_battery_enabled"
        private const val KEY_LOW_BATTERY_THRESHOLD = "key_low_battery_threshold"
        private const val KEY_SCHEDULED_ENABLED = "key_scheduled_enabled"
        private const val KEY_SCHEDULED_HOUR = "key_scheduled_hour"
        private const val KEY_SCHEDULED_MINUTE = "key_scheduled_minute"
        private const val KEY_SCHEDULED_DAYS = "key_scheduled_days"
        private const val KEY_WARNING_SOUND = "key_warning_sound"
        private const val KEY_WARNING_VIBRATION = "key_warning_vibration"
        private const val KEY_PAUSE_MEDIA_CALL = "key_pause_media_call"
        private const val KEY_DETECT_TOUCH = "key_detect_touch"

        @Volatile
        private var INSTANCE: DefaultSettingsRepository? = null

        fun getInstance(context: Context): DefaultSettingsRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: DefaultSettingsRepository(context).also { INSTANCE = it }
            }
        }
    }
}
