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

/**
 * Plays one of the 100 original offline tones.
 * Requests transient alarm audio focus and releases it on every stop/failure path.
 */
class BuiltInTonePlayer(context: Context) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var track: AudioTrack? = null
    private var focusRequest: AudioFocusRequest? = null
    private var requestedVolume = 0.72f

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> setVolume(requestedVolume)
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> stop()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setVolume(requestedVolume * 0.35f)
        }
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
                .setOnAudioFocusChangeListener(focusListener, Handler(Looper.getMainLooper()))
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
