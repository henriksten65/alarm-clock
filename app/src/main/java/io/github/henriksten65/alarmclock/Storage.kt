package io.github.henriksten65.alarmclock

import android.content.Context
import android.content.SharedPreferences
import android.os.UserManager
import android.util.Log
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * SharedPreferences in *device-protected* storage, which is readable right after a reboot,
 * before the user has unlocked the phone ("Direct Boot"). Normal storage stays encrypted
 * until the first unlock, which would keep alarms from being restored and rung overnight.
 *
 * Preferences written by older versions (in normal storage) are moved over once the user
 * has unlocked; moving is a no-op when there's nothing left to move.
 */
fun deviceProtectedPrefs(context: Context, name: String): SharedPreferences {
    val app = context.applicationContext
    val deviceContext = app.createDeviceProtectedStorageContext()
    // Moving looks at the files, so it's done once per file and process, not on every use.
    if (name !in movedPrefs && app.getSystemService(UserManager::class.java).isUserUnlocked) {
        deviceContext.moveSharedPreferencesFrom(app, name)
        movedPrefs += name
    }
    return deviceContext.getSharedPreferences(name, Context.MODE_PRIVATE)
}

/** The prefs files [deviceProtectedPrefs] has moved over (or found nothing to move) in this process. */
private val movedPrefs: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/** Tests: forget which files were moved (as after a process restart). */
@androidx.annotation.VisibleForTesting
internal fun resetMovedPrefsForTests() = movedPrefs.clear()

/**
 * The items of the JSON array [raw], read with [read]. An item that can't be read is left out
 * (not the whole list); if anything couldn't be read, [onUnreadable] is called once.
 */
internal fun <T> parseJsonList(raw: String, read: (JSONObject) -> T, onUnreadable: () -> Unit): List<T> {
    val array = try {
        JSONArray(raw)
    } catch (e: JSONException) {
        onUnreadable()
        return emptyList()
    }
    var unreadable = false
    val items = (0 until array.length()).mapNotNull { i ->
        try {
            read(array.getJSONObject(i))
        } catch (e: JSONException) {
            unreadable = true
            null
        }
    }
    if (unreadable) onUnreadable()
    return items
}

/** The list saved at [key] with [writeJsonList], or null if nothing is saved. Unreadable items are left out and kept ([keepUnreadable]). */
internal fun <T> SharedPreferences.readJsonList(key: String, read: (JSONObject) -> T): List<T>? =
    getString(key, null)?.let { raw -> parseJsonList(raw, read) { keepUnreadable(this, key, raw) } }

internal fun <T> SharedPreferences.writeJsonList(key: String, items: List<T>, write: (T) -> JSONObject) =
    edit { putString(key, JSONArray(items.map(write)).toString()) }

/**
 * Saves what [key] held as "[key]_unreadable" (with the time) before the next save overwrites it,
 * so the data can still be recovered by hand (`run-as`, or a backup) instead of being lost silently.
 */
internal fun keepUnreadable(prefs: SharedPreferences, key: String, raw: String) {
    Log.e("Storage", "Unreadable \"$key\" data kept as ${key}_unreadable")
    prefs.edit {
        putString("${key}_unreadable", raw)
        putLong("${key}_unreadable_at", System.currentTimeMillis())
    }
}
