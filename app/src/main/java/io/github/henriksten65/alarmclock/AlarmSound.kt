package io.github.henriksten65.alarmclock

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.core.net.toUri

/** Helpers for the alarm sound setting. */
object AlarmSound {

    /** Alarm sounds play on the alarm volume (also the sound previews in the app). */
    val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** A human-readable name for the chosen sound; null means the default alarm sound. */
    fun title(context: Context, uriString: String?): String {
        if (uriString == null) return context.getString(R.string.default_alarm_sound)
        val uri = uriString.toUri()
        return try {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            } else {
                RingtoneManager.getRingtone(context, uri)?.getTitle(context)
            }
        } catch (e: Exception) {
            null
        } ?: uri.lastPathSegment ?: uriString
    }

    /**
     * Intent for the system's alarm sound picker, with [currentUri] preselected. [showDefault] adds
     * the picker's "Default" entry (the phone's default alarm sound).
     */
    fun pickerIntent(context: Context, currentUri: String?, showDefault: Boolean = true, titleRes: Int = R.string.alarm_sound): Intent =
        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, context.getString(titleRes))
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, showDefault)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
            .putExtra(
                RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                currentUri?.let(Uri::parse) ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
            )

    /** A newly picked sound, ready to store: [uri] is null for the phone's default alarm sound. */
    class Picked(val uri: String?)

    /**
     * Prepares a newly picked sound for storing. Audio files picked with the document picker keep a
     * persistable read permission so the alarm can still play them after a reboot. Returns null
     * (and shows why) when the file's app doesn't allow that: the alarm would lose the file later.
     */
    fun accept(context: Context, uri: Uri?): Picked? {
        if (uri != null && DocumentsContract.isDocumentUri(context, uri)) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                Toast.makeText(context, R.string.sound_not_kept, Toast.LENGTH_LONG).show()
                return null
            }
        }
        // Picking "Default" in the system picker means: follow the phone's default alarm sound.
        return Picked(uri?.takeIf { it != Settings.System.DEFAULT_ALARM_ALERT_URI }?.toString())
    }

    /** Stores a newly chosen sound in the settings (the sound for alarms without their own). */
    fun choose(context: Context, settings: AppSettings, uri: Uri?) {
        accept(context, uri)?.let { settings.setAlarmSoundUri(it.uri) }
    }

    /** Stores a newly chosen timer sound (null: the same as the alarm sound). */
    fun chooseForTimers(context: Context, settings: AppSettings, uri: Uri?) {
        accept(context, uri)?.let { settings.setTimerSoundUri(it.uri) }
    }

    /**
     * An audio file picked on another phone (restored from a backup) can't be read here: its read
     * permission didn't come along. Those alarms and the settings go back to the default sound,
     * and a notification says so, instead of quietly playing another sound. Returns how many changed.
     */
    fun resetUnreadable(context: Context): Int {
        val readable = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        // A picked file's URI looks like content://<provider>/document/… (or /tree/…/document/…). Checked by
        // its form, not DocumentsContract.isDocumentUri: that's false when the provider (e.g. a cloud app)
        // isn't on this phone, which is just when the file can't be played.
        fun unreadable(uri: String?) = uri != null && uri !in readable &&
            uri.toUri().let { it.scheme == "content" && it.pathSegments.firstOrNull() in setOf("document", "tree") }
        var changed = 0
        val settings = AppSettings.getInstance(context)
        if (unreadable(settings.alarmSoundUri.value)) {
            settings.setAlarmSoundUri(null)
            changed++
        }
        if (unreadable(settings.timerSoundUri.value)) {
            settings.setTimerSoundUri(null)
            changed++
        }
        val repository = AlarmRepository.getInstance(context)
        repository.alarms.value.filter { unreadable(it.soundUri) }.forEach {
            repository.upsert(it.copy(soundUri = null))
            changed++
        }
        if (changed > 0) AlarmService.notifySoundsReset(context)
        return changed
    }

    /**
     * Gives back the read permission for audio files that neither the settings nor any alarm use
     * any more. Called when the app starts rather than on every change, so "Undo" after deleting
     * an alarm, or cancelling the edit dialog, can't leave an alarm with a file it can't read.
     */
    fun releaseUnused(context: Context) {
        val inUse = buildSet {
            AppSettings.getInstance(context).alarmSoundUri.value?.let(::add)
            AppSettings.getInstance(context).timerSoundUri.value?.let(::add)
            AlarmRepository.getInstance(context).alarms.value.forEach { alarm -> alarm.soundUri?.let(::add) }
        }
        val resolver = context.contentResolver
        resolver.persistedUriPermissions
            .filter { it.uri.toString() !in inUse }
            .forEach { runCatching { resolver.releasePersistableUriPermission(it.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
    }
}
