package com.autopoweroff.app.util

import android.content.Context
import android.os.PowerManager
import android.util.Log
import com.autopoweroff.app.data.PowerOffMode
import com.autopoweroff.app.service.AutoPowerOffAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PowerActionManager {
    private const val TAG = "PowerActionManager"

    sealed interface ExecutionResult {
        data class Success(val detail: String) : ExecutionResult
        data class Failure(val reason: String) : ExecutionResult
    }

    private const val ACCESSIBILITY_MISSING =
        "Accessibility service is off. Open AutoPowerOff and enable \"AutoPowerOff Assistant\" in Accessibility settings."

    /**
     * Runs the configured power action. Safe to call from the main thread: blocking work moves to IO.
     */
    suspend fun executePowerAction(context: Context, mode: PowerOffMode): ExecutionResult {
        Log.i(TAG, "Executing power action mode: $mode")
        return when (mode) {
            PowerOffMode.ACCESSIBILITY_LOCK ->
                if (AutoPowerOffAccessibilityService.lockScreen()) ExecutionResult.Success("Screen locked")
                else ExecutionResult.Failure(ACCESSIBILITY_MISSING)

            PowerOffMode.ACCESSIBILITY_POWER_MENU ->
                if (AutoPowerOffAccessibilityService.showPowerDialog()) ExecutionResult.Success("Power menu shown")
                else ExecutionResult.Failure(ACCESSIBILITY_MISSING)

            PowerOffMode.ACCESSIBILITY_POWER_OFF -> {
                if (!AutoPowerOffAccessibilityService.isConnected) {
                    ExecutionResult.Failure(ACCESSIBILITY_MISSING)
                } else when (withScreenAwake(context) { AutoPowerOffAccessibilityService.powerOffViaMenu() }) {
                    AutoPowerOffAccessibilityService.MenuResult.TAPPED ->
                        ExecutionResult.Success("Tapped Power off in the system menu")
                    AutoPowerOffAccessibilityService.MenuResult.FALLBACK_LOCKED ->
                        ExecutionResult.Failure("Power off button not found in the power menu, so the screen was locked instead.")
                    AutoPowerOffAccessibilityService.MenuResult.FAILED ->
                        ExecutionResult.Failure("Could not open the power menu.")
                }
            }

            PowerOffMode.ROOT_SHUTDOWN -> withContext(Dispatchers.IO) {
                if (RootExecutor.executeShutdown()) ExecutionResult.Success("Shutdown command accepted")
                else ExecutionResult.Failure("Root shutdown failed. Make sure the device is rooted and AutoPowerOff has a Superuser grant.")
            }
        }
    }

    /** The power menu needs a lit screen; wake it briefly while the menu is automated. */
    @Suppress("DEPRECATION")
    private suspend fun <T> withScreenAwake(context: Context, block: suspend () -> T): T {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val lock = runCatching {
            pm?.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "AutoPowerOff:PowerMenu"
            )?.apply { acquire(10_000L) }
        }.getOrNull()
        return try {
            block()
        } finally {
            runCatching { if (lock?.isHeld == true) lock.release() }
        }
    }
}
