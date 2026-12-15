package com.enralocrain.alarm

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.AudioTrack.MODE_STATIC
import android.media.AudioTrack.WRITE_BLOCKING
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Plays one of the 100 original offline tones.
 *
 * PCM synthesis and AudioTrack preparation run on a dedicated worker so callers
 * (including Compose and the alarm Activity) never perform this work on the UI thread.
 * Call release() when the owning screen/service is finished with this player.
 */
class BuiltInTonePlayer(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "EnralTonePlayer").apply { isDaemon = true }
    }
    private val requestGeneration = AtomicInteger(0)
    @Volatile private var released = false

    private var track: AudioTrack? = null
    private var focusRequest: AudioFocusRequest? = null
    private var requestedVolume = 0.72f

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> setVolume(requestedVolume)
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> stopAsync()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setVolume(requestedVolume * 0.35f)
        }
    }

    /**
     * Starts playback asynchronously. The callback is always delivered on the main thread.
     * A newer play/stop request supersedes an older request.
     */
    fun playAsync(toneId: Int, volume: Float = 0.72f, onComplete: (Boolean) -> Unit) {
        if (released) {
            onCompleteOnMain(false, onComplete)
            return
        }
        val generation = requestGeneration.incrementAndGet()
        try {
            worker.execute {
                if (released || generation != requestGeneration.get()) return@execute
                val started = play(toneId, volume)
                if (released || generation != requestGeneration.get()) {
                    stop()
                    return@execute
                }
                onCompleteOnMain(started, onComplete)
            }
        } catch (_: RejectedExecutionException) {
            onCompleteOnMain(false, onComplete)
        }
    }

    /** Stops playback without blocking the caller's UI thread. */
    fun stopAsync(onComplete: (() -> Unit)? = null) {
        requestGeneration.incrementAndGet()
        if (released) {
            onComplete?.let { callback -> onCompleteOnMain(callback) }
            return
        }
        try {
            worker.execute {
                stop()
                onComplete?.let { callback -> onCompleteOnMain(callback) }
            }
        } catch (_: RejectedExecutionException) {
            onComplete?.let { callback -> onCompleteOnMain(callback) }
        }
    }

    /** Stops playback and shuts down this player's worker. Do not reuse after calling. */
    fun release() {
        if (released) return
        released = true
        requestGeneration.incrementAndGet()
        try {
            worker.execute {
                stop()
                worker.shutdown()
            }
        } catch (_: RejectedExecutionException) {
            worker.shutdown()
        }
    }

    private fun <T> onCompleteOnMain(value: T, callback: (T) -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) callback(value)
        else mainHandler.post { callback(value) }
    }

    private fun onCompleteOnMain(callback: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) callback()
        else mainHandler.post { callback() }
    }

    @Synchronized
    fun play(toneId: Int, volume: Float = 0.72f): Boolean {
        stop()
        val tone = BuiltInRingtoneCatalog.find(toneId) ?: return false
        return try {
            val pcm = BuiltInToneSynthesizer.render(tone)
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusListener, mainHandler)
                .build()
            if (audioManager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                return false
            }
            focusRequest = request

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(44_100)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val bytes = pcm.size * 2
            val created = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bytes)
                .setTransferMode(MODE_STATIC)
                .build()
            if (created.state != AudioTrack.STATE_INITIALIZED) {
                created.release()
                stop()
                return false
            }
            val written = created.write(pcm, 0, pcm.size, WRITE_BLOCKING)
            if (written != pcm.size) {
                created.release()
                stop()
                return false
            }
            if (created.setLoopPoints(0, pcm.size, -1) != AudioTrack.SUCCESS) {
                created.release()
                stop()
                return false
            }
            requestedVolume = volume.coerceIn(0f, 1f)
            created.setVolume(requestedVolume)
            track = created
            created.play()
            true
        } catch (_: Exception) {
            stop()
            false
        }
    }

    @Synchronized
    fun setVolume(volume: Float) {
        try {
            requestedVolume = volume.coerceIn(0f, 1f)
            track?.setVolume(requestedVolume)
        } catch (_: IllegalStateException) {
        }
    }

    @Synchronized
    fun stop() {
        val active = track
        track = null
        try {
            active?.pause()
            active?.flush()
            active?.release()
        } catch (_: Exception) {
        }
        focusRequest?.let { request ->
            try {
                audioManager.abandonAudioFocusRequest(request)
            } catch (_: Exception) {
            }
        }
        focusRequest = null
    }
}
