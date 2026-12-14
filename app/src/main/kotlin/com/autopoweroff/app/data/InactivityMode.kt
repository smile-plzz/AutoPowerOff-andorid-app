package com.autopoweroff.app.data

enum class InactivityMode(val title: String, val description: String) {
    SCREEN_OFF(
        title = "Screen off",
        description = "Countdown starts when the screen turns off and resets when you wake the phone."
    ),
    ALWAYS(
        title = "Screen left on",
        description = "Also counts down while the screen is on. Touches, scrolling, typing and movement reset the timer."
    );

    companion object {
        fun fromName(name: String?): InactivityMode {
            return entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: SCREEN_OFF
        }
    }
}
