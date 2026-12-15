package com.enralocrain.alarm

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

data class BuiltInRingtone(
    val id: Int,
    val name: String,
    val category: String,
    val style: Int,
    val durationSeconds: Int = 18
)

object BuiltInRingtoneCatalog {
    val categories = listOf(
        "Digital & Modern", "Piano & Classical", "Nature & Morning", "Bells & Chimes",
        "Electronic & Synth", "Orchestral & Cinematic", "Soft & Gentle",
        "Classic Alarm", "Powerful & Attention", "Premium Exclusive"
    )

    val all: List<BuiltInRingtone> = categories.flatMapIndexed { categoryIndex, category ->
        (0 until 10).map { variation ->
            val names = listOf(
                listOf("Pulse", "Signal", "Orbit", "Metro", "Nova", "Vector", "Beacon", "Prism", "Circuit", "Digital Dawn"),
                listOf("Ivory", "Sonata", "Morning Keys", "Aria", "Nocturne", "Prelude", "Clair", "Etude", "Serenade", "Grand Piano"),
                listOf("First Light", "Dewdrop", "Songbird", "Meadow", "Soft Rain", "Daybreak", "Breeze", "Forest Bell", "Sunrise", "Quiet Morning"),
                listOf("Crystal", "Silver Bell", "Glass Chime", "Harmonic", "Resonance", "Golden Chime", "Tinkle", "Celeste", "Bell Tower", "Clear Chimes"),
                listOf("Synthwave", "Neon", "Future Beat", "Modular", "Skyline", "Digital Bloom", "Cosmic", "Radiant", "Pulse Drive", "Tomorrow"),
                listOf("Overture", "Crescendo", "New Chapter", "Majestic", "Starlight", "Triumph", "Horizon", "Discovery", "Grand Entrance", "Epic Dawn"),
                listOf("Gentle Touch", "Soft Steps", "Calm Guitar", "Warmth", "Daydream", "Easy Rise", "Tender", "Cloud Nine", "Peaceful", "Slow Sunrise"),
                listOf("Classic Bell", "Twin Chime", "Retro Clock", "Old School", "Double Tap", "Vintage", "Clockwork", "Morning Call", "Timekeeper", "Traditional"),
                listOf("Clear Alert", "Bright Call", "Strong Signal", "Wake Up", "Focus", "Attention", "Day Starter", "Momentum", "Rise & Shine", "Active Morning"),
                listOf("Enral Signature", "Blue Horizon", "Aurora", "Infinity", "Elevate", "Prestige", "Eclipse", "Opal", "Aether", "Enral Grand")
            )
            BuiltInRingtone(
                id = categoryIndex * 10 + variation + 1,
                name = names[categoryIndex][variation],
                category = category,
                style = categoryIndex * 10 + variation
            )
        }
    }

    fun find(id: Int): BuiltInRingtone? = all.firstOrNull { it.id == id }
    fun uri(id: Int): String = "enral-tone://builtin/$id"
    fun idFromUri(uri: String?): Int? = uri?.substringAfter("enral-tone://builtin/", "")?.toIntOrNull()
        ?.takeIf { find(it) != null }
}

/** Deterministic, offline synthesis. No downloaded audio, ads, or third-party recordings. */
internal object BuiltInToneSynthesizer {
    private const val SAMPLE_RATE = 44_100
    private val scales = arrayOf(
        intArrayOf(0, 4, 7, 12, 7, 4, 2, 7),
        intArrayOf(0, 3, 7, 10, 7, 3, 2, 5),
        intArrayOf(0, 5, 7, 12, 9, 7, 5, 2),
        intArrayOf(0, 7, 12, 16, 12, 7, 4, 2)
    )

    fun render(tone: BuiltInRingtone, sampleRate: Int = SAMPLE_RATE): ShortArray {
        val duration = tone.durationSeconds.coerceIn(12, 24)
        val count = duration * sampleRate
        val output = ShortArray(count)
        val scale = scales[(tone.style / 10) % scales.size]
        val base = 220.0 * (1.0 + ((tone.style % 5) * 0.035))
        val noteDuration = 0.48
        val notes = (count.toDouble() / sampleRate / noteDuration).toInt().coerceAtLeast(1)
        for (frame in 0 until count) {
            val time = frame.toDouble() / sampleRate
            val noteIndex = (time / noteDuration).toInt() % scale.size
            val within = (time % noteDuration) / noteDuration
            val semitone = scale[(noteIndex + tone.style % scale.size) % scale.size]
            val frequency = base * Math.pow(2.0, semitone / 12.0)
            val attack = (within / 0.10).coerceIn(0.0, 1.0)
            val release = ((1.0 - within) / 0.18).coerceIn(0.0, 1.0)
            val envelope = minOf(attack, release)
            val vibrato = 1.0 + 0.002 * sin(2.0 * PI * 5.0 * time)
            val phase = 2.0 * PI * frequency * vibrato * time
            val fundamental = sin(phase)
            val harmonic = sin(phase * 2.0) * 0.22
            val softOvertone = sin(phase * 3.0) * 0.07
            val styleGain = when (tone.style / 10) {
                2, 6 -> 0.28
                8 -> 0.48
                7 -> 0.40
                else -> 0.36
            }
            val sample = (fundamental + harmonic + softOvertone) * envelope * styleGain
            output[frame] = (sample.coerceIn(-0.72, 0.72) * Short.MAX_VALUE).toInt().toShort()
        }
        // A short crossfade at the loop boundary avoids a click on repeat.
        val fadeFrames = (sampleRate / 20).coerceAtMost(count / 4)
        for (i in 0 until fadeFrames) {
            val blend = i.toDouble() / fadeFrames
            val first = output[i].toInt()
            val last = output[count - fadeFrames + i].toInt()
            val mixed = (first * blend + last * (1.0 - blend)).toInt()
            output[i] = mixed.toShort()
            output[count - fadeFrames + i] = mixed.toShort()
        }
        return output
    }
}
