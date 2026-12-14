package com.autopoweroff.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class EventType { ACTION, WARNING, CANCELLED, POSTPONED, FAILED, INFO }

data class LogEvent(val timestampMillis: Long, val type: EventType, val message: String) {
    fun encode(): String = "$timestampMillis$SEP${type.name}$SEP${message.replace('\n', ' ').replace(SEP, ' ')}"

    companion object {
        private const val SEP = '\u001F'

        fun decode(line: String): LogEvent? {
            val parts = line.split(SEP)
            if (parts.size != 3) return null
            val ts = parts[0].toLongOrNull() ?: return null
            val type = EventType.entries.firstOrNull { it.name == parts[1] } ?: return null
            return LogEvent(ts, type, parts[2])
        }
    }
}

/**
 * Small persistent history of what AutoPowerOff did, newest first.
 * Lets the user confirm overnight that the automation actually ran.
 */
class EventLog private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _events = MutableStateFlow(load())
    val events: StateFlow<List<LogEvent>> = _events.asStateFlow()

    private fun load(): List<LogEvent> =
        prefs.getString(KEY_EVENTS, null)
            ?.split(LINE_SEP)
            ?.mapNotNull { LogEvent.decode(it) }
            ?: emptyList()

    @Synchronized
    fun add(type: EventType, message: String, timestampMillis: Long = System.currentTimeMillis()) {
        val updated = (listOf(LogEvent(timestampMillis, type, message)) + _events.value).take(MAX_EVENTS)
        persist(updated)
    }

    @Synchronized
    fun clear() = persist(emptyList())

    private fun persist(list: List<LogEvent>) {
        prefs.edit { putString(KEY_EVENTS, list.joinToString(LINE_SEP.toString()) { it.encode() }) }
        _events.value = list
    }

    companion object {
        private const val PREFS_NAME = "auto_power_off_events"
        private const val KEY_EVENTS = "events"
        private const val LINE_SEP = '\u001E'
        const val MAX_EVENTS = 40

        @Volatile
        private var INSTANCE: EventLog? = null

        fun getInstance(context: Context): EventLog =
            INSTANCE ?: synchronized(this) { INSTANCE ?: EventLog(context).also { INSTANCE = it } }
    }
}
