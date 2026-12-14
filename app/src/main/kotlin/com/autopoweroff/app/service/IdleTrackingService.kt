package com.autopoweroff.app.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.autopoweroff.app.MainActivity
import com.autopoweroff.app.R
import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.DefaultSettingsRepository
import com.autopoweroff.app.data.EventLog
import com.autopoweroff.app.data.EventType
import com.autopoweroff.app.domain.Scheduling
import com.autopoweroff.app.domain.Scheduling.IdleState
import com.autopoweroff.app.receiver.AlarmReceiver
import com.autopoweroff.app.receiver.ServiceActionReceiver
import com.autopoweroff.app.util.MotionDetector
import com.autopoweroff.app.util.PowerActionManager
import java.lang.ref.WeakReference
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What started a warning countdown. */
enum class TriggerSource(val label: String) {
    IDLE("Inactivity timeout"),
    BEDTIME("Bedtime schedule"),
    LOW_BATTERY("Low battery protection")
}

data class IdleServiceState(
    val isRunning: Boolean = false,
    val idleState: IdleState = IdleState.DISABLED,
    val isScreenOff: Boolean = false,
    val isCharging: Boolean = false,
    val batteryPercent: Int = -1,
    val elapsedIdleSeconds: Long = 0L,
    val remainingSeconds: Long = 0L,
    val isWarningActive: Boolean = false,
    val warningSource: TriggerSource? = null,
    val warningRemainingSeconds: Int = 0,
    val nextBedtimeMillis: Long? = null,
    val lastEventDescription: String = ""
)

class IdleTrackingService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null
    private var actionJob: Job? = null

    private lateinit var settingsRepository: DefaultSettingsRepository
    private lateinit var eventLog: EventLog
    private lateinit var notificationManager: NotificationManager
    private lateinit var alarmManager: AlarmManager
    private lateinit var powerManager: PowerManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var motionDetector: MotionDetector? = null

    private var isScreenOff = false
    private var isCharging = false
    private var batteryPercent = -1

    private var lastActivityRealtime: Long = SystemClock.elapsedRealtime()
    /** Set after an action ran; the idle timer stays parked until the user really comes back. */
    private var awaitingActivity = false
    private var lowBatteryLatched = false
    private var lowBatterySnoozeUntil = 0L

    private var warningSource: TriggerSource? = null
    private var warningDeadlineRealtime = 0L
    private var warningPostedRealtime = 0L
    private var nextBedtimeMillis: Long? = null
    private var lastEvent = "Monitoring started"

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenOff = true
                    // Screen-off starts the countdown but is not "user came back".
                    if (warningSource == null) {
                        lastActivityRealtime = SystemClock.elapsedRealtime()
                    }
                    lastEvent = "Screen turned off"
                    reschedule()
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenOff = false
                    // The power-off action may wake the screen itself.
                    if (actionJob?.isActive == true) {
                        publishState()
                        return
                    }
                    // A heads-up warning can light the screen by itself; ignore that wake-up.
                    val sinceWarning = SystemClock.elapsedRealtime() - warningPostedRealtime
                    if (warningSource != null && sinceWarning < WARNING_WAKE_GRACE_MS) {
                        publishState()
                        return
                    }
                    userActivity("Screen turned on")
                }
                Intent.ACTION_USER_PRESENT -> {
                    isScreenOff = false
                    userActivity("Device unlocked")
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    isCharging = true
                    onChargingChanged()
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isCharging = false
                    onChargingChanged()
                }
                Intent.ACTION_BATTERY_CHANGED -> readBattery(intent)
            }
        }
    }

    // region lifecycle

    override fun onCreate() {
        super.onCreate()
        settingsRepository = DefaultSettingsRepository.getInstance(applicationContext)
        eventLog = EventLog.getInstance(applicationContext)
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        alarmManager = getSystemService(ALARM_SERVICE) as AlarmManager
        powerManager = getSystemService(POWER_SERVICE) as PowerManager

        createNotificationChannels()
        isScreenOff = !powerManager.isInteractive
        registerReceivers()

        motionDetector = MotionDetector(this) { userActivity("Movement detected") }
        activeInstance = WeakReference(this)

        // React to settings edits made anywhere (UI, tile).
        serviceScope.launch {
            settingsRepository.settingsFlow
                .drop(1)
                .distinctUntilChanged()
                .collect { onSettingsChanged(it) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.i(TAG, "onStartCommand action=$action")

        // Always promote first: every start goes through startForegroundService().
        if (!ensureForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        val settings = settingsRepository.getSettings()
        if (action == ACTION_STOP || !settings.isEnabled) {
            shutdownService()
            return START_NOT_STICKY
        }

        when (action) {
            ACTION_CANCEL_COUNTDOWN -> cancelCountdown(snoozeMinutes = 0)
            ACTION_SNOOZE -> cancelCountdown(snoozeMinutes = SNOOZE_MINUTES)
            ACTION_RESET_TIMER -> userActivity("Settings changed")
            ACTION_ALARM_WARNING -> onIdleWarningAlarm()
            ACTION_ALARM_TRIGGER -> onDeadlineAlarm()
            ACTION_ALARM_SCHEDULED -> onBedtimeAlarm()
            else -> {
                lastEvent = "Monitoring started"
                userActivity("Monitoring started", logIt = false)
            }
        }
        updateMotionDetector(settings)
        scheduleBedtime(settings)
        startTicker()
        return START_STICKY
    }

    override fun onDestroy() {
        tickerJob?.cancel()
        serviceScope.cancel()
        cancelIdleAlarms()
        cancelAlarm(REQ_CODE_BEDTIME, AlarmReceiver.ACTION_ALARM_SCHEDULED)
        motionDetector?.stop()
        releaseWakeLock()
        runCatching { unregisterReceiver(systemReceiver) }
        notificationManager.cancel(NOTIFICATION_ID_WARNING)
        if (activeInstance?.get() === this) activeInstance = null
        _serviceState.value = IdleServiceState()
        _serviceRunningState.value = false
        AutoPowerOffTileService.requestRefresh(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun shutdownService() {
        cancelWarningUi()
        cancelIdleAlarms()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureForeground(): Boolean = try {
        val notification = buildMonitoringNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID_TRACKING, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID_TRACKING, notification)
        }
        _serviceRunningState.value = true
        true
    } catch (t: Throwable) {
        Log.e(TAG, "Could not enter foreground", t)
        false
    }

    private fun registerReceivers() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        // Sticky battery intent is delivered immediately on registration.
        ContextCompat.registerReceiver(this, systemReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    // endregion

    // region activity & idle timer

    private fun settings(): AppSettings = settingsRepository.getSettings()

    private fun currentIdleState(settings: AppSettings = settings()): IdleState =
        Scheduling.idleState(settings, isScreenOff, isCharging, awaitingActivity)

    /** The user did something: restart the idle countdown from now. */
    private fun userActivity(reason: String, logIt: Boolean = false) {
        lastActivityRealtime = maxOf(SystemClock.elapsedRealtime(), lastActivityRealtime)
        awaitingActivity = false
        if (warningSource == TriggerSource.IDLE) {
            cancelWarningUi()
            eventLog.add(EventType.CANCELLED, "Countdown cancelled: $reason")
        }
        lastEvent = reason
        if (logIt) eventLog.add(EventType.INFO, reason)
        reschedule()
    }

    private fun onChargingChanged() {
        val settings = settings()
        if (isCharging && settings.pauseWhileCharging && warningSource != null) {
            eventLog.add(EventType.CANCELLED, "Countdown stopped: charger connected")
            cancelWarningUi()
        }
        if (isCharging) lowBatteryLatched = false
        userActivity(if (isCharging) "Charger connected" else "Charger disconnected")
    }

    private fun readBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level >= 0 && scale > 0) batteryPercent = level * 100 / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val charging = plugged || status == BatteryManager.BATTERY_STATUS_CHARGING
        if (charging != isCharging) {
            isCharging = charging
            onChargingChanged()
        }
        checkLowBattery()
        publishState()
    }

    private fun checkLowBattery() {
        val settings = settings()
        if (Scheduling.shouldReleaseLowBatteryLatch(settings, batteryPercent, isCharging)) {
            lowBatteryLatched = false
        }
        if (SystemClock.elapsedRealtime() < lowBatterySnoozeUntil) return
        if (warningSource != null) return
        if (Scheduling.shouldTriggerLowBattery(settings, batteryPercent, isCharging, lowBatteryLatched)) {
            lowBatteryLatched = true
            startWarning(TriggerSource.LOW_BATTERY, settings.warningCountdownSeconds * 1000L)
        }
    }

    /** Re-arms (or parks) the idle alarm for the current state. */
    private fun reschedule() {
        cancelAlarm(REQ_CODE_WARNING, AlarmReceiver.ACTION_ALARM_WARNING)
        val settings = settings()
        if (warningSource == null && currentIdleState(settings) == IdleState.ARMED) {
            setExactAlarm(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                lastActivityRealtime + settings.warningThresholdMillis,
                pendingAlarm(REQ_CODE_WARNING, AlarmReceiver.ACTION_ALARM_WARNING)
            )
        }
        updateMonitoringNotification()
        publishState()
    }

    private fun onSettingsChanged(settings: AppSettings) {
        if (!settings.isEnabled) {
            shutdownService()
            return
        }
        updateMotionDetector(settings)
        scheduleBedtime(settings)
        if (warningSource == TriggerSource.IDLE && currentIdleState(settings) != IdleState.ARMED) {
            cancelWarningUi()
        }
        reschedule()
    }

    private fun updateMotionDetector(settings: AppSettings) {
        if (settings.resetOnMovement) motionDetector?.start() else motionDetector?.stop()
    }

    private fun onIdleWarningAlarm() {
        val settings = settings()
        if (warningSource != null) return
        if (currentIdleState(settings) != IdleState.ARMED) {
            reschedule()
            return
        }
        val elapsed = SystemClock.elapsedRealtime() - lastActivityRealtime
        if (elapsed < settings.warningThresholdMillis - ALARM_SLACK_MS) {
            reschedule() // stale alarm; activity happened since it was set
            return
        }
        deferReason(settings)?.let { reason ->
            eventLog.add(EventType.POSTPONED, "Idle action postponed: $reason")
            userActivity("Postponed: $reason")
            return
        }
        val remaining = (lastActivityRealtime + settings.totalIdleTimeoutMillis) - SystemClock.elapsedRealtime()
        startWarning(TriggerSource.IDLE, remaining.coerceAtLeast(MIN_WARNING_MS))
    }

    private fun onBedtimeAlarm() {
        val settings = settings()
        nextBedtimeMillis = null
        scheduleBedtime(settings)
        if (!settings.scheduledAutoOffEnabled) return
        if (isCharging && settings.pauseWhileCharging) {
            eventLog.add(EventType.POSTPONED, "Bedtime skipped: phone is charging")
            return
        }
        if (warningSource != null) return
        startWarning(TriggerSource.BEDTIME, settings.warningCountdownSeconds * 1000L)
    }

    private fun deferReason(settings: AppSettings): String? {
        if (!settings.pauseDuringMediaOrCall) return null
        val audio = getSystemService(AUDIO_SERVICE) as? AudioManager ?: return null
        return when {
            audio.mode == AudioManager.MODE_IN_CALL ||
                audio.mode == AudioManager.MODE_IN_COMMUNICATION ||
                audio.mode == AudioManager.MODE_RINGTONE -> "call in progress"
            audio.isMusicActive -> "media is playing"
            else -> null
        }
    }

    // endregion

    // region warning & action

    private fun startWarning(source: TriggerSource, durationMs: Long) {
        val settings = settings()
        val now = SystemClock.elapsedRealtime()
        warningSource = source
        warningDeadlineRealtime = now + durationMs
        warningPostedRealtime = now
        cancelAlarm(REQ_CODE_WARNING, AlarmReceiver.ACTION_ALARM_WARNING)
        setExactAlarm(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            warningDeadlineRealtime,
            pendingAlarm(REQ_CODE_TRIGGER, AlarmReceiver.ACTION_ALARM_TRIGGER)
        )
        acquireWakeLock(durationMs + 15_000L)
        lastEvent = "${source.label}: countdown started"
        eventLog.add(EventType.WARNING, "${source.label}: ${settings.powerOffMode.title} in ${durationMs / 1000}s")
        showWarningNotification()
        playAlertFeedback(settings)
        startTicker()
        publishState()
    }

    private fun onDeadlineAlarm() {
        if (warningSource == null) return
        if (SystemClock.elapsedRealtime() >= warningDeadlineRealtime - ALARM_SLACK_MS) {
            executePowerAction()
        }
    }

    private fun cancelCountdown(snoozeMinutes: Int) {
        val source = warningSource
        cancelWarningUi()
        if (source != null) {
            val text = if (snoozeMinutes > 0) "Snoozed for $snoozeMinutes min" else "Cancelled by you"
            eventLog.add(EventType.CANCELLED, "${source.label}: $text")
        }
        val snoozeMs = snoozeMinutes * 60_000L
        when (source) {
            TriggerSource.BEDTIME -> if (snoozeMs > 0) {
                setExactAlarm(
                    AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + snoozeMs,
                    pendingAlarm(REQ_CODE_BEDTIME, AlarmReceiver.ACTION_ALARM_SCHEDULED)
                )
                nextBedtimeMillis = System.currentTimeMillis() + snoozeMs
            }
            TriggerSource.LOW_BATTERY -> {
                lowBatterySnoozeUntil = SystemClock.elapsedRealtime() + if (snoozeMs > 0) snoozeMs else 30 * 60_000L
                lowBatteryLatched = false
            }
            else -> Unit
        }
        lastActivityRealtime = SystemClock.elapsedRealtime() + if (source == TriggerSource.IDLE) snoozeMs else 0L
        awaitingActivity = false
        lastEvent = if (snoozeMs > 0) "Snoozed" else "Countdown cancelled"
        reschedule()
    }

    private fun cancelWarningUi() {
        warningSource = null
        warningDeadlineRealtime = 0L
        cancelAlarm(REQ_CODE_TRIGGER, AlarmReceiver.ACTION_ALARM_TRIGGER)
        notificationManager.cancel(NOTIFICATION_ID_WARNING)
        releaseWakeLock()
    }

    private fun executePowerAction() {
        val source = warningSource ?: TriggerSource.IDLE
        val settings = settings()
        cancelWarningUi()
        awaitingActivity = true
        lastEvent = "${source.label}: ${settings.powerOffMode.title}"
        acquireWakeLock(20_000L)
        publishState()
        actionJob?.cancel()
        actionJob = serviceScope.launch {
            val result = runCatching { PowerActionManager.executePowerAction(applicationContext, settings.powerOffMode) }
                .getOrElse { PowerActionManager.ExecutionResult.Failure(it.message ?: "Unexpected error") }
            when (result) {
                is PowerActionManager.ExecutionResult.Success ->
                    eventLog.add(EventType.ACTION, "${source.label}: ${result.detail}")
                is PowerActionManager.ExecutionResult.Failure -> {
                    eventLog.add(EventType.FAILED, "${source.label}: ${result.reason}")
                    showFailureNotification(result.reason)
                }
            }
            releaseWakeLock()
            reschedule()
        }
    }

    // endregion

    // region alarms

    private fun pendingAlarm(requestCode: Int, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            this,
            requestCode,
            Intent(this, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun cancelAlarm(requestCode: Int, action: String) {
        val pi = PendingIntent.getBroadcast(
            this,
            requestCode,
            Intent(this, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        ) ?: return
        alarmManager.cancel(pi)
        pi.cancel()
    }

    private fun cancelIdleAlarms() {
        cancelAlarm(REQ_CODE_WARNING, AlarmReceiver.ACTION_ALARM_WARNING)
        cancelAlarm(REQ_CODE_TRIGGER, AlarmReceiver.ACTION_ALARM_TRIGGER)
    }

    /** Exact, Doze-proof alarm; falls back to an inexact one if exact alarms are not permitted. */
    private fun setExactAlarm(type: Int, triggerAt: Long, pi: PendingIntent) {
        try {
            val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(type, triggerAt, pi)
            } else {
                alarmManager.setAndAllowWhileIdle(type, triggerAt, pi)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to schedule alarm", t)
            runCatching { alarmManager.setAndAllowWhileIdle(type, triggerAt, pi) }
        }
    }

    private fun scheduleBedtime(settings: AppSettings) {
        if (!settings.isEnabled || !settings.scheduledAutoOffEnabled) {
            cancelAlarm(REQ_CODE_BEDTIME, AlarmReceiver.ACTION_ALARM_SCHEDULED)
            nextBedtimeMillis = null
            return
        }
        val next = Scheduling.nextBedtimeMillis(
            System.currentTimeMillis(),
            settings.scheduledHour,
            settings.scheduledMinute,
            settings.scheduledDaysMask
        )
        // Keep an active snooze if it is sooner than the regular schedule.
        val current = nextBedtimeMillis
        if (current != null && current > System.currentTimeMillis() && (next == null || current < next) &&
            current - System.currentTimeMillis() <= SNOOZE_MINUTES * 60_000L
        ) return
        nextBedtimeMillis = next
        if (next == null) {
            cancelAlarm(REQ_CODE_BEDTIME, AlarmReceiver.ACTION_ALARM_SCHEDULED)
        } else {
            setExactAlarm(AlarmManager.RTC_WAKEUP, next, pendingAlarm(REQ_CODE_BEDTIME, AlarmReceiver.ACTION_ALARM_SCHEDULED))
        }
    }

    // endregion

    // region state & ticker

    private fun startTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = serviceScope.launch {
            while (isActive) {
                if (warningSource != null) {
                    if (SystemClock.elapsedRealtime() >= warningDeadlineRealtime) {
                        executePowerAction()
                    } else {
                        showWarningNotification()
                    }
                }
                publishState()
                delay(1000L)
            }
        }
    }

    private fun publishState() {
        val settings = settings()
        val idleState = currentIdleState(settings)
        val now = SystemClock.elapsedRealtime()
        val elapsed = (now - lastActivityRealtime).coerceAtLeast(0L)
        val remainingMs = when {
            warningSource != null -> warningDeadlineRealtime - now
            idleState == IdleState.ARMED -> lastActivityRealtime + settings.totalIdleTimeoutMillis - now
            else -> settings.totalIdleTimeoutMillis
        }
        _serviceState.value = IdleServiceState(
            isRunning = true,
            idleState = idleState,
            isScreenOff = isScreenOff,
            isCharging = isCharging,
            batteryPercent = batteryPercent,
            elapsedIdleSeconds = if (idleState == IdleState.ARMED) elapsed / 1000L else 0L,
            remainingSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L,
            isWarningActive = warningSource != null,
            warningSource = warningSource,
            warningRemainingSeconds = (((warningDeadlineRealtime - now).coerceAtLeast(0L) + 999L) / 1000L).toInt(),
            nextBedtimeMillis = nextBedtimeMillis,
            lastEventDescription = lastEvent
        )
    }

    // endregion

    // region notifications

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val tracking = NotificationChannel(
            CHANNEL_ID_TRACKING,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        val warning = NotificationChannel(
            CHANNEL_ID_WARNING,
            getString(R.string.warning_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.warning_channel_desc)
            // Sound and vibration are played by the app so the in-app toggles control them.
            setSound(null, null)
            enableVibration(false)
        }
        val alerts = NotificationChannel(
            CHANNEL_ID_ALERTS,
            getString(R.string.alerts_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = getString(R.string.alerts_channel_desc) }
        notificationManager.createNotificationChannels(listOf(tracking, warning, alerts))
        // Old channel had baked-in sound; remove it so users don't see a duplicate.
        notificationManager.deleteNotificationChannel(LEGACY_WARNING_CHANNEL)
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun actionIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getBroadcast(
        this,
        requestCode,
        Intent(this, ServiceActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun monitoringText(settings: AppSettings): String = when (currentIdleState(settings)) {
        IdleState.DISABLED -> getString(R.string.service_running_idle)
        IdleState.CHARGING_PAUSED -> getString(R.string.service_paused_charging)
        IdleState.WAITING_FOR_ACTIVITY -> "Action done. Waiting for you to use the phone again"
        IdleState.WAITING_FOR_SCREEN_OFF -> "Countdown starts when the screen turns off"
        IdleState.ARMED -> "${settings.powerOffMode.title} after ${Scheduling.formatMinutesLabel(settings.idleTimeoutMinutes)} idle"
    }

    private fun buildMonitoringNotification(): Notification {
        val settings = settings()
        val builder = NotificationCompat.Builder(this, CHANNEL_ID_TRACKING)
            .setSmallIcon(R.drawable.ic_stat_power)
            .setContentTitle(getString(R.string.service_running_title))
            .setContentText(monitoringText(settings))
            .setContentIntent(openAppIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.action_turn_off_monitoring), actionIntent(ACTION_DISABLE, 11))
        nextBedtimeMillis?.let {
            builder.setSubText("Bedtime " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)))
        }
        return builder.build()
    }

    private fun updateMonitoringNotification() {
        if (!_serviceRunningState.value) return
        runCatching { notificationManager.notify(NOTIFICATION_ID_TRACKING, buildMonitoringNotification()) }
    }

    private fun showWarningNotification() {
        val source = warningSource ?: return
        val settings = settings()
        val seconds = ((warningDeadlineRealtime - SystemClock.elapsedRealtime()).coerceAtLeast(0L) + 999L) / 1000L
        val title = when (source) {
            TriggerSource.IDLE -> getString(R.string.warning_notification_title)
            TriggerSource.BEDTIME -> getString(R.string.warning_title_bedtime)
            TriggerSource.LOW_BATTERY -> getString(R.string.warning_title_battery)
        }
        val text = "${settings.powerOffMode.title} in $seconds s. Tap Cancel to keep using the phone."
        val notification = NotificationCompat.Builder(this, CHANNEL_ID_WARNING)
            .setSmallIcon(R.drawable.ic_stat_power)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setAutoCancel(false)
            .setProgress(settings.warningCountdownSeconds.coerceAtLeast(1), seconds.toInt().coerceAtMost(settings.warningCountdownSeconds), false)
            .setContentIntent(openAppIntent())
            .addAction(0, getString(R.string.cancel_auto_off), actionIntent(ACTION_CANCEL_COUNTDOWN, 1))
            .addAction(0, getString(R.string.snooze_minutes, SNOOZE_MINUTES), actionIntent(ACTION_SNOOZE, 2))
            .build()
        runCatching { notificationManager.notify(NOTIFICATION_ID_WARNING, notification) }
    }

    private fun showFailureNotification(reason: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID_ALERTS)
            .setSmallIcon(R.drawable.ic_stat_power)
            .setContentTitle(getString(R.string.action_failed_title))
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setContentIntent(openAppIntent())
            .setAutoCancel(true)
            .build()
        runCatching { notificationManager.notify(NOTIFICATION_ID_FAILURE, notification) }
    }

    private fun playAlertFeedback(settings: AppSettings) {
        try {
            if (settings.warningVibrationEnabled) {
                val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(VIBRATOR_SERVICE) as? Vibrator
                }
                vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
            }
            if (settings.warningSoundEnabled) {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                RingtoneManager.getRingtone(applicationContext, uri)?.apply {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    play()
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error triggering alert feedback", t)
        }
    }

    // endregion

    // region wake lock

    private fun acquireWakeLock(timeoutMs: Long) {
        try {
            val lock = wakeLock ?: powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AutoPowerOff:Countdown")
                .apply { setReferenceCounted(false) }
                .also { wakeLock = it }
            lock.acquire(timeoutMs)
        } catch (t: Throwable) {
            Log.w(TAG, "Error acquiring wake lock", t)
        }
    }

    private fun releaseWakeLock() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
    }

    // endregion

    companion object {
        private const val TAG = "IdleTrackingService"
        private const val CHANNEL_ID_TRACKING = "idle_tracking_channel"
        private const val CHANNEL_ID_WARNING = "warning_countdown"
        private const val LEGACY_WARNING_CHANNEL = "warning_channel"
        private const val CHANNEL_ID_ALERTS = "action_alerts"
        private const val NOTIFICATION_ID_TRACKING = 1001
        private const val NOTIFICATION_ID_WARNING = 1002
        private const val NOTIFICATION_ID_FAILURE = 1003

        private const val REQ_CODE_WARNING = 2001
        private const val REQ_CODE_TRIGGER = 2002
        private const val REQ_CODE_BEDTIME = 2003

        private const val ALARM_SLACK_MS = 1_500L
        private const val MIN_WARNING_MS = 5_000L
        private const val WARNING_WAKE_GRACE_MS = 4_000L
        const val SNOOZE_MINUTES = 15

        const val ACTION_START = "com.autopoweroff.app.action.START"
        const val ACTION_STOP = "com.autopoweroff.app.action.STOP"
        const val ACTION_DISABLE = "com.autopoweroff.app.action.DISABLE"
        const val ACTION_RESET_TIMER = "com.autopoweroff.app.action.RESET_TIMER"
        const val ACTION_CANCEL_COUNTDOWN = "com.autopoweroff.app.action.CANCEL_COUNTDOWN"
        const val ACTION_SNOOZE = "com.autopoweroff.app.action.SNOOZE"

        const val ACTION_ALARM_WARNING = AlarmReceiver.ACTION_ALARM_WARNING
        const val ACTION_ALARM_TRIGGER = AlarmReceiver.ACTION_ALARM_TRIGGER
        const val ACTION_ALARM_SCHEDULED = AlarmReceiver.ACTION_ALARM_SCHEDULED

        private val _serviceState = MutableStateFlow(IdleServiceState())
        val serviceState: StateFlow<IdleServiceState> = _serviceState.asStateFlow()

        private val _serviceRunningState = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _serviceRunningState.asStateFlow()

        @Volatile
        private var activeInstance: WeakReference<IdleTrackingService>? = null
        private val mainHandler by lazy { Handler(Looper.getMainLooper()) }

        /** Called by the accessibility service on taps, scrolls and typing. */
        fun onUserInteraction() {
            val service = activeInstance?.get() ?: return
            mainHandler.post {
                val settings = service.settings()
                if (settings.detectTouchActivity && !service.isScreenOff) {
                    service.userActivity("Touch activity")
                }
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, IdleTrackingService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (t: Throwable) {
                Log.e(TAG, "Unable to start monitoring service", t)
            }
        }

        fun stop(context: Context) {
            if (!_serviceRunningState.value) return
            send(context, ACTION_STOP)
        }

        fun resetTimer(context: Context) = send(context, ACTION_RESET_TIMER)

        /** Delivers an action to the running service; no-op if it is not running. */
        fun send(context: Context, action: String) {
            if (!_serviceRunningState.value && action != ACTION_ALARM_WARNING &&
                action != ACTION_ALARM_TRIGGER && action != ACTION_ALARM_SCHEDULED
            ) return
            val intent = Intent(context, IdleTrackingService::class.java).setAction(action)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (t: Throwable) {
                Log.e(TAG, "Unable to deliver $action", t)
            }
        }
    }
}
