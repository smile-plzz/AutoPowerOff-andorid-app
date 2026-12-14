package com.autopoweroff.app.ui.main

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.autopoweroff.app.R
import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.EventType
import com.autopoweroff.app.data.InactivityMode
import com.autopoweroff.app.data.LogEvent
import com.autopoweroff.app.data.PowerOffMode
import com.autopoweroff.app.domain.Scheduling
import com.autopoweroff.app.domain.Scheduling.IdleState
import com.autopoweroff.app.service.AutoPowerOffAccessibilityService
import com.autopoweroff.app.service.IdleServiceState
import com.autopoweroff.app.util.RootExecutor
import java.text.DateFormat
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

private val GoodGreen = Color(0xFF2E7D32)
private val TIMEOUT_PRESETS = listOf(5, 10, 15, 30, 60, 120)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    viewModel: MainScreenViewModel = viewModel(factory = MainScreenViewModel.Factory)
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val serviceState by viewModel.serviceState.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val rootStatus by viewModel.rootStatus.collectAsStateWithLifecycle()
    val events by viewModel.events.collectAsStateWithLifecycle()

    var showTestConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showCustomTimeout by rememberSaveable { mutableStateOf(false) }
    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { viewModel.refreshPermissionStatuses() }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.safeStart(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshPermissionStatuses()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.uiEvents.collect { snackbarHostState.showSnackbar(it.message) }
    }

    val issues = viewModel.blockingIssues(settings, permissions, rootStatus)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PowerSettingsNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = innerPadding,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (issues.isNotEmpty()) {
                item(key = "issues") {
                    SetupIssuesCard(
                        issues = issues,
                        onFixAccessibility = { context.safeStart(AutoPowerOffAccessibilityService.createSettingsIntent()) },
                        onFixNotifications = ::requestNotifications,
                        onVerifyRoot = viewModel::verifyRootPermission,
                        settings = settings,
                        permissions = permissions
                    )
                }
            }

            item(key = "hero") {
                HeroStatusCard(
                    settings = settings,
                    serviceState = serviceState,
                    onToggle = { enabled ->
                        if (enabled && !permissions.notifications) requestNotifications()
                        viewModel.toggleService(enabled)
                    },
                    onCancelCountdown = viewModel::cancelCountdown
                )
            }

            item(key = "timeout") {
                TimeoutCard(
                    settings = settings,
                    onSelectMinutes = viewModel::setIdleTimeoutMinutes,
                    onCustom = { showCustomTimeout = true },
                    onSelectMode = viewModel::setInactivityMode
                )
            }

            item(key = "action") {
                PowerOffModeCard(
                    settings = settings,
                    permissions = permissions,
                    rootStatus = rootStatus,
                    onSelectMode = viewModel::setPowerOffMode,
                    onVerifyRoot = viewModel::verifyRootPermission
                )
            }

            item(key = "bedtime") {
                BedtimeCard(
                    settings = settings,
                    nextBedtimeMillis = serviceState.nextBedtimeMillis,
                    onToggle = viewModel::setScheduledAutoOffEnabled,
                    onPickTime = { showTimePicker = true },
                    onToggleDay = viewModel::toggleScheduledDay
                )
            }

            item(key = "rules") {
                SmartRulesCard(
                    settings = settings,
                    accessibilityOn = permissions.accessibility,
                    onLowBatteryToggle = viewModel::setLowBatteryAutoOffEnabled,
                    onLowBatteryThreshold = viewModel::setLowBatteryThresholdPercent,
                    onPauseWhileCharging = viewModel::setPauseWhileCharging,
                    onPauseMedia = viewModel::setPauseDuringMediaOrCall,
                    onTouch = viewModel::setDetectTouchActivity,
                    onResetOnMotion = viewModel::setResetOnMovement,
                    onStartOnBoot = viewModel::setStartOnBoot
                )
            }

            item(key = "warning") {
                WarningCard(
                    settings = settings,
                    onWarningSeconds = viewModel::setWarningCountdownSeconds,
                    onSoundToggle = viewModel::setWarningSoundEnabled,
                    onVibrationToggle = viewModel::setWarningVibrationEnabled
                )
            }

            item(key = "permissions") {
                PermissionsCard(
                    context = context,
                    permissions = permissions,
                    rootStatus = rootStatus,
                    onNotificationClick = ::requestNotifications,
                    onVerifyRoot = viewModel::verifyRootPermission
                )
            }

            item(key = "history") {
                HistoryCard(events = events, onClear = viewModel::clearHistory)
            }

            item(key = "test") {
                ActionTestCard(currentMode = settings.powerOffMode, onTestClick = { showTestConfirmDialog = true })
            }

            item(key = "footer") {
                Text(
                    text = "AutoPowerOff ${context.appVersion()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                )
            }
        }
    }

    if (showTestConfirmDialog) {
        val isRoot = settings.powerOffMode == PowerOffMode.ROOT_SHUTDOWN ||
            settings.powerOffMode == PowerOffMode.ACCESSIBILITY_POWER_OFF
        AlertDialog(
            onDismissRequest = { showTestConfirmDialog = false },
            title = { Text("Run \"${settings.powerOffMode.title}\" now?") },
            text = {
                Text(
                    if (isRoot) "Your phone will power off right away. Save your work first."
                    else "The action runs immediately so you can check it works."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTestConfirmDialog = false
                        viewModel.testPowerActionNow()
                    },
                    colors = if (isRoot) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    else ButtonDefaults.buttonColors()
                ) { Text("Run now") }
            },
            dismissButton = { TextButton(onClick = { showTestConfirmDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCustomTimeout) {
        CustomTimeoutDialog(
            initialMinutes = settings.idleTimeoutMinutes,
            onDismiss = { showCustomTimeout = false },
            onConfirm = {
                viewModel.setIdleTimeoutMinutes(it)
                showCustomTimeout = false
            }
        )
    }

    if (showTimePicker) {
        val state = rememberTimePickerState(
            initialHour = settings.scheduledHour,
            initialMinute = settings.scheduledMinute,
            is24Hour = android.text.format.DateFormat.is24HourFormat(context)
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Bedtime") },
            text = { TimePicker(state = state) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setScheduledTime(state.hour, state.minute)
                    showTimePicker = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } }
        )
    }
}

// region cards

@Composable
private fun SectionCard(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    OutlinedCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SetupIssuesCard(
    issues: List<String>,
    settings: AppSettings,
    permissions: PermissionState,
    onFixAccessibility: () -> Unit,
    onFixNotifications: () -> Unit,
    onVerifyRoot: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Finish setup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(8.dp))
            issues.forEach {
                Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 2.dp))
            }
            Spacer(Modifier.height(8.dp))
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (settings.powerOffMode.needsAccessibility && !permissions.accessibility) {
                    FilledTonalButton(onClick = onFixAccessibility) { Text("Open Accessibility") }
                }
                if (!permissions.notifications) {
                    FilledTonalButton(onClick = onFixNotifications) { Text("Allow notifications") }
                }
                if (settings.powerOffMode.needsRoot) {
                    FilledTonalButton(onClick = onVerifyRoot) { Text("Verify root") }
                }
            }
        }
    }
}

@Composable
private fun HeroStatusCard(
    settings: AppSettings,
    serviceState: IdleServiceState,
    onToggle: (Boolean) -> Unit,
    onCancelCountdown: () -> Unit
) {
    val isEnabled = settings.isEnabled
    val running = isEnabled && serviceState.isRunning
    val warning = running && serviceState.isWarningActive
    val totalSeconds = if (warning) settings.warningCountdownSeconds.toFloat() else settings.totalIdleTimeoutSeconds.toFloat()
    val progress = when {
        !running -> 0f
        totalSeconds <= 0f -> 0f
        else -> (serviceState.remainingSeconds / totalSeconds).coerceIn(0f, 1f)
    }
    val animatedProgress by animateFloatAsState(progress, ProgressIndicatorDefaults.ProgressAnimationSpec, label = "progress")
    val dialColor by animateColorAsState(
        when {
            warning -> MaterialTheme.colorScheme.error
            running && serviceState.idleState == IdleState.ARMED -> MaterialTheme.colorScheme.primary
            running -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "dialColor"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(190.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    progress = { 1f },
                    modifier = Modifier.size(180.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeWidth = 10.dp,
                    gapSize = 0.dp,
                    trackColor = Color.Transparent
                )
                CircularProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.size(180.dp),
                    color = dialColor,
                    strokeWidth = 10.dp,
                    gapSize = 0.dp,
                    trackColor = Color.Transparent
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    when {
                        !isEnabled -> {
                            Icon(
                                Icons.Default.PowerSettingsNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(Modifier.height(4.dp))
                            Text("Off", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        }
                        warning -> {
                            Text(
                                "${serviceState.warningRemainingSeconds}s",
                                style = MaterialTheme.typography.displaySmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(
                                serviceState.warningSource?.label ?: "Turning off",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center
                            )
                        }
                        else -> {
                            Text(
                                Scheduling.formatDuration(serviceState.remainingSeconds),
                                style = MaterialTheme.typography.headlineLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                statusLabel(serviceState),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = warning) {
                Button(
                    onClick = onCancelCountdown,
                    modifier = Modifier.padding(top = 12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Cancel countdown") }
            }

            Spacer(Modifier.height(16.dp))

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .toggleable(value = isEnabled, role = Role.Switch, onValueChange = onToggle),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isEnabled) "AutoPowerOff is on" else "AutoPowerOff is off",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (isEnabled) "${settings.powerOffMode.title} after ${Scheduling.formatMinutesLabel(settings.idleTimeoutMinutes)} idle"
                            else "Turn on to start watching for inactivity",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = isEnabled, onCheckedChange = null)
                }
            }
        }
    }
}

private fun statusLabel(state: IdleServiceState): String = when (state.idleState) {
    IdleState.DISABLED -> "Starting…"
    IdleState.CHARGING_PAUSED -> "Paused while charging"
    IdleState.WAITING_FOR_SCREEN_OFF -> "Starts when screen turns off"
    IdleState.WAITING_FOR_ACTIVITY -> "Done. Waiting for you"
    IdleState.ARMED -> if (state.isScreenOff) "Screen off: counting down" else "Counting down"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeoutCard(
    settings: AppSettings,
    onSelectMinutes: (Int) -> Unit,
    onCustom: () -> Unit,
    onSelectMode: (InactivityMode) -> Unit
) {
    SectionCard(title = "Turn off after", icon = Icons.Default.Timer) {
        val isCustom = settings.idleTimeoutMinutes !in TIMEOUT_PRESETS
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            TIMEOUT_PRESETS.forEach { minutes ->
                FilterChip(
                    selected = settings.idleTimeoutMinutes == minutes,
                    onClick = { onSelectMinutes(minutes) },
                    label = { Text(Scheduling.formatMinutesLabel(minutes)) }
                )
            }
            FilterChip(
                selected = isCustom,
                onClick = onCustom,
                label = { Text(if (isCustom) "Custom: ${Scheduling.formatMinutesLabel(settings.idleTimeoutMinutes)}" else "Custom…") }
            )
        }

        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Start counting when", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            InactivityMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.inactivityMode == mode,
                    onClick = { onSelectMode(mode) },
                    label = { Text(mode.title) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Text(
            settings.inactivityMode.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        if (settings.inactivityMode == InactivityMode.SCREEN_OFF && settings.powerOffMode == PowerOffMode.ACCESSIBILITY_LOCK) {
            HintText("The screen is already locked when it is off, so \"Lock Screen\" changes nothing here. Pick a power-off action, or count while the screen is left on.")
        }
    }
}

@Composable
private fun HintText(text: String) {
    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.Top) {
        Icon(
            Icons.Default.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier
                .size(16.dp)
                .padding(top = 2.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
    }
}

@Composable
private fun PowerOffModeCard(
    settings: AppSettings,
    permissions: PermissionState,
    rootStatus: RootExecutor.RootStatus,
    onSelectMode: (PowerOffMode) -> Unit,
    onVerifyRoot: () -> Unit
) {
    SectionCard(title = "What happens", icon = Icons.Default.PowerSettingsNew) {
        PowerOffMode.entries.forEach { mode ->
            val selected = settings.powerOffMode == mode
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelectMode(mode) }),
                border = BorderStroke(
                    if (selected) 2.dp else 1.dp,
                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = selected, onClick = null)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(mode.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            mode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val requirement = when {
                            mode.needsAccessibility && !permissions.accessibility -> "Needs Accessibility service"
                            mode.needsRoot && !permissions.rootAvailable -> "Root not detected"
                            else -> null
                        }
                        requirement?.let {
                            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                        if (mode == PowerOffMode.ROOT_SHUTDOWN && selected) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                            ) {
                                Text(
                                    rootStatusText(rootStatus),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (rootStatus is RootExecutor.RootStatus.Granted) GoodGreen else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(onClick = onVerifyRoot) { Text("Verify root") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun rootStatusText(status: RootExecutor.RootStatus) = when (status) {
    is RootExecutor.RootStatus.Granted -> "Superuser granted"
    is RootExecutor.RootStatus.Denied -> "Superuser denied"
    RootExecutor.RootStatus.NotAvailable -> "No su binary found"
    RootExecutor.RootStatus.Unknown -> "Not checked yet"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BedtimeCard(
    settings: AppSettings,
    nextBedtimeMillis: Long?,
    onToggle: (Boolean) -> Unit,
    onPickTime: () -> Unit,
    onToggleDay: (Int) -> Unit
) {
    val context = LocalContext.current
    val timeText = remember(settings.scheduledHour, settings.scheduledMinute) {
        val cal = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, settings.scheduledHour)
            set(java.util.Calendar.MINUTE, settings.scheduledMinute)
        }
        android.text.format.DateFormat.getTimeFormat(context).format(cal.time)
    }
    SectionCard(title = "Bedtime", icon = Icons.Default.Bedtime) {
        ToggleRow(
            icon = Icons.Default.Alarm,
            title = "Turn off at bedtime",
            subtitle = "Runs the action at a set time, with the same countdown and Cancel button",
            checked = settings.scheduledAutoOffEnabled,
            onCheckedChange = onToggle
        )
        AnimatedVisibility(visible = settings.scheduledAutoOffEnabled) {
            Column(Modifier.padding(top = 10.dp)) {
                OutlinedButton(onClick = onPickTime, modifier = Modifier.fillMaxWidth()) {
                    Text("Time: $timeText")
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        val bit = Scheduling.dayBit(day)
                        FilterChip(
                            selected = settings.scheduledDaysMask and bit != 0,
                            onClick = { onToggleDay(bit) },
                            label = { Text(day.getDisplayName(TextStyle.SHORT, Locale.getDefault())) }
                        )
                    }
                }
                val next = when {
                    settings.scheduledDaysMask == 0 -> "Pick at least one day"
                    !settings.isEnabled -> "Turn AutoPowerOff on to use bedtime"
                    nextBedtimeMillis != null ->
                        "Next: " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(nextBedtimeMillis))
                    else -> null
                }
                next?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmartRulesCard(
    settings: AppSettings,
    accessibilityOn: Boolean,
    onLowBatteryToggle: (Boolean) -> Unit,
    onLowBatteryThreshold: (Int) -> Unit,
    onPauseWhileCharging: (Boolean) -> Unit,
    onPauseMedia: (Boolean) -> Unit,
    onTouch: (Boolean) -> Unit,
    onResetOnMotion: (Boolean) -> Unit,
    onStartOnBoot: (Boolean) -> Unit
) {
    SectionCard(title = "Smart rules", icon = Icons.Default.Security) {
        ToggleRow(
            Icons.Default.BatteryAlert,
            "Low battery power-off",
            "Turn off at ${settings.lowBatteryThresholdPercent}% to keep a reserve for later",
            settings.lowBatteryAutoOffEnabled,
            onLowBatteryToggle
        )
        AnimatedVisibility(visible = settings.lowBatteryAutoOffEnabled) {
            FlowRow(
                modifier = Modifier.padding(start = 32.dp, top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(3, 5, 10, 15, 20).forEach { percent ->
                    FilterChip(
                        selected = settings.lowBatteryThresholdPercent == percent,
                        onClick = { onLowBatteryThreshold(percent) },
                        label = { Text("$percent%") }
                    )
                }
            }
        }
        RuleDivider()
        ToggleRow(
            Icons.Default.BatteryChargingFull,
            "Pause while charging",
            "Never turn off while plugged in",
            settings.pauseWhileCharging,
            onPauseWhileCharging
        )
        RuleDivider()
        ToggleRow(
            Icons.Default.MusicNote,
            "Pause for music and calls",
            "Wait while audio is playing or a call is active",
            settings.pauseDuringMediaOrCall,
            onPauseMedia
        )
        RuleDivider()
        ToggleRow(
            Icons.Default.TouchApp,
            "Count taps and scrolling as activity",
            if (accessibilityOn) "Resets the timer while you use the phone (\"Screen left on\" mode)"
            else "Needs the Accessibility service",
            settings.detectTouchActivity,
            onTouch
        )
        RuleDivider()
        ToggleRow(
            Icons.AutoMirrored.Filled.DirectionsRun,
            "Reset on movement",
            "Picking up or moving the phone resets the timer",
            settings.resetOnMovement,
            onResetOnMotion
        )
        RuleDivider()
        ToggleRow(
            Icons.Default.RestartAlt,
            "Start after reboot",
            "Turn monitoring back on when the phone starts",
            settings.startOnBoot,
            onStartOnBoot
        )
    }
}

@Composable
private fun RuleDivider() = HorizontalDivider(Modifier.padding(vertical = 8.dp))

@Composable
private fun WarningCard(
    settings: AppSettings,
    onWarningSeconds: (Int) -> Unit,
    onSoundToggle: (Boolean) -> Unit,
    onVibrationToggle: (Boolean) -> Unit
) {
    SectionCard(title = "Warning before turning off", icon = Icons.Default.Warning) {
        Text("Countdown length", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(15, 30, 60, 120).forEach { seconds ->
                FilterChip(
                    selected = settings.warningCountdownSeconds == seconds,
                    onClick = { onWarningSeconds(seconds) },
                    label = { Text(if (seconds >= 60) "${seconds / 60} min" else "$seconds s") },
                    modifier = Modifier.weight(1f)
                )
            }
        }
        RuleDivider()
        ToggleRow(Icons.AutoMirrored.Filled.VolumeUp, "Sound", "Play a tone when the countdown starts", settings.warningSoundEnabled, onSoundToggle)
        RuleDivider()
        ToggleRow(Icons.Default.Vibration, "Vibration", "Vibrate when the countdown starts", settings.warningVibrationEnabled, onVibrationToggle)
    }
}

@Composable
private fun PermissionsCard(
    context: Context,
    permissions: PermissionState,
    rootStatus: RootExecutor.RootStatus,
    onNotificationClick: () -> Unit,
    onVerifyRoot: () -> Unit
) {
    SectionCard(title = "Permissions", icon = Icons.Default.Lock) {
        PermissionRow(
            Icons.Default.Security,
            "Accessibility service",
            when {
                permissions.accessibility && permissions.accessibilityConnected -> "On and connected"
                permissions.accessibility -> "On; reconnecting"
                else -> "Needed to lock, open the power menu and see taps"
            },
            permissions.accessibility,
            "Enable"
        ) { context.safeStart(AutoPowerOffAccessibilityService.createSettingsIntent()) }
        RuleDivider()
        PermissionRow(
            Icons.Default.Notifications,
            "Notifications",
            if (permissions.notifications) "Countdown and Cancel button will show" else "Needed to show the countdown",
            permissions.notifications,
            "Allow",
            onNotificationClick
        )
        RuleDivider()
        PermissionRow(
            Icons.Default.BatteryChargingFull,
            "Unrestricted battery",
            if (permissions.batteryUnrestricted) "Monitoring will not be put to sleep" else "Recommended so the phone doesn't stop monitoring",
            permissions.batteryUnrestricted,
            "Allow"
        ) {
            val ok = context.safeStart(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            )
            if (!ok) context.safeStart(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RuleDivider()
            PermissionRow(
                Icons.Default.Alarm,
                "Alarms & reminders",
                if (permissions.exactAlarms) "Timers fire on time, even in deep sleep" else "Needed for on-time power-off",
                permissions.exactAlarms,
                "Allow"
            ) {
                context.safeStart(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
                )
            }
        }
        RuleDivider()
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = if (rootStatus is RootExecutor.RootStatus.Granted) GoodGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Root (optional)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    if (permissions.rootAvailable) rootStatusText(rootStatus) else "Not rooted. Only needed for Root shutdown",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (permissions.rootAvailable) TextButton(onClick = onVerifyRoot) { Text("Verify") }
        }
    }
}

@Composable
private fun HistoryCard(events: List<LogEvent>, onClear: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionCard(title = "Recent activity", icon = Icons.Default.History) {
        if (events.isEmpty()) {
            Text(
                "Nothing yet. Actions, countdowns and cancellations will appear here.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            val shown = if (expanded) events else events.take(5)
            val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
            shown.forEach { event ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                    Box(
                        Modifier
                            .padding(top = 6.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(eventColor(event.type))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(event.message, style = MaterialTheme.typography.bodySmall)
                        Text(
                            fmt.format(Date(event.timestampMillis)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (events.size > 5) {
                    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Show less" else "Show all ${events.size}") }
                }
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }
    }
}

@Composable
private fun eventColor(type: EventType): Color = when (type) {
    EventType.ACTION -> MaterialTheme.colorScheme.primary
    EventType.WARNING -> MaterialTheme.colorScheme.tertiary
    EventType.CANCELLED, EventType.POSTPONED -> MaterialTheme.colorScheme.secondary
    EventType.FAILED -> MaterialTheme.colorScheme.error
    EventType.INFO -> MaterialTheme.colorScheme.outline
}

@Composable
private fun ActionTestCard(currentMode: PowerOffMode, onTestClick: () -> Unit) {
    SectionCard(title = "Test it", icon = Icons.Default.CheckCircle) {
        Text(
            "Run \"${currentMode.title}\" now to check the permissions work on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(onClick = onTestClick, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Run test")
        }
    }
}

// endregion

// region building blocks

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    description: String,
    isGranted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (isGranted) GoodGreen else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (isGranted) {
            Icon(Icons.Default.CheckCircle, contentDescription = "Granted", tint = GoodGreen, modifier = Modifier.size(18.dp))
        } else {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

@Composable
private fun CustomTimeoutDialog(initialMinutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var field by remember {
        val initial = initialMinutes.toString()
        mutableStateOf(TextFieldValue(initial, selection = TextRange(0, initial.length)))
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val text = field.text
    val minutes = text.toIntOrNull()
    val valid = minutes != null && minutes in AppSettings.MIN_TIMEOUT_MINUTES..AppSettings.MAX_TIMEOUT_MINUTES
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom time") },
        text = {
            OutlinedTextField(
                value = field,
                onValueChange = { new ->
                    val digits = new.text.filter(Char::isDigit).take(4)
                    field = new.copy(text = digits, selection = TextRange(minOf(new.selection.end, digits.length)))
                },
                modifier = Modifier.focusRequester(focusRequester),
                label = { Text("Minutes") },
                singleLine = true,
                isError = !valid,
                supportingText = { Text("1 to ${AppSettings.MAX_TIMEOUT_MINUTES} minutes") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        },
        confirmButton = { TextButton(onClick = { minutes?.let(onConfirm) }, enabled = valid) { Text("Set") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

private fun Context.safeStart(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}

private fun Context.appVersion(): String = runCatching {
    packageManager.getPackageInfo(packageName, 0).versionName
}.getOrNull() ?: ""

// endregion
