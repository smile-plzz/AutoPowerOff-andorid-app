package com.autopoweroff.app.data

enum class InactivityMode(val title: String, val description: String) {
    SCREEN_OFF(
        title = "Screen Off Only",
        description = "Begins countdown when the display is locked or turned off."
    ),
    ALWAYS(
        title = "Continuous Inactivity",
        description = "Powers off after timeout even if the screen was left awake, provided device is untouched."
    );

    companion object {
        fun fromName(name: String?): InactivityMode {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SCREEN_OFF
        }
    }
}

