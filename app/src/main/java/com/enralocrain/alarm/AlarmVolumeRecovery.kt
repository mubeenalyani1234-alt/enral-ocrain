package com.enralocrain.alarm

import android.content.Context
import android.media.AudioManager

/**
 * Persists the previous alarm-stream volume before temporarily raising it.
 * If Android kills the ringing activity, the next app launch or reboot can
 * recover the user's previous alarm volume instead of leaving it at maximum.
 */
internal object AlarmVolumeRecovery {
    private const val PREFS = "enral_settings"
    private const val KEY_PREVIOUS_VOLUME = "max_alarm_previous_volume"
    private const val KEY_RESTORE_PENDING = "max_alarm_restore_pending"

    fun raiseToMaximumAndRemember(context: Context): Int? {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val previous = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_PREVIOUS_VOLUME, previous)
            .putBoolean(KEY_RESTORE_PENDING, true)
            .commit()
        if (!saved) return null
        audio.setStreamVolume(
            AudioManager.STREAM_ALARM,
            audio.getStreamMaxVolume(AudioManager.STREAM_ALARM),
            0
        )
        return previous
    }

    fun restoreIfPending(context: Context) {
        val preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!preferences.getBoolean(KEY_RESTORE_PENDING, false)) return
        val previous = preferences.getInt(KEY_PREVIOUS_VOLUME, -1)
        if (previous >= 0) {
            runCatching {
                val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                audio.setStreamVolume(AudioManager.STREAM_ALARM, previous, 0)
            }
        }
        preferences.edit()
            .remove(KEY_PREVIOUS_VOLUME)
            .putBoolean(KEY_RESTORE_PENDING, false)
            .commit()
    }
}
