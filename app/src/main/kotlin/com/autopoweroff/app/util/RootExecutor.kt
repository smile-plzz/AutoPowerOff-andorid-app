package com.autopoweroff.app.util

import android.util.Log
import java.io.BufferedReader
import java.io.DataOutputStream
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Handles root (su) availability checks, SuperUser permission requests,
 * and executing privileged commands across modern Android root solutions (Magisk, KernelSU, APatch).
 */
object RootExecutor {
    private const val TAG = "RootExecutor"

    sealed interface RootStatus {
        data object NotAvailable : RootStatus
        data class Granted(val details: String) : RootStatus
        data class Denied(val message: String) : RootStatus
    }

    /**
     * Checks if the su binary exists on the file system or in PATH.
     */
    fun isRootAvailable(): Boolean {
        val paths = arrayOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/system/sd/xbin/su",
            "/system/bin/failsafe/su",
            "/data/local/xbin/su",
            "/data/local/bin/su",
            "/data/local/su",
            "/apex/com.android.runtime/bin/su"
        )
        for (path in paths) {
            try {
                if (File(path).exists()) {
                    return true
                }
            } catch (t: Throwable) {
                // Ignore security exceptions on restricted paths
            }
        }

        return try {
            val process = ProcessBuilder("which", "su").start()
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val line = reader.readLine()
            reader.close()
            process.waitFor(2, TimeUnit.SECONDS)
            !line.isNullOrBlank()
        } catch (t: Throwable) {
            false
        }
    }

    /**
     * Actively requests or verifies Superuser permission by invoking `su -c id`.
     * This will trigger the Superuser prompt (Magisk/KernelSU/APatch) if not already granted.
     */
    fun requestRootAccess(): RootStatus {
        if (!isRootAvailable()) {
            return RootStatus.NotAvailable
        }

        return try {
            val process = ProcessBuilder("su", "-c", "id")
                .redirectErrorStream(true)
                .start()

            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                output.append(line).append("\n")
            }
            reader.close()

            val finished = process.waitFor(5, TimeUnit.SECONDS)
            val text = output.toString().trim()

            if (finished && process.exitValue() == 0 && text.contains("uid=0")) {
                Log.i(TAG, "Root permission confirmed: $text")
                RootStatus.Granted(text)
            } else {
                Log.w(TAG, "Root command returned non-zero exit code or missing uid=0: $text")
                RootStatus.Denied(text.ifBlank { "Superuser access was denied or timed out." })
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed requesting root access", t)
            RootStatus.Denied(t.localizedMessage ?: "Failed to execute su")
        }
    }

    /**
     * Executes root commands to power off the device.
     * Tries the standard Android power service command, kernel poweroff, and init property.
     */
    fun executeShutdown(): Boolean {
        Log.i(TAG, "Attempting hardware shutdown via root...")
        val shutdownCommands = listOf(
            "svc power shutdown",
            "/system/bin/svc power shutdown",
            "reboot -p",
            "setprop sys.powerctl shutdown",
            "poweroff",
            "reboot poweroff"
        )

        for (cmd in shutdownCommands) {
            Log.d(TAG, "Trying shutdown command: $cmd")
            val success = executeCommand(cmd)
            if (success) {
                Log.i(TAG, "Shutdown command '$cmd' dispatched successfully.")
                return true
            }
        }
        return false
    }

    /**
     * Executes a single command as root using ProcessBuilder with a fallback to stdin.
     */
    fun executeCommand(command: String): Boolean {
        // Method 1: ProcessBuilder("su", "-c", command)
        try {
            val process = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val finished = process.waitFor(5, TimeUnit.SECONDS)
            if (finished && process.exitValue() == 0) {
                return true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "ProcessBuilder su -c '$command' failed: ${t.message}")
        }

        // Method 2: Stdin pipe fallback
        return try {
            val process = Runtime.getRuntime().exec("su")
            val os = DataOutputStream(process.outputStream)
            os.writeBytes("$command\n")
            os.writeBytes("exit\n")
            os.flush()
            os.close()

            val finished = process.waitFor(5, TimeUnit.SECONDS)
            finished && process.exitValue() == 0
        } catch (t: Throwable) {
            Log.e(TAG, "Root execution failed for: $command", t)
            false
        }
    }
}
