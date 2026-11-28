package io.github.henriksten65.alarmclock

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A saved timer ("Eggs", 7:00) that starts with one tap on the Timer tab. */
data class TimerPreset(val id: Int, val label: String, val durationMillis: Long) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("label", label).put("duration", durationMillis)

    companion object {
        fun fromJson(o: JSONObject) = TimerPreset(
            id = o.getInt("id"),
            label = o.optString("label"),
            durationMillis = o.getLong("duration").coerceIn(1_000L, Timer.MAX_MILLIS),
        )
    }
}

/** The timer presets, in the order they were saved. Kept in their own prefs file, which is backed up. */
object TimerPresets {

    const val MAX = 12

    private val _presets = MutableStateFlow<List<TimerPreset>>(emptyList())
    private var loaded = false

    fun presets(context: Context): StateFlow<List<TimerPreset>> {
        load(context)
        return _presets.asStateFlow()
    }

    /**
     * Saves [durationMillis] with [label] as a preset. Returns false if the same one exists already
     * or there are [MAX] (nothing is saved then).
     */
    @Synchronized
    fun add(context: Context, durationMillis: Long, label: String): Boolean {
        load(context)
        val duration = durationMillis.coerceIn(1_000L, Timer.MAX_MILLIS)
        val name = label.trim()
        val list = _presets.value
        if (list.size >= MAX || list.any { it.durationMillis == duration && it.label == name }) return false
        val id = (list.maxOfOrNull { it.id } ?: 0) + 1
        store(context, list + TimerPreset(id, name, duration))
        return true
    }

    @Synchronized
    fun delete(context: Context, id: Int) {
        load(context)
        store(context, _presets.value.filterNot { it.id == id })
    }

    /** Starts a new timer from [preset]; returns its id. */
    fun start(context: Context, preset: TimerPreset): Int = Timer.add(context, preset.durationMillis, preset.label)

    private fun store(context: Context, list: List<TimerPreset>) {
        _presets.value = list
        prefs(context).edit { putString(KEY_PRESETS, JSONArray(list.map { it.toJson() }).toString()) }
    }

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        val p = prefs(context)
        _presets.value = p.getString(KEY_PRESETS, null)?.let { raw ->
            parseJsonList(raw, TimerPreset::fromJson) { keepUnreadable(p, KEY_PRESETS, raw) }
        } ?: emptyList()
        loaded = true
    }

    /** Tests: read the presets from storage again on next use (as after a process restart). */
    @VisibleForTesting
    @Synchronized
    internal fun resetForTests() {
        loaded = false
    }

    private fun prefs(context: Context) = deviceProtectedPrefs(context, PREFS_NAME)

    const val PREFS_NAME = "timer_presets"
    private const val KEY_PRESETS = "presets"
}
