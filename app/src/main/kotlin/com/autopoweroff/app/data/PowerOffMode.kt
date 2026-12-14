package com.autopoweroff.app.data

/**
 * Supported execution mechanisms for turning off or sleeping the device.
 */
enum class PowerOffMode(
    val title: String,
    val description: String,
    val needsAccessibility: Boolean,
    val needsRoot: Boolean
) {
    ACCESSIBILITY_LOCK(
        title = "Lock Screen & Sleep",
        description = "Turns off the display and locks the device. No root needed. Best with the \"Screen left on\" trigger.",
        needsAccessibility = true,
        needsRoot = false
    ),
    ACCESSIBILITY_POWER_OFF(
        title = "Power Off (No Root)",
        description = "Opens the system power menu and taps \"Power off\" for you. Works on most phones in English; falls back to locking if the button is not found.",
        needsAccessibility = true,
        needsRoot = false
    ),
    ACCESSIBILITY_POWER_MENU(
        title = "Show Power Menu",
        description = "Only opens the system power menu so you can choose. Does not turn the phone off by itself.",
        needsAccessibility = true,
        needsRoot = false
    ),
    ROOT_SHUTDOWN(
        title = "Root Hardware Shutdown",
        description = "Clean hardware power-off through su. Requires a rooted device and a Superuser grant.",
        needsAccessibility = false,
        needsRoot = true
    );

    companion object {
        fun fromName(name: String?): PowerOffMode {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ACCESSIBILITY_LOCK
        }
    }
}
