package com.enralocrain.alarm

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat

class AlarmRingingActivity : Activity() {
    private var ringtone: Ringtone? = null
    private var builtInTonePlayer: BuiltInTonePlayer? = null
    private var vibrator: Vibrator? = null
    private var alarmId: Long = -1L
    private var vibrationEnabled: Boolean = true
    private val volumeHandler = Handler(Looper.getMainLooper())
    private var volumeStep = 0
    private var initialVolume = 1.0f
    private var rampIntervalMs = 1_000L
    private val volumeRamp = object : Runnable {
        override fun run() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P && builtInTonePlayer == null) return
            val activeRingtone = ringtone
            val activeBuiltInPlayer = builtInTonePlayer
            if (activeRingtone == null && activeBuiltInPlayer == null) return
            volumeStep = (volumeStep + 1).coerceAtMost(VOLUME_RAMP_STEPS)
            val nextVolume = initialVolume + (1f - initialVolume) * volumeStep / VOLUME_RAMP_STEPS
            activeRingtone?.setVolume(nextVolume)
            activeBuiltInPlayer?.setVolume(nextVolume)
            val stillPlaying = activeBuiltInPlayer != null || activeRingtone?.isPlaying == true
            if (volumeStep < VOLUME_RAMP_STEPS && stillPlaying) {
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
        initialVolume = volumePreferences.getInt("alarm_start_volume_percent", 100).coerceIn(5, 100) / 100f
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
            text = "Alarm is ringing\nVolume rises over ${rampSeconds} seconds"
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
        if (!SnoozePolicy.isLimitReached(usedSnoozes, maximumSnoozes)) {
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
        // SnoozeReceiver closes this screen only after Android accepts the
        // new schedule. Keep the ringing UI visible if scheduling fails.
        sendBroadcast(
            Intent(this, SnoozeReceiver::class.java)
                .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
                .putExtra(SnoozeReceiver.EXTRA_SNOOZE_MINUTES, minutes)
        )
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = 16 }

    private fun startAlarmSoundAndVibration() {
        try {
            val selectedUri = intent.getStringExtra(EXTRA_RINGTONE_URI)
            val builtInToneId = BuiltInRingtoneCatalog.idFromUri(selectedUri)
            if (builtInToneId != null) {
                val player = BuiltInTonePlayer(this)
                builtInTonePlayer = player
                player.playAsync(builtInToneId, initialVolume) { started ->
                    if (isFinishing || isDestroyed) {
                        player.release()
                    } else if (started) {
                        volumeStep = 0
                        volumeHandler.postDelayed(volumeRamp, rampIntervalMs)
                    } else {
                        player.stopAsync()
                        startSystemRingtoneFallback()
                    }
                }
            } else {
                val customUri = selectedUri?.let(Uri::parse)
                val candidates = listOfNotNull(
                    customUri,
                    RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ).distinct()
                for (uri in candidates) {
                    val candidate = runCatching { RingtoneManager.getRingtone(this, uri) }
                        .onFailure { Log.w(TAG, "Could not load ringtone URI: $uri", it) }
                        .getOrNull() ?: continue
                    val started = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            candidate.audioAttributes = AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build()
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            candidate.isLooping = true
                            volumeStep = 0
                            candidate.setVolume(initialVolume)
                        }
                        candidate.play()
                    }.isSuccess
                    if (started) {
                        ringtone = candidate
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            volumeHandler.postDelayed(volumeRamp, rampIntervalMs)
                        }
                        break
                    }
                    runCatching { candidate.stop() }
                    Log.w(TAG, "Ringtone playback failed; trying the next available alarm tone: $uri")
                }
            }
        } catch (error: Exception) {
            Log.e(TAG, "Could not start alarm audio; keeping the visual alarm screen available", error)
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


    /** Built-in PCM playback can fail on some devices; never leave the alarm silent if the system tone works. */
    private fun startSystemRingtoneFallback() {
        val candidates = listOfNotNull(
            RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ).distinct()
        for (uri in candidates) {
            val candidate = runCatching { RingtoneManager.getRingtone(this, uri) }
                .onFailure { Log.w(TAG, "Could not load fallback alarm tone: $uri", it) }
                .getOrNull() ?: continue
            val started = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    candidate.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    candidate.isLooping = true
                    candidate.setVolume(initialVolume)
                }
                candidate.play()
            }.isSuccess
            if (started) {
                ringtone = candidate
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    volumeStep = 0
                    volumeHandler.postDelayed(volumeRamp, rampIntervalMs)
                }
                return
            }
            runCatching { candidate.stop() }
        }
        Log.e(TAG, "Built-in tone and system fallback tones could not be started")
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(finishReceiver)
        } catch (_: IllegalArgumentException) {
        }
        volumeHandler.removeCallbacks(volumeRamp)
        ringtone?.stop()
        builtInTonePlayer?.release()
        builtInTonePlayer = null
        vibrator?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "EnralRingingActivity"
        const val ACTION_FINISH = "com.enralocrain.action.FINISH_RINGING"
        const val EXTRA_RINGTONE_URI = "com.enralocrain.extra.RINGTONE_URI"
        const val EXTRA_VIBRATION_ENABLED = "com.enralocrain.extra.VIBRATION_ENABLED"
        private const val VOLUME_RAMP_STEPS = 12
    }
}
