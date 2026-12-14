package com.autopoweroff.app.ui.main

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.DefaultSettingsRepository
import com.autopoweroff.app.data.EventLog
import com.autopoweroff.app.data.EventType
import com.autopoweroff.app.data.InactivityMode
import com.autopoweroff.app.data.LogEvent
import com.autopoweroff.app.data.PowerOffMode
import com.autopoweroff.app.data.SettingsRepository
import com.autopoweroff.app.service.AutoPowerOffAccessibilityService
import com.autopoweroff.app.service.AutoPowerOffTileService
import com.autopoweroff.app.service.IdleServiceState
import com.autopoweroff.app.service.IdleTrackingService
import com.autopoweroff.app.util.PowerActionManager
import com.autopoweroff.app.util.RootExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UiMessage {
    val message: String

    data class Info(override val message: String) : UiMessage
    data class Error(override val message: String) : UiMessage
    data class Success(override val message: String) : UiMessage
}

/** Snapshot of everything the app needs from the system to work. */
data class PermissionState(
    val accessibility: Boolean = false,
    val accessibilityConnected: Boolean = false,
    val notifications: Boolean = true,
    val batteryUnrestricted: Boolean = false,
    val exactAlarms: Boolean = true,
    val rootAvailable: Boolean = false
)

interface PermissionHelper {
    fun isAccessibilityGranted(): Boolean
    fun isIgnoringBatteryOptimizations(): Boolean
    suspend fun isRootAvailable(): Boolean
    fun isAccessibilityConnected(): Boolean = isAccessibilityGranted()
    fun areNotificationsEnabled(): Boolean = true
    fun canScheduleExactAlarms(): Boolean = true
    fun accessibilityChanges(): Flow<Boolean> = emptyFlow()
}

class DefaultPermissionHelper(private val context: Context) : PermissionHelper {
    override fun isAccessibilityGranted(): Boolean =
        runCatching { AutoPowerOffAccessibilityService.isAccessibilitySettingsEnabled(context) }.getOrDefault(false)

    override fun isAccessibilityConnected(): Boolean = AutoPowerOffAccessibilityService.isConnected

    override fun accessibilityChanges(): Flow<Boolean> = AutoPowerOffAccessibilityService.connectedFlow.drop(1)

    override fun isIgnoringBatteryOptimizations(): Boolean = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
    }.getOrDefault(false)

    override suspend fun isRootAvailable(): Boolean = runCatching { RootExecutor.isRootAvailable() }.getOrDefault(false)

    override fun areNotificationsEnabled(): Boolean =
        runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)

    override fun canScheduleExactAlarms(): Boolean = runCatching {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
    }.getOrDefault(true)
}

class MainScreenViewModel @JvmOverloads constructor(
    application: Application,
    private val settingsRepository: SettingsRepository = DefaultSettingsRepository.getInstance(application),
    private val permissionHelper: PermissionHelper = DefaultPermissionHelper(application),
    private val eventLog: EventLog? = EventLog.getInstance(application)
) : AndroidViewModel(application) {

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow
    val serviceState: StateFlow<IdleServiceState> = IdleTrackingService.serviceState
    val events: StateFlow<List<LogEvent>> = eventLog?.events ?: MutableStateFlow(emptyList())

    private val _permissions = MutableStateFlow(PermissionState())
    val permissions: StateFlow<PermissionState> = _permissions.asStateFlow()

    private val _rootStatus = MutableStateFlow<RootExecutor.RootStatus>(RootExecutor.RootStatus.Unknown)
    val rootStatus: StateFlow<RootExecutor.RootStatus> = _rootStatus.asStateFlow()

    private val _uiEvents = MutableSharedFlow<UiMessage>(extraBufferCapacity = 4)
    val uiEvents: SharedFlow<UiMessage> = _uiEvents.asSharedFlow()

    init {
        refreshPermissionStatuses()
        viewModelScope.launch {
            permissionHelper.accessibilityChanges().collect { refreshPermissionStatuses() }
        }
    }

    /** Re-reads system grants. Never shows a Superuser prompt. */
    fun refreshPermissionStatuses() {
        _permissions.value = _permissions.value.copy(
            accessibility = permissionHelper.isAccessibilityGranted(),
            accessibilityConnected = permissionHelper.isAccessibilityConnected(),
            notifications = permissionHelper.areNotificationsEnabled(),
            batteryUnrestricted = permissionHelper.isIgnoringBatteryOptimizations(),
            exactAlarms = permissionHelper.canScheduleExactAlarms()
        )
        viewModelScope.launch(Dispatchers.IO) {
            val hasRoot = permissionHelper.isRootAvailable()
            _permissions.value = _permissions.value.copy(rootAvailable = hasRoot)
            if (!hasRoot) _rootStatus.value = RootExecutor.RootStatus.NotAvailable
        }
    }

    fun verifyRootPermission() {
        viewModelScope.launch(Dispatchers.IO) {
            val result = RootExecutor.requestRootAccess()
            _rootStatus.value = result
            when (result) {
                is RootExecutor.RootStatus.Granted -> {
                    _permissions.value = _permissions.value.copy(rootAvailable = true)
                    _uiEvents.emit(UiMessage.Success("Superuser access granted"))
                }
                is RootExecutor.RootStatus.Denied -> _uiEvents.emit(UiMessage.Error("Root denied: ${result.message}"))
                RootExecutor.RootStatus.NotAvailable -> _uiEvents.emit(UiMessage.Info("No su binary found on this device"))
                RootExecutor.RootStatus.Unknown -> Unit
            }
        }
    }

    /** Problems that stop the selected action from working, most important first. */
    fun blockingIssues(settings: AppSettings, perms: PermissionState, root: RootExecutor.RootStatus): List<String> =
        buildList {
            if (settings.powerOffMode.needsAccessibility && !perms.accessibility) {
                add("Turn on the AutoPowerOff Assistant accessibility service, or the phone cannot be locked or powered off.")
            }
            if (settings.powerOffMode.needsRoot && root !is RootExecutor.RootStatus.Granted) {
                add("Root shutdown needs a Superuser grant. Tap Verify root.")
            }
            if (!perms.notifications) add("Allow notifications so you see the countdown and can cancel it.")
        }

    fun toggleService(enabled: Boolean) {
        val context = getApplication<Application>()
        settingsRepository.setEnabled(enabled)
        eventLog?.add(EventType.INFO, if (enabled) "Monitoring turned on" else "Monitoring turned off")
        try {
            if (enabled) IdleTrackingService.start(context) else IdleTrackingService.stop(context)
        } catch (_: Throwable) {
            // Unit tests run without a real Context.
        }
        runCatching { AutoPowerOffTileService.requestRefresh(context) }
    }

    fun setIdleTimeoutMinutes(minutes: Int) = settingsRepository.setIdleTimeoutMinutes(minutes)
    fun setPowerOffMode(mode: PowerOffMode) {
        settingsRepository.setPowerOffMode(mode)
        if (mode == PowerOffMode.ROOT_SHUTDOWN && _rootStatus.value !is RootExecutor.RootStatus.Granted) {
            verifyRootPermission()
        }
    }
    fun setWarningCountdownSeconds(seconds: Int) = settingsRepository.setWarningCountdownSeconds(seconds)
    fun setPauseWhileCharging(pause: Boolean) = settingsRepository.setPauseWhileCharging(pause)
    fun setResetOnMovement(reset: Boolean) = settingsRepository.setResetOnMovement(reset)
    fun setStartOnBoot(start: Boolean) = settingsRepository.setStartOnBoot(start)
    fun setInactivityMode(mode: InactivityMode) = settingsRepository.setInactivityMode(mode)
    fun setLowBatteryAutoOffEnabled(enabled: Boolean) = settingsRepository.setLowBatteryAutoOffEnabled(enabled)
    fun setLowBatteryThresholdPercent(percent: Int) = settingsRepository.setLowBatteryThresholdPercent(percent)
    fun setScheduledAutoOffEnabled(enabled: Boolean) = settingsRepository.setScheduledAutoOffEnabled(enabled)
    fun setScheduledTime(hour: Int, minute: Int) = settingsRepository.setScheduledTime(hour, minute)
    fun toggleScheduledDay(bit: Int) =
        settingsRepository.setScheduledDaysMask(settings.value.scheduledDaysMask xor bit)
    fun setWarningSoundEnabled(enabled: Boolean) = settingsRepository.setWarningSoundEnabled(enabled)
    fun setWarningVibrationEnabled(enabled: Boolean) = settingsRepository.setWarningVibrationEnabled(enabled)
    fun setPauseDuringMediaOrCall(enabled: Boolean) = settingsRepository.setPauseDuringMediaOrCall(enabled)
    fun setDetectTouchActivity(enabled: Boolean) = settingsRepository.setDetectTouchActivity(enabled)

    fun cancelCountdown() =
        IdleTrackingService.send(getApplication(), IdleTrackingService.ACTION_CANCEL_COUNTDOWN)

    fun clearHistory() {
        eventLog?.clear()
    }

    fun testPowerActionNow() {
        val context = getApplication<Application>()
        val mode = settings.value.powerOffMode
        viewModelScope.launch {
            when (val result = PowerActionManager.executePowerAction(context, mode)) {
                is PowerActionManager.ExecutionResult.Success -> {
                    eventLog?.add(EventType.ACTION, "Manual test: ${result.detail}")
                    _uiEvents.emit(UiMessage.Success("Test ran: ${result.detail}"))
                }
                is PowerActionManager.ExecutionResult.Failure -> {
                    eventLog?.add(EventType.FAILED, "Manual test: ${result.reason}")
                    _uiEvents.emit(UiMessage.Error(result.reason))
                }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                MainScreenViewModel(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY] as Application)
            }
        }
    }
}
