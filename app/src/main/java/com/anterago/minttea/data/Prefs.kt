package com.anterago.minttea.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.anterago.minttea.domain.TimerState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore(name = "minttea")

class Prefs(private val context: Context) {
    private object K {
        val ACTIVE = booleanPreferencesKey("timer_active")
        val START_WALL = longPreferencesKey("timer_start_wall")
        val START_ELAPSED = longPreferencesKey("timer_start_elapsed")
        val DURATION = longPreferencesKey("timer_duration")
        val BLOCKED = stringSetPreferencesKey("blocked_packages")
        val BLOCKING_ENABLED = booleanPreferencesKey("blocking_enabled")
        val LOG = stringPreferencesKey("log")
        val REMINDER_LEAD = intPreferencesKey("reminder_lead_minutes")
    }

    val timer: Flow<TimerState> = context.store.data.map { p ->
        TimerState(
            active = p[K.ACTIVE] ?: false,
            startedAtWall = p[K.START_WALL] ?: 0L,
            startedAtElapsed = p[K.START_ELAPSED] ?: 0L,
            durationMs = p[K.DURATION] ?: 0L,
        )
    }

    val blocked: Flow<Set<String>> = context.store.data.map { it[K.BLOCKED] ?: emptySet() }
    val blockingEnabled: Flow<Boolean> = context.store.data.map { it[K.BLOCKING_ENABLED] ?: false }
    val log: Flow<String> = context.store.data.map { it[K.LOG] ?: "" }

    /** دقائق التذكير قبل بدء المهمة (0 = بلا تذكير مسبق). */
    val reminderLeadMinutes: Flow<Int> = context.store.data.map {
        (it[K.REMINDER_LEAD] ?: 10).coerceIn(0, 24 * 60)
    }

    suspend fun setReminderLeadMinutes(minutes: Int) {
        context.store.edit { it[K.REMINDER_LEAD] = minutes.coerceIn(0, 24 * 60) }
    }

    suspend fun currentTimer(): TimerState = timer.first()

    suspend fun currentLog(): String = log.first()

    suspend fun startTimer(durationMs: Long, wall: Long, elapsed: Long) {
        context.store.edit {
            it[K.ACTIVE] = true
            it[K.START_WALL] = wall
            it[K.START_ELAPSED] = elapsed
            it[K.DURATION] = durationMs
        }
    }

    suspend fun stopTimer() {
        context.store.edit { it[K.ACTIVE] = false }
    }

    suspend fun setBlocked(packages: Set<String>) {
        context.store.edit { it[K.BLOCKED] = packages }
    }

    suspend fun setBlockingEnabled(enabled: Boolean) {
        context.store.edit { it[K.BLOCKING_ENABLED] = enabled }
    }

    suspend fun appendLog(line: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        context.store.edit { p ->
            val lines = (p[K.LOG] ?: "").lines().filter { it.isNotBlank() }
            p[K.LOG] = (lines + "[$stamp] $line").takeLast(20).joinToString("\n")
        }
    }
}
