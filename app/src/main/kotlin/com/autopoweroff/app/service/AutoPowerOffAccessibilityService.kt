package com.autopoweroff.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.lang.ref.WeakReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Performs lock / power-menu actions and reports user interaction (taps, scrolls, typing)
 * so the idle timer can reset while the screen is on. Window text is only inspected
 * while AutoPowerOff itself has opened the power menu; nothing is stored or sent anywhere.
 */
class AutoPowerOffAccessibilityService : AccessibilityService() {

    private var lastInteractionReport = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = WeakReference(this)
        _connected.value = true
        Log.i(TAG, "AutoPowerOffAccessibilityService connected.")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.packageName == packageName) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED,
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED,
            AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                if (menuAutomationActive) return
                val now = SystemClock.elapsedRealtime()
                if (now - lastInteractionReport >= INTERACTION_THROTTLE_MS) {
                    lastInteractionReport = now
                    IdleTrackingService.onUserInteraction()
                }
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "AutoPowerOffAccessibilityService interrupted.")
    }

    override fun onDestroy() {
        super.onDestroy()
        if (instance?.get() == this) instance = null
        _connected.value = false
        Log.i(TAG, "AutoPowerOffAccessibilityService destroyed.")
    }

    private fun allRoots(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        runCatching { windows.mapNotNullTo(roots) { it.root } }
        runCatching { rootInActiveWindow?.let { roots.add(it) } }
        return roots
    }

    private fun findPowerOffNode(): AccessibilityNodeInfo? {
        for (root in allRoots()) {
            val queue = ArrayDeque<AccessibilityNodeInfo>()
            queue.add(root)
            var visited = 0
            while (queue.isNotEmpty() && visited < 800) {
                val node = queue.removeFirst()
                visited++
                val label = listOfNotNull(node.text, node.contentDescription).joinToString(" ").trim()
                if (label.isNotEmpty() && POWER_OFF_LABEL.matches(label)) return node
                for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            current = current.parent
            depth++
        }
        return false
    }

    enum class MenuResult { TAPPED, FALLBACK_LOCKED, FAILED }

    companion object {
        private const val TAG = "AccessibilityService"
        private const val INTERACTION_THROTTLE_MS = 4_000L

        /** "Power off", "Shut down", "Turn off", "Switch off" (whole label, so "Restart" never matches). */
        private val POWER_OFF_LABEL =
            Regex("^\\s*(power\\s*off|shut\\s*down|turn\\s*off|switch\\s*off)\\s*$", RegexOption.IGNORE_CASE)

        @Volatile
        private var instance: WeakReference<AutoPowerOffAccessibilityService>? = null

        @Volatile
        private var menuAutomationActive = false

        private val _connected = MutableStateFlow(false)
        /** Emits when the user turns the service on or off in system settings. */
        val connectedFlow: StateFlow<Boolean> = _connected.asStateFlow()

        val isConnected: Boolean
            get() = instance?.get() != null

        fun lockScreen(): Boolean {
            val service = instance?.get() ?: return false
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                service.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            } else {
                Log.w(TAG, "GLOBAL_ACTION_LOCK_SCREEN requires Android 9 (API 28)+.")
                false
            }
        }

        fun showPowerDialog(): Boolean {
            val service = instance?.get() ?: return false
            return service.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
        }

        /**
         * Opens the power menu and taps "Power off". Many phones show a second confirmation
         * with the same label, so up to two taps are made. Falls back to locking the screen.
         */
        suspend fun powerOffViaMenu(): MenuResult = withContext(Dispatchers.Main) {
            val service = instance?.get() ?: return@withContext MenuResult.FAILED
            menuAutomationActive = true
            try {
                if (!service.performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)) return@withContext MenuResult.FAILED
                var taps = 0
                val deadline = SystemClock.elapsedRealtime() + 6_000L
                while (SystemClock.elapsedRealtime() < deadline && taps < 2) {
                    delay(350)
                    val node = service.findPowerOffNode() ?: continue
                    if (service.clickNodeOrParent(node)) {
                        taps++
                        Log.i(TAG, "Tapped power-off control ($taps)")
                        delay(900)
                    }
                }
                if (taps > 0) {
                    MenuResult.TAPPED
                } else {
                    service.performGlobalAction(GLOBAL_ACTION_BACK)
                    delay(300)
                    if (lockScreen()) MenuResult.FALLBACK_LOCKED else MenuResult.FAILED
                }
            } finally {
                menuAutomationActive = false
            }
        }

        fun isAccessibilitySettingsEnabled(context: Context): Boolean {
            return try {
                val enabled = Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                ) ?: return false
                val splitter = TextUtils.SimpleStringSplitter(':')
                splitter.setString(enabled)
                splitter.any { component ->
                    component.startsWith(context.packageName + "/", ignoreCase = true) &&
                        component.contains("AutoPowerOffAccessibilityService")
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to check enabled accessibility services", e)
                false
            }
        }

        fun createSettingsIntent(): Intent =
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
