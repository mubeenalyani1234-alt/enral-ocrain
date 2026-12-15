package com.enralocrain.alarm

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.AudioTrack.MODE_STATIC
import android.media.AudioTrack.WRITE_BLOCKING
import android.os.Build

/** Plays one of the 100 bundled-in-code tones using offline PCM synthesis. */
class BuiltInTonePlayer {
    private var track: AudioTrack? = null

    @Synchronized
    fun play(toneId: Int, volume: Float = 0.72f): Boolean {
        stop()
        val tone = BuiltInRingtoneCatalog.find(toneId) ?: return false
        return try {
            val pcm = BuiltInToneSynthesizer.render(tone)
            val bytes = pcm.size * 2
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(44_100)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val created = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bytes)
                .setTransferMode(MODE_STATIC)
                .build()
            val written = created.write(pcm, 0, pcm.size, WRITE_BLOCKING)
            if (written != pcm.size) {
                created.release()
                return false
            }
            val loopResult = created.setLoopPoints(0, pcm.size, -1)
            if (loopResult != AudioTrack.SUCCESS) {
                created.release()
                return false
            }
            created.setVolume(volume.coerceIn(0f, 1f))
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
        track?.setVolume(volume.coerceIn(0f, 1f))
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
    }
}
