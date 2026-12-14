package com.autopoweroff.app.util

import android.util.Log
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Root (su) detection, Superuser grant checks and privileged command execution.
 * Works with Magisk, KernelSU and APatch. Every call blocks: run it off the main thread.
 */
object RootExecutor {
    private const val TAG = "RootExecutor"

    sealed interface RootStatus {
        /** Not checked yet in this session (checking may show a Superuser prompt). */
        data object Unknown : RootStatus
        data object NotAvailable : RootStatus
        data class Granted(val details: String) : RootStatus
        data class Denied(val message: String) : RootStatus
    }

    private val SU_PATHS = arrayOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/data/local/xbin/su",
        "/data/local/bin/su",
        "/data/local/su",
        "/debug_ramdisk/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su"
    )

    /** Checks whether an su binary exists on the file system or in PATH. No prompt is shown. */
    fun isRootAvailable(): Boolean {
        if (SU_PATHS.any { runCatching { File(it).exists() }.getOrDefault(false) }) return true
        val dirs = System.getenv("PATH")?.split(':').orEmpty()
        return dirs.any { runCatching { File(it, "su").exists() }.getOrDefault(false) }
    }

    /**
     * Requests or verifies Superuser permission by running `id` as root.
     * Shows the root manager's prompt if access was not granted before.
     */
    fun requestRootAccess(timeoutSeconds: Long = 30): RootStatus {
        if (!isRootAvailable()) return RootStatus.NotAvailable
        return try {
            val result = run(listOf("su", "-c", "id"), timeoutSeconds)
            if (result.exitCode == 0 && result.output.contains("uid=0")) {
                RootStatus.Granted(result.output.substringBefore(' ').ifBlank { "uid=0" })
            } else {
                RootStatus.Denied(result.output.ifBlank { "Superuser access was denied or timed out." })
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Failed requesting root access", t)
            RootStatus.Denied(t.message ?: "Failed to execute su")
        }
    }

    /**
     * Tries several shutdown commands in order and returns true as soon as one is accepted.
     */
    fun executeShutdown(): Boolean {
        val commands = listOf(
            "svc power shutdown",
            "/system/bin/svc power shutdown",
            "reboot -p",
            "setprop sys.powerctl shutdown"
        )
        for (cmd in commands) {
            if (executeCommand(cmd)) {
                Log.i(TAG, "Shutdown command '$cmd' accepted.")
                return true
            }
        }
        return false
    }

    fun executeCommand(command: String, timeoutSeconds: Long = 8): Boolean = try {
        run(listOf("su", "-c", command), timeoutSeconds).exitCode == 0
    } catch (t: Throwable) {
        Log.w(TAG, "Root execution failed for: $command", t)
        false
    }

    private data class Result(val exitCode: Int, val output: String)

    /** Runs a process with a hard timeout. Output is read on a helper thread so a blocked prompt cannot hang us. */
    private fun run(cmd: List<String>, timeoutSeconds: Long): Result {
        val process = ProcessBuilder(cmd).redirectErrorStream(true).start()
        process.outputStream.close()
        val output = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().useLines { lines -> lines.forEach { output.appendLine(it) } }
            }
        }.apply { isDaemon = true; start() }
        val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            return Result(-1, "Timed out waiting for su")
        }
        reader.join(500)
        return Result(process.exitValue(), synchronized(output) { output.toString().trim() })
    }
}
