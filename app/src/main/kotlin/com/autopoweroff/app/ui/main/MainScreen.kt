package com.autopoweroff.app.ui.main

import android.Manifest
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.autopoweroff.app.R
import com.autopoweroff.app.data.AppSettings
import com.autopoweroff.app.data.InactivityMode
import com.autopoweroff.app.data.PowerOffMode
import com.autopoweroff.app.service.AutoPowerOffAccessibilityService
import com.autopoweroff.app.service.IdleServiceState
import com.autopoweroff.app.util.RootExecutor
import kotlinx.coroutines.flow.collectLatest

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
    val isAccessibilityGranted by viewModel.isAccessibilityGranted.collectAsStateWithLifecycle()
    val isRootAvailable by viewModel.isRootAvailable.collectAsStateWithLifecycle()
    val rootStatus by viewModel.rootStatus.collectAsStateWithLifecycle()
    val isIgnoringBatteryOptimizations by viewModel.isIgnoringBatteryOptimizations.collectAsStateWithLifecycle()

    var showTestConfirmDialog by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                viewModel.refreshPermissionStatuses()
            }
        }
    )

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissionStatuses()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.uiEvents.collectLatest { event ->
            when (event) {
                is UiMessage.Info -> snackbarHostState.showSnackbar(event.message)
                is UiMessage.Success -> snackbarHostState.showSnackbar(event.message)
                is UiMessage.Error -> snackbarHostState.showSnackbar("Error: ${event.message}")
            }
        }
    }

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
                                imageVector = Icons.Default.PowerSettingsNew,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (-0.5).sp
                            )
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshPermissionStatuses() }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh Status"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentPadding = innerPadding,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                HeroStatusDialCard(
                    settings = settings,
                    serviceState = serviceState,
                    onToggle = { viewModel.toggleService(it) }
                )
            }

            item {
                InactivityTimeoutPresets(
                    selectedMinutes = settings.idleTimeoutMinutes,
                    inactivityMode = settings.inactivityMode,
                    onSelectMinutes = { viewModel.setIdleTimeoutMinutes(it) },
                    onSelectMode = { viewModel.setInactivityMode(it) }
                )
            }

            item {
                PowerOffModeCard(
                    currentMode = settings.powerOffMode,
                    isRootAvailable = isRootAvailable,
                    isAccessibilityGranted = isAccessibilityGranted,
                    rootStatus = rootStatus,
                    onSelectMode = { viewModel.setPowerOffMode(it) },
                    onVerifyRoot = { viewModel.verifyRootPermission() }
                )
            }

            item {
                AutomationFeaturesCard(
                    settings = settings,
                    onLowBatteryToggle = { viewModel.setLowBatteryAutoOffEnabled(it) },
                    onLowBatteryThreshold = { viewModel.setLowBatteryThresholdPercent(it) },
                    onBedtimeToggle = { viewModel.setScheduledAutoOffEnabled(it) },
                    onPauseWhileCharging = { viewModel.setPauseWhileCharging(it) },
                    onResetOnMotion = { viewModel.setResetOnMovement(it) },
                    onStartOnBoot = { viewModel.setStartOnBoot(it) }
                )
            }

            item {
                SafetyAlertsCard(
                    settings = settings,
                    onWarningSeconds = { viewModel.setWarningCountdownSeconds(it) },
                    onSoundToggle = { viewModel.setWarningSoundEnabled(it) },
                    onVibrationToggle = { viewModel.setWarningVibrationEnabled(it) }
                )
            }

            item {
                PermissionsDiagnosticsCard(
                    context = context,
                    isAccessibilityGranted = isAccessibilityGranted,
                    isRootAvailable = isRootAvailable,
                    rootStatus = rootStatus,
                    isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                    onNotificationClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onVerifyRoot = { viewModel.verifyRootPermission() }
                )
            }

            item {
                ActionTestCard(
                    currentMode = settings.powerOffMode,
                    onTestClick = { showTestConfirmDialog = true }
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showTestConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showTestConfirmDialog = false },
            title = { Text("Confirm Power Action Test") },
            text = {
                Text(
                    "You are testing '${settings.powerOffMode.title}'.\n\n" +
                        if (settings.powerOffMode == PowerOffMode.ROOT_SHUTDOWN)
                            "CAUTION: If root is granted, this will immediately execute hardware power shutdown (`svc power shutdown`)!"
                        else
                            "This will immediately trigger the selected action."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTestConfirmDialog = false
                        viewModel.testPowerActionNow()
                    },
                    colors = if (settings.powerOffMode == PowerOffMode.ROOT_SHUTDOWN) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Text("Execute Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTestConfirmDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Modern Minimalist Hero Dial Card showing active countdown / idle status.
 */
@Composable
private fun HeroStatusDialCard(
    settings: AppSettings,
    serviceState: IdleServiceState,
    onToggle: (Boolean) -> Unit
) {
    val isEnabled = settings.isEnabled
    val totalSeconds = (settings.idleTimeoutMinutes * 60).toFloat()
    val remaining = serviceState.remainingSeconds.toFloat()
    val progress = if (isEnabled && totalSeconds > 0) {
        (remaining / totalSeconds).coerceIn(0f, 1f)
    } else 0f

    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "HeroProgress"
    )

    val dialColor by animateColorAsState(
        targetValue = when {
            serviceState.isWarningActive -> MaterialTheme.colorScheme.error
            serviceState.isCharging && settings.pauseWhileCharging -> MaterialTheme.colorScheme.tertiary
            isEnabled -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "HeroColor"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Circular Progress Indicator & Center Status
            Box(
                modifier = Modifier.size(190.dp),
                contentAlignment = Alignment.Center
            ) {
                // Background Track
                CircularProgressIndicator(
                    progress = { 1f },
                    modifier = Modifier.size(180.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    strokeWidth = 10.dp,
                    strokeCap = ProgressIndicatorDefaults.CircularDeterminateStrokeCap
                )
                // Active Progress Arc
                CircularProgressIndicator(
                    progress = { if (isEnabled) animatedProgress else 0f },
                    modifier = Modifier.size(180.dp),
                    color = dialColor,
                    strokeWidth = 10.dp,
                    strokeCap = ProgressIndicatorDefaults.CircularDeterminateStrokeCap
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    if (isEnabled) {
                        if (serviceState.isWarningActive) {
                            Text(
                                text = "${serviceState.warningRemainingSeconds}s",
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            )
                            Text(
                                text = "SHUTDOWN SOON",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            )
                        } else {
                            val mins = serviceState.remainingSeconds / 60
                            val secs = serviceState.remainingSeconds % 60
                            val timeText = if (mins >= 60) {
                                "${mins / 60}h ${mins % 60}m"
                            } else {
                                String.format("%02d:%02d", mins, secs)
                            }
                            Text(
                                text = timeText,
                                style = MaterialTheme.typography.headlineLarge.copy(
                                    fontWeight = FontWeight.Bold
                                )
                            )
                            Text(
                                text = when {
                                    serviceState.isCharging && settings.pauseWhileCharging -> "Paused (Charging)"
                                    serviceState.isScreenOff -> "Screen Locked"
                                    settings.inactivityMode == InactivityMode.ALWAYS -> "Continuous Idle"
                                    else -> "Arms on Lock"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.Default.PowerSettingsNew,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Disabled",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Main Switch Row
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp)),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = if (isEnabled) "AutoPowerOff Active" else "AutoPowerOff Off",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isEnabled) "Timer armed via AlarmManager" else "Tap switch to begin monitoring",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = onToggle,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }
            }
        }
    }
}

/**
 * Timeout Presets and Inactivity Mode selector.
 */
@Composable
private fun InactivityTimeoutPresets(
    selectedMinutes: Int,
    inactivityMode: InactivityMode,
    onSelectMinutes: (Int) -> Unit,
    onSelectMode: (InactivityMode) -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Inactivity Duration",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Presets
            val presets = listOf(5, 10, 15, 30, 60, 120)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.take(3).forEach { minutes ->
                    FilterChip(
                        selected = selectedMinutes == minutes,
                        onClick = { onSelectMinutes(minutes) },
                        label = { Text("${minutes}m") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.drop(3).forEach { minutes ->
                    val label = if (minutes >= 60) "${minutes / 60}h" else "${minutes}m"
                    FilterChip(
                        selected = selectedMinutes == minutes,
                        onClick = { onSelectMinutes(minutes) },
                        label = { Text(label) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))

            // Inactivity Mode (Screen Off vs Always)
            Text(
                text = "Inactivity Trigger",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InactivityMode.entries.forEach { mode ->
                    val isSelected = inactivityMode == mode
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode.title) },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    )
                }
            }
            Text(
                text = inactivityMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

/**
 * Turn-Off Mode Selection Card with Superuser test action.
 */
@Composable
private fun PowerOffModeCard(
    currentMode: PowerOffMode,
    isRootAvailable: Boolean,
    isAccessibilityGranted: Boolean,
    rootStatus: RootExecutor.RootStatus,
    onSelectMode: (PowerOffMode) -> Unit,
    onVerifyRoot: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Power Action Mechanism",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            PowerOffMode.entries.forEach { mode ->
                val isSelected = currentMode == mode
                OutlinedCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clickable { onSelectMode(mode) },
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = { onSelectMode(mode) }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = mode.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            if (mode == PowerOffMode.ROOT_SHUTDOWN && isSelected) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val statusText = when (rootStatus) {
                                        is RootExecutor.RootStatus.Granted -> "✓ Superuser Active"
                                        is RootExecutor.RootStatus.Denied -> "✗ Superuser Denied"
                                        RootExecutor.RootStatus.NotAvailable -> "su binary not detected"
                                    }
                                    Text(
                                        text = statusText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (rootStatus is RootExecutor.RootStatus.Granted) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                                    )
                                    OutlinedButton(
                                        onClick = onVerifyRoot,
                                        contentPadding = ButtonDefaults.ContentPadding
                                    ) {
                                        Text("Verify Root", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Automation card: Bedtime scheduling, Low battery protection, Charger bypass, Motion sensing.
 */
@Composable
private fun AutomationFeaturesCard(
    settings: AppSettings,
    onLowBatteryToggle: (Boolean) -> Unit,
    onLowBatteryThreshold: (Int) -> Unit,
    onBedtimeToggle: (Boolean) -> Unit,
    onPauseWhileCharging: (Boolean) -> Unit,
    onResetOnMotion: (Boolean) -> Unit,
    onStartOnBoot: (Boolean) -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = "Automation & Battery Rules",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Low Battery Protection
            MinimalToggleRow(
                icon = Icons.Default.BatteryAlert,
                title = "Low Battery Auto-Off",
                subtitle = "Power down if battery drops below ${settings.lowBatteryThresholdPercent}%",
                checked = settings.lowBatteryAutoOffEnabled,
                onCheckedChange = onLowBatteryToggle
            )
            AnimatedVisibility(visible = settings.lowBatteryAutoOffEnabled) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 36.dp, top = 6.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5, 10, 15).forEach { percent ->
                        FilterChip(
                            selected = settings.lowBatteryThresholdPercent == percent,
                            onClick = { onLowBatteryThreshold(percent) },
                            label = { Text("$percent%") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Bedtime Scheduled Power-Off
            MinimalToggleRow(
                icon = Icons.Default.Bedtime,
                title = "Scheduled Bedtime Auto-Off",
                subtitle = "Automatically shut down at 02:00 AM if idle",
                checked = settings.scheduledAutoOffEnabled,
                onCheckedChange = onBedtimeToggle
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Pause while charging
            MinimalToggleRow(
                icon = Icons.Default.BatteryChargingFull,
                title = "Pause While Charging",
                subtitle = "Never power off while plugged into a charger",
                checked = settings.pauseWhileCharging,
                onCheckedChange = onPauseWhileCharging
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Reset on motion
            MinimalToggleRow(
                icon = Icons.AutoMirrored.Filled.DirectionsRun,
                title = "Reset on Physical Movement",
                subtitle = "Picking up or moving the phone resets the idle timer",
                checked = settings.resetOnMovement,
                onCheckedChange = onResetOnMotion
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Start on boot
            MinimalToggleRow(
                icon = Icons.Default.PowerSettingsNew,
                title = "Start on Device Boot",
                subtitle = "Resume idle tracking automatically after reboot",
                checked = settings.startOnBoot,
                onCheckedChange = onStartOnBoot
            )
        }
    }
}

/**
 * Safety Warning & Alert settings.
 */
@Composable
private fun SafetyAlertsCard(
    settings: AppSettings,
    onWarningSeconds: (Int) -> Unit,
    onSoundToggle: (Boolean) -> Unit,
    onVibrationToggle: (Boolean) -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Warning Alert & Countdown",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(15, 30, 60).forEach { seconds ->
                    FilterChip(
                        selected = settings.warningCountdownSeconds == seconds,
                        onClick = { onWarningSeconds(seconds) },
                        label = { Text("${seconds}s Window") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))

            MinimalToggleRow(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                title = "Audible Warning Sound",
                subtitle = "Play alert tone when warning countdown begins",
                checked = settings.warningSoundEnabled,
                onCheckedChange = onSoundToggle
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            MinimalToggleRow(
                icon = Icons.Default.Notifications,
                title = "Warning Vibration",
                subtitle = "Pulse vibration pattern during countdown",
                checked = settings.warningVibrationEnabled,
                onCheckedChange = onVibrationToggle
            )
        }
    }
}

/**
 * System Diagnostics & Permissions.
 */
@Composable
private fun PermissionsDiagnosticsCard(
    context: Context,
    isAccessibilityGranted: Boolean,
    isRootAvailable: Boolean,
    rootStatus: RootExecutor.RootStatus,
    isIgnoringBatteryOptimizations: Boolean,
    onNotificationClick: () -> Unit,
    onVerifyRoot: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = "System Diagnostics & Grants",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(12.dp))

            // Accessibility Status
            PermissionRow(
                icon = Icons.Default.Security,
                title = "Accessibility Assistant",
                description = if (isAccessibilityGranted) "Active and ready" else "Required for non-root screen lock & power menu",
                isGranted = isAccessibilityGranted,
                actionLabel = "Enable",
                onAction = {
                    context.startActivity(AutoPowerOffAccessibilityService.createSettingsIntent())
                }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Root Status
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = if (rootStatus is RootExecutor.RootStatus.Granted) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "Superuser / Root (su)",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = when (rootStatus) {
                                is RootExecutor.RootStatus.Granted -> "Granted (${rootStatus.details})"
                                is RootExecutor.RootStatus.Denied -> "Denied or Prompt needed"
                                RootExecutor.RootStatus.NotAvailable -> "Not detected"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = onVerifyRoot) {
                    Text("Check")
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Battery Optimizations
            PermissionRow(
                icon = Icons.Default.BatteryChargingFull,
                title = "Battery Optimization",
                description = if (isIgnoringBatteryOptimizations) "Unrestricted background execution" else "Recommended for background AlarmManager accuracy",
                isGranted = isIgnoringBatteryOptimizations,
                actionLabel = "Whitelist",
                onAction = {
                    try {
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        context.startActivity(intent)
                    }
                }
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // Notifications
            PermissionRow(
                icon = Icons.Default.Notifications,
                title = "Notifications",
                description = "Required for warning countdown and cancellation alerts",
                isGranted = true,
                actionLabel = "Grant",
                onAction = onNotificationClick
            )
        }
    }
}

@Composable
private fun MinimalToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isGranted) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (!isGranted) {
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        } else {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = "Granted",
                tint = Color(0xFF2E7D32),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun ActionTestCard(
    currentMode: PowerOffMode,
    onTestClick: () -> Unit
) {
    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = "Manual Test",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Immediately trigger '${currentMode.title}' to verify permission and execution behavior.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onTestClick,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary
                )
            ) {
                Icon(
                    imageVector = Icons.Default.PowerSettingsNew,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Test '${currentMode.title}' Now")
            }
        }
    }
}
