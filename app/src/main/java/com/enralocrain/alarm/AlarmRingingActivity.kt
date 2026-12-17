package com.enralocrain.alarm

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.util.Log
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

class AlarmRingingActivity : Activity() {
    private var mediaPlayer: MediaPlayer? = null
    private var ringtoneUris: List<Uri> = emptyList()
    private var ringtoneIndex = 0
    private var defaultFallbackAttempted = false
    private val failedRingtoneIndices = mutableSetOf<Int>()
    private var volumeRestorePending = false
    private var maximumAlarmVolume = true
    private var vibrator: Vibrator? = null
    private var alarmId: Long = -1L
    private var vibrationEnabled: Boolean = true
    private val volumeHandler = Handler(Looper.getMainLooper())
    private var volumeStep = 0
    private var initialVolume = 0.15f
    private var rampIntervalMs = 1_000L
    private val volumeRamp = object : Runnable {
        override fun run() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
            val activePlayer = mediaPlayer ?: return
            volumeStep = (volumeStep + 1).coerceAtMost(VOLUME_RAMP_STEPS)
            val volume = initialVolume + (1f - initialVolume) * volumeStep / VOLUME_RAMP_STEPS
            activePlayer.setVolume(volume, volume)
            if (volumeStep < VOLUME_RAMP_STEPS && activePlayer.isPlaying) {
                volumeHandler.postDelayed(this, rampIntervalMs)
            }
        }
    }

    private val finishReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        alarmId = intent.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L)
        vibrationEnabled = intent.getBooleanExtra(EXTRA_VIBRATION_ENABLED, true)
        val volumePreferences = getSharedPreferences("enral_settings", MODE_PRIVATE)
        maximumAlarmVolume = volumePreferences.getBoolean("maximum_alarm_volume", true)
        initialVolume = if (maximumAlarmVolume) 1f else volumePreferences.getInt("alarm_start_volume_percent", 15).coerceIn(5, 50) / 100f
        if (maximumAlarmVolume) {
            AlarmVolumeRecovery.restoreIfPending(this)
            volumeRestorePending = AlarmVolumeRecovery.raiseToMaximumAndRemember(this) != null
        }
        val rampSeconds = volumePreferences.getInt("alarm_volume_ramp_seconds", 12).coerceIn(5, 60)
        rampIntervalMs = (rampSeconds * 1_000L / VOLUME_RAMP_STEPS).coerceAtLeast(100L)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val filter = IntentFilter(ACTION_FINISH)
        ContextCompat.registerReceiver(
            this, finishReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
        )

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 48, 32, 48)
        }
        layout.addView(TextView(this).apply {
            text = "ENRAL OCRAIN"
            textSize = 30f
            gravity = Gravity.CENTER
        }, matchWidth())
        layout.addView(TextView(this).apply {
            text = if (maximumAlarmVolume) "Alarm is ringing\nMaximum alarm volume enabled" else "Alarm is ringing\nVolume rises over ${rampSeconds} seconds"
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 40)
        }, matchWidth())

        val snoozePreferences = getSharedPreferences(SnoozeReceiver.PREFERENCES_NAME, MODE_PRIVATE)
        val defaultSnoozeMinutes = snoozePreferences.getInt(
            SnoozeReceiver.KEY_DEFAULT_SNOOZE_MINUTES, SnoozeReceiver.DEFAULT_SNOOZE_MINUTES
        ).coerceIn(1, 60)
        val maximumSnoozes = snoozePreferences.getInt(
            SnoozeReceiver.KEY_MAX_SNOOZES, SnoozeReceiver.DEFAULT_MAX_SNOOZES
        ).coerceIn(1, 10)
        val usedSnoozes = snoozePreferences.getInt(SnoozeReceiver.SNOOZE_COUNT_PREFIX + alarmId, 0)
        if (usedSnoozes < maximumSnoozes) {
            layout.addView(TextView(this).apply {
                text = "Snooze duration • $usedSnoozes of $maximumSnoozes used"
                textSize = 16f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 8)
            }, matchWidth())
            (listOf(defaultSnoozeMinutes) + listOf(5, 10, 15, 20, 30)).distinct().forEach { minutes ->
                layout.addView(Button(this).apply {
                    text = if (minutes == defaultSnoozeMinutes) "Snooze $minutes minutes • Default" else "Snooze $minutes minutes"
                    setOnClickListener { requestSnooze(minutes) }
                }, matchWidth())
            }
        } else {
            layout.addView(TextView(this).apply {
                text = "Snooze limit reached ($maximumSnoozes). Please dismiss this alarm."
                textSize = 15f
                gravity = Gravity.CENTER
                setPadding(0, 8, 0, 20)
            }, matchWidth())
        }
        layout.addView(Button(this).apply {
            text = "Dismiss"
            setOnClickListener {
                sendBroadcast(Intent(this@AlarmRingingActivity, DismissReceiver::class.java)
                    .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId))
                finish()
            }
        }, matchWidth())

        setContentView(layout)
        startAlarmSoundAndVibration()
    }

    private fun requestSnooze(minutes: Int) {
        sendBroadcast(
            Intent(this, SnoozeReceiver::class.java)
                .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                .putExtra(SnoozeReceiver.EXTRA_SNOOZE_MINUTES, minutes)
        )
        finish()
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = 16 }

    private fun startAlarmSoundAndVibration() {
        try {
            val first = intent.getStringExtra(EXTRA_RINGTONE_URI)?.let(Uri::parse)
                ?: RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val second = intent.getStringExtra(EXTRA_RINGTONE_URI_Y)?.takeIf { it.isNotBlank() }?.let(Uri::parse)
            ringtoneUris = listOfNotNull(first, second).distinct()
            if (ringtoneUris.isNotEmpty()) playRingtoneAt(0)
        } catch (error: Exception) {
            Log.e(TAG, "Could not initialise alarm audio", error)
            startDefaultRingtoneFallback()
        }

        if (!vibrationEnabled) return
        try {
            vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (vibrator?.hasVibrator() == true) {
                val pattern = longArrayOf(0, 700, 350, 700, 700)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(pattern, 0)
                }
            }
        } catch (_: Exception) {
            // Vibration is optional on devices without a vibrator.
        }
    }

    private fun playRingtoneAt(index: Int) {
        if (isFinishing || ringtoneUris.isEmpty()) return
        val startIndex = index.mod(ringtoneUris.size)
        val nextPlayableIndex = (0 until ringtoneUris.size)
            .map { (startIndex + it).mod(ringtoneUris.size) }
            .firstOrNull { it !in failedRingtoneIndices }
            ?: run {
                startDefaultRingtoneFallback()
                return
            }

        ringtoneIndex = nextPlayableIndex
        val uri = ringtoneUris[ringtoneIndex]
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(this, uri)
            player.isLooping = ringtoneUris.size == 1
            player.setOnPreparedListener { prepared ->
                if (isFinishing) {
                    prepared.release()
                    return@setOnPreparedListener
                }
                mediaPlayer = prepared
                val volume = if (maximumAlarmVolume) 1f else initialVolume
                prepared.setVolume(volume, volume)
                prepared.start()
                volumeHandler.removeCallbacks(volumeRamp)
                volumeStep = 0
                if (!maximumAlarmVolume && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    volumeHandler.postDelayed(volumeRamp, rampIntervalMs)
                }
            }
            player.setOnCompletionListener { completed ->
                completed.release()
                if (mediaPlayer === completed) mediaPlayer = null
                if (!isFinishing) {
                    RingtoneSequence.nextIndex(ringtoneIndex, ringtoneUris.size)?.let(::playRingtoneAt)
                }
            }
            player.setOnErrorListener { failed, _, _ ->
                failedRingtoneIndices.add(ringtoneIndex)
                failed.release()
                if (mediaPlayer === failed) mediaPlayer = null
                if (!isFinishing) playRingtoneAt((ringtoneIndex + 1).mod(ringtoneUris.size))
                true
            }
            mediaPlayer = player
            player.prepareAsync()
        } catch (error: Exception) {
            Log.e(TAG, "Unable to prepare selected alarm audio", error)
            failedRingtoneIndices.add(ringtoneIndex)
            runCatching { player.release() }
            if (mediaPlayer === player) mediaPlayer = null
            if (!isFinishing) playRingtoneAt((ringtoneIndex + 1).mod(ringtoneUris.size))
        }
    }

    private fun startDefaultRingtoneFallback() {
        if (isFinishing || defaultFallbackAttempted) return
        defaultFallbackAttempted = true
        val fallback = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        if (fallback == null || ringtoneUris.contains(fallback)) {
            Log.e(TAG, "No playable selected ringtone and no distinct system alarm fallback is available")
            return
        }
        Log.w(TAG, "Selected ringtone playback failed; falling back to system alarm sound")
        ringtoneUris = listOf(fallback)
        failedRingtoneIndices.clear()
        ringtoneIndex = 0
        playRingtoneAt(0)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(finishReceiver)
        } catch (_: IllegalArgumentException) {
        }
        volumeHandler.removeCallbacks(volumeRamp)
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        if (volumeRestorePending) AlarmVolumeRecovery.restoreIfPending(this)
        vibrator?.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_FINISH = "com.enralocrain.action.FINISH_RINGING"
        const val EXTRA_RINGTONE_URI = "com.enralocrain.extra.RINGTONE_URI"
        const val EXTRA_RINGTONE_URI_Y = "com.enralocrain.extra.RINGTONE_URI_Y"
        const val EXTRA_VIBRATION_ENABLED = "com.enralocrain.extra.VIBRATION_ENABLED"
        private const val VOLUME_RAMP_STEPS = 12
        private const val TAG = "EnralAlarmAudio"
    }
}
