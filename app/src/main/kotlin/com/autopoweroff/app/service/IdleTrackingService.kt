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
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.autopoweroff.app.MainActivity
import com.autopoweroff.app.R
import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.DefaultSettingsRepository
import com.autopoweroff.app.data.InactivityMode
import com.autopoweroff.app.receiver.AlarmReceiver
import com.autopoweroff.app.receiver.ServiceActionReceiver
import com.autopoweroff.app.util.MotionDetector
import com.autopoweroff.app.util.PowerActionManager
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class IdleServiceState(
    val isRunning: Boolean = false,
    val isScreenOff: Boolean = false,
    val isCharging: Boolean = false,
    val batteryPercent: Int = 100,
    val elapsedIdleSeconds: Long = 0L,
    val remainingSeconds: Long = 0L,
    val isWarningActive: Boolean = false,
    val warningRemainingSeconds: Int = 0,
    val lastEventDescription: String = "Monitoring"
)

class IdleTrackingService : Service() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var uiUpdateJob: Job? = null

    private lateinit var settingsRepository: DefaultSettingsRepository
    private lateinit var notificationManager: NotificationManager
    private lateinit var alarmManager: AlarmManager
    private lateinit var powerManager: PowerManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var motionDetector: MotionDetector? = null

    private var isScreenOff = false
    private var isCharging = false
    private var batteryPercent = 100

    private var lastActivityRealtime: Long = SystemClock.elapsedRealtime()
    private var isWarningCountdownActive = false
    private var warningSecondsRemaining = 0

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    Log.i(TAG, "ACTION_SCREEN_OFF received. Screen locked/turned off.")
                    isScreenOff = true
                    recordActivity(reason = "Screen turned off")
                }
                Intent.ACTION_SCREEN_ON -> {
                    Log.i(TAG, "ACTION_SCREEN_ON received. Screen awake.")
                    isScreenOff = false
                    recordActivity(reason = "Screen turned on")
                }
                Intent.ACTION_USER_PRESENT -> {
                    Log.i(TAG, "ACTION_USER_PRESENT received. Device unlocked by user.")
                    isScreenOff = false
                    recordActivity(reason = "Device unlocked")
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    Log.i(TAG, "ACTION_POWER_CONNECTED. Charger connected.")
                    isCharging = true
                    cancelWarning()
                    updateNotification()
                    publishState()
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    Log.i(TAG, "ACTION_POWER_DISCONNECTED. Charger removed.")
                    isCharging = false
                    recordActivity(reason = "Charger disconnected")
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    if (level >= 0 && scale > 0) {
                        batteryPercent = (level * 100) / scale
                    }
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_FULL

                    checkLowBatteryAutoOff()
                    publishState()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "IdleTrackingService onCreate")
        settingsRepository = DefaultSettingsRepository.getInstance(applicationContext)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager

        createNotificationChannels()
        registerSystemReceivers()
        initializeInitialState()

        motionDetector = MotionDetector(this) {
            if (settingsRepository.getSettings().resetOnMovement) {
                Log.d(TAG, "Device motion detected. Resetting inactivity timer.")
                recordActivity(reason = "Physical movement detected")
            }
        }
        if (settingsRepository.getSettings().resetOnMovement) {
            motionDetector?.start()
        }

        _serviceRunningState.value = true
        recordActivity(reason = "Service started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.i(TAG, "IdleTrackingService onStartCommand action: $action")

        when (action) {
            ACTION_STOP -> {
                cancelPendingAlarms()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_CANCEL_COUNTDOWN -> {
                Log.i(TAG, "User clicked Cancel Auto-Off button on notification.")
                recordActivity(reason = "User clicked Cancel Auto-Off")
            }
            ACTION_RESET_TIMER -> {
                recordActivity(reason = "Manual timer reset")
            }
            ACTION_TRIGGER_NOW -> {
                executePowerOff("Manual test trigger")
            }
            ACTION_ALARM_WARNING -> {
                Log.i(TAG, "Alarm fired: Warning countdown threshold reached.")
                acquireWakeLock(45_000L)
                startWarningCountdown()
            }
            ACTION_ALARM_TRIGGER -> {
                Log.i(TAG, "Alarm fired: Inactivity timeout reached!")
                executePowerOff("Inactivity timeout reached")
            }
            ACTION_ALARM_SCHEDULED -> {
                Log.i(TAG, "Alarm fired: Bedtime scheduled shutdown reached!")
                executePowerOff("Bedtime scheduled power-off")
            }
            else -> {
                // Initial start
                val notification = buildMonitoringNotification(getString(R.string.service_running_idle))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID_TRACKING,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(NOTIFICATION_ID_TRACKING, notification)
                }
                recordActivity(reason = "Monitoring started")
                startUiUpdateLoop()
            }
        }

        return START_STICKY
    }

    private fun initializeInitialState() {
        try {
            isScreenOff = powerManager.isInteractive == false

            val batteryStatus: Intent? = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

            val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) {
                batteryPercent = (level * 100) / scale
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error initializing initial state", t)
        }
    }

    private fun registerSystemReceivers() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        ContextCompat.registerReceiver(
            this,
            systemReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    /**
     * Resets the inactivity timestamp and schedules the exact hardware RTC wake alarm.
     */
    private fun recordActivity(reason: String) {
        lastActivityRealtime = SystemClock.elapsedRealtime()
        cancelWarning()
        releaseWakeLock()

        val settings = settingsRepository.getSettings()
        if (!settings.isEnabled) return

        scheduleNextAlarm(settings)
        updateNotification()
        publishState(event = reason)
    }

    /**
     * Schedules hardware RTC alarms using AlarmManager to wake up from deep sleep (Doze).
     */
    private fun scheduleNextAlarm(settings: AppSettings) {
        cancelPendingAlarms()

        // Check if paused due to charging
        if (isCharging && settings.pauseWhileCharging) {
            Log.d(TAG, "Charging and pauseWhileCharging=true. Not scheduling inactivity alarm.")
            return
        }

        // Check inactivity mode
        if (settings.inactivityMode == InactivityMode.SCREEN_OFF && !isScreenOff) {
            Log.d(TAG, "InactivityMode is SCREEN_OFF and screen is ON. Will arm alarm when screen turns off.")
            return
        }

        val totalTimeoutMillis = settings.totalIdleTimeoutMillis
        val warningThresholdMillis = settings.warningThresholdMillis

        val triggerAtWarning = lastActivityRealtime + warningThresholdMillis
        val triggerAtPowerOff = lastActivityRealtime + totalTimeoutMillis

        Log.i(
            TAG,
            "Scheduling exact wake alarm for warning at +${(warningThresholdMillis / 1000)}s and power-off at +${(totalTimeoutMillis / 1000)}s"
        )

        val warningIntent = Intent(this, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_WARNING
        }
        val warningPendingIntent = PendingIntent.getBroadcast(
            this,
            REQ_CODE_WARNING,
            warningIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        setExactAlarm(triggerAtWarning, warningPendingIntent)

        // Also schedule daily scheduled bedtime if enabled
        if (settings.scheduledAutoOffEnabled) {
            scheduleBedtimeAlarm(settings.scheduledHour, settings.scheduledMinute)
        }
    }

    private fun setExactAlarm(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtMillis,
                    pendingIntent
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to schedule exact alarm", t)
        }
    }

    private fun scheduleBedtimeAlarm(hour: Int, minute: Int) {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        val bedtimeIntent = Intent(this, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_SCHEDULED
        }
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            REQ_CODE_BEDTIME,
            bedtimeIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    calendar.timeInMillis,
                    pendingIntent
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed scheduling bedtime alarm", t)
        }
    }

    private fun cancelPendingAlarms() {
        val warningIntent = Intent(this, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_WARNING
        }
        val p1 = PendingIntent.getBroadcast(
            this,
            REQ_CODE_WARNING,
            warningIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        if (p1 != null) {
            alarmManager.cancel(p1)
            p1.cancel()
        }

        val triggerIntent = Intent(this, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_TRIGGER
        }
        val p2 = PendingIntent.getBroadcast(
            this,
            REQ_CODE_TRIGGER,
            triggerIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE
        )
        if (p2 != null) {
            alarmManager.cancel(p2)
            p2.cancel()
        }
    }

    private fun startWarningCountdown() {
        val settings = settingsRepository.getSettings()
        if (isCharging && settings.pauseWhileCharging) {
            Log.i(TAG, "Charging detected, skipping shutdown warning.")
            return
        }

        isWarningCountdownActive = true
        warningSecondsRemaining = settings.warningCountdownSeconds

        // Schedule final shutdown alarm
        val triggerAtPowerOff = lastActivityRealtime + settings.totalIdleTimeoutMillis
        val triggerIntent = Intent(this, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM_TRIGGER
        }
        val triggerPendingIntent = PendingIntent.getBroadcast(
            this,
            REQ_CODE_TRIGGER,
            triggerIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        setExactAlarm(triggerAtPowerOff, triggerPendingIntent)

        // Show alert notification
        showWarningNotification(warningSecondsRemaining, settings)
        playAlertFeedback(settings)
        publishState(event = "Warning countdown active")
    }

    private fun checkLowBatteryAutoOff() {
        val settings = settingsRepository.getSettings()
        if (!settings.isEnabled || !settings.lowBatteryAutoOffEnabled || isCharging) return

        if (batteryPercent <= settings.lowBatteryThresholdPercent) {
            Log.w(TAG, "Low battery condition ($batteryPercent% <= ${settings.lowBatteryThresholdPercent}%). Triggering auto-off.")
            executePowerOff("Critical low battery protection ($batteryPercent%)")
        }
    }

    private fun startUiUpdateLoop() {
        uiUpdateJob?.cancel()
        uiUpdateJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val settings = settingsRepository.getSettings()
                if (!settings.isEnabled) {
                    stopSelf()
                    break
                }

                if (isWarningCountdownActive) {
                    val totalMillis = settings.totalIdleTimeoutMillis
                    val elapsed = SystemClock.elapsedRealtime() - lastActivityRealtime
                    val remaining = ((totalMillis - elapsed) / 1000L).coerceAtLeast(0L).toInt()
                    warningSecondsRemaining = remaining
                    if (warningSecondsRemaining <= 0) {
                        executePowerOff("Warning countdown expired")
                    } else {
                        showWarningNotification(warningSecondsRemaining, settings)
                    }
                }

                publishState()
            }
        }
    }

    private fun cancelWarning() {
        isWarningCountdownActive = false
        warningSecondsRemaining = 0
        notificationManager.cancel(NOTIFICATION_ID_WARNING)
    }

    private fun executePowerOff(reason: String) {
        cancelWarning()
        cancelPendingAlarms()
        val settings = settingsRepository.getSettings()
        Log.i(TAG, "Executing power action: ${settings.powerOffMode} ($reason)")

        acquireWakeLock(15_000L)
        try {
            PowerActionManager.executePowerAction(applicationContext, settings.powerOffMode)
        } finally {
            recordActivity(reason = "Action dispatched: $reason")
        }
    }

    private fun publishState(event: String = "Monitoring") {
        val settings = settingsRepository.getSettings()
        val totalMillis = settings.totalIdleTimeoutMillis
        val elapsedMillis = SystemClock.elapsedRealtime() - lastActivityRealtime
        val remaining = ((totalMillis - elapsedMillis) / 1000L).coerceAtLeast(0L)

        _serviceState.value = IdleServiceState(
            isRunning = true,
            isScreenOff = isScreenOff,
            isCharging = isCharging,
            batteryPercent = batteryPercent,
            elapsedIdleSeconds = elapsedMillis / 1000L,
            remainingSeconds = remaining,
            isWarningActive = isWarningCountdownActive,
            warningRemainingSeconds = warningSecondsRemaining,
            lastEventDescription = event
        )
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val trackingChannel = NotificationChannel(
                CHANNEL_ID_TRACKING,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }

            val warningChannel = NotificationChannel(
                CHANNEL_ID_WARNING,
                getString(R.string.warning_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.warning_channel_desc)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
            }

            notificationManager.createNotificationChannel(trackingChannel)
            notificationManager.createNotificationChannel(warningChannel)
        }
    }

    private fun buildMonitoringNotification(statusText: String): Notification {
        val appIntent = Intent(this, MainActivity::class.java)
        val pendingAppIntent = PendingIntent.getActivity(
            this,
            0,
            appIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID_TRACKING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.service_running_title))
            .setContentText(statusText)
            .setContentIntent(pendingAppIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateNotification() {
        val settings = settingsRepository.getSettings()
        val text = when {
            isCharging && settings.pauseWhileCharging -> getString(R.string.service_paused_charging)
            isScreenOff -> "Screen locked: Idle timer armed"
            settings.inactivityMode == InactivityMode.ALWAYS -> "Continuous inactivity tracking active"
            else -> getString(R.string.service_running_idle)
        }
        val notification = buildMonitoringNotification(text)
        notificationManager.notify(NOTIFICATION_ID_TRACKING, notification)
    }

    private fun showWarningNotification(secondsRemaining: Int, settings: AppSettings) {
        val cancelIntent = Intent(this, ServiceActionReceiver::class.java).apply {
            action = ACTION_CANCEL_COUNTDOWN
        }
        val pendingCancelIntent = PendingIntent.getBroadcast(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val appIntent = Intent(this, MainActivity::class.java)
        val pendingAppIntent = PendingIntent.getActivity(
            this,
            0,
            appIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID_WARNING)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.warning_notification_title))
            .setContentText("Device will turn off in $secondsRemaining seconds due to inactivity.")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Inactivity timeout reached! The device will power down or lock in $secondsRemaining seconds. Tap 'Cancel Auto-Off' below to keep the device awake.")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(false)
            .setOngoing(true)
            .setContentIntent(pendingAppIntent)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                getString(R.string.cancel_auto_off),
                pendingCancelIntent
            )
            .build()

        notificationManager.notify(NOTIFICATION_ID_WARNING, notification)
    }

    private fun playAlertFeedback(settings: AppSettings) {
        try {
            if (settings.warningVibrationEnabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    vibratorManager?.defaultVibrator?.vibrate(
                        android.os.VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                    vibrator?.vibrate(longArrayOf(0, 400, 200, 400), -1)
                }
            }

            if (settings.warningSoundEnabled) {
                val notificationUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                val ringtone = RingtoneManager.getRingtone(applicationContext, notificationUri)
                ringtone?.play()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error triggering alert feedback", t)
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        try {
            if (wakeLock == null) {
                wakeLock = powerManager.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "AutoPowerOff:ServiceWakeLock"
                )
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(timeoutMs)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Error acquiring wake lock", t)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (t: Throwable) {
            // Ignore
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "IdleTrackingService onDestroy")
        _serviceRunningState.value = false
        uiUpdateJob?.cancel()
        cancelPendingAlarms()
        motionDetector?.stop()
        releaseWakeLock()
        try {
            unregisterReceiver(systemReceiver)
        } catch (e: Exception) {
            // Ignore
        }
        notificationManager.cancel(NOTIFICATION_ID_WARNING)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "IdleTrackingService"
        private const val CHANNEL_ID_TRACKING = "idle_tracking_channel"
        private const val CHANNEL_ID_WARNING = "warning_channel"
        private const val NOTIFICATION_ID_TRACKING = 1001
        private const val NOTIFICATION_ID_WARNING = 1002

        private const val REQ_CODE_WARNING = 2001
        private const val REQ_CODE_TRIGGER = 2002
        private const val REQ_CODE_BEDTIME = 2003

        const val ACTION_START = "com.autopoweroff.app.action.START"
        const val ACTION_STOP = "com.autopoweroff.app.action.STOP"
        const val ACTION_RESET_TIMER = "com.autopoweroff.app.action.RESET_TIMER"
        const val ACTION_CANCEL_COUNTDOWN = "com.autopoweroff.app.action.CANCEL_COUNTDOWN"
        const val ACTION_TRIGGER_NOW = "com.autopoweroff.app.action.TRIGGER_NOW"

        const val ACTION_ALARM_WARNING = AlarmReceiver.ACTION_ALARM_WARNING
        const val ACTION_ALARM_TRIGGER = AlarmReceiver.ACTION_ALARM_TRIGGER
        const val ACTION_ALARM_SCHEDULED = AlarmReceiver.ACTION_ALARM_SCHEDULED

        private val _serviceState = MutableStateFlow(IdleServiceState())
        val serviceState: StateFlow<IdleServiceState> = _serviceState.asStateFlow()

        private val _serviceRunningState = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _serviceRunningState.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, IdleTrackingService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, IdleTrackingService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun resetTimer(context: Context) {
            val intent = Intent(context, IdleTrackingService::class.java).apply {
                action = ACTION_RESET_TIMER
            }
            context.startService(intent)
        }

        fun triggerNow(context: Context) {
            val intent = Intent(context, IdleTrackingService::class.java).apply {
                action = ACTION_TRIGGER_NOW
            }
            context.startService(intent)
        }
    }
}
