package com.beatforge.studio.model

/** Steps per bar: 16 sixteenth-notes in 4/4. */
const val STEPS_PER_BAR = 16
const val STEPS_PER_BEAT = 4

enum class TrackType(val title: String) {
    DRUMS("Drum Kit"),
    SYNTH_LEAD("Synth Lead"),
    SYNTH_BASS("Synth Bass"),
    PAD("Pad"),
    SAMPLER("Audio Sampler");

    val isSynth: Boolean get() = this == SYNTH_LEAD || this == SYNTH_BASS || this == PAD
}

enum class Waveform(val title: String) { SINE("Sine"), SAW("Saw"), SQUARE("Square"), TRIANGLE("Triangle") }

/** Drum rows of a Drum Kit track. Index = note pitch inside a drum clip. */
object DrumRows {
    val names = listOf("Kick", "Snare", "Hat", "Open Hat", "Clap", "808")
    val defaultSamples = listOf(
        "builtin:kick", "builtin:snare", "builtin:hat", "builtin:openhat", "builtin:clap", "builtin:808"
    )
    const val COUNT = 6
}

data class SynthParams(
    val waveform: Waveform = Waveform.SAW,
    val attack: Float = 0.01f,     // seconds
    val decay: Float = 0.25f,      // seconds
    val sustain: Float = 0.6f,     // 0..1
    val release: Float = 0.25f,    // seconds
    val cutoff: Float = 0.75f,     // 0..1 normalized (80 Hz .. 20 kHz, exponential)
    val resonance: Float = 0.2f,   // 0..1
    val detune: Float = 0.0f,      // 0..1 -> 0..30 cents unison
    val gain: Float = 0.8f
)

data class SamplerParams(
    val sampleId: String? = null,
    val pitch: Int = 0,            // semitones -12..+12
    val start: Float = 0f,         // 0..1
    val end: Float = 1f,           // 0..1
    val fadeIn: Float = 2f,        // ms
    val fadeOut: Float = 10f,      // ms
    val reverse: Boolean = false
)

data class FxParams(
    val delayMix: Float = 0f,      // 0..1
    val delayTime: Float = 0.375f, // seconds 0.05..1.0
    val delayFeedback: Float = 0.35f,
    val reverbMix: Float = 0f      // send 0..1
)

data class Note(
    val pitch: Int,
    val start: Int,      // step offset inside clip
    val length: Int,     // steps
    val velocity: Float = 0.8f
)

data class Clip(
    val id: Long,
    val start: Int,      // step position in playlist
    val length: Int,     // steps
    val notes: List<Note> = emptyList()
) {
    val end: Int get() = start + length
}

data class Track(
    val id: Long,
    val name: String,
    val type: TrackType,
    val color: Long,
    val volume: Float = 0.8f,
    val pan: Float = 0f,         // -1..1
    val mute: Boolean = false,
    val solo: Boolean = false,
    val synth: SynthParams = SynthParams(),
    val sampler: SamplerParams = SamplerParams(),
    val fx: FxParams = FxParams(),
    val drumSamples: List<String> = DrumRows.defaultSamples,
    val clips: List<Clip> = emptyList()
)

data class Project(
    val name: String = "Untitled",
    val bpm: Int = 120,
    val masterVolume: Float = 0.85f,
    val loopEnabled: Boolean = true,
    val loopStartBar: Int = 0,
    val loopEndBar: Int = 4,
    val tracks: List<Track> = emptyList()
) {
    /** Song length in steps, rounded up to a full bar, minimum 4 bars. */
    val lengthSteps: Int
        get() {
            val maxEnd = tracks.flatMap { it.clips }.maxOfOrNull { it.end } ?: 0
            val bars = ((maxEnd + STEPS_PER_BAR - 1) / STEPS_PER_BAR).coerceAtLeast(4)
            return bars * STEPS_PER_BAR
        }
}

data class Preset(
    val name: String,
    val synth: SynthParams,
    val sampler: SamplerParams,
    val fx: FxParams,
    val builtIn: Boolean = false
)

object TrackColors {
    val palette = listOf(
        0xFFFF7A00, 0xFF3B82F6, 0xFF22C55E, 0xFFA855F7, 0xFFEC4899,
        0xFF14B8A6, 0xFFFACC15, 0xFFEF4444, 0xFF06B6D4, 0xFF84CC16
    )
}

object Ids {
    private var counter = System.currentTimeMillis()
    @Synchronized
    fun next(): Long = ++counter
}

fun defaultTrack(type: TrackType, index: Int): Track {
    val color = TrackColors.palette[index % TrackColors.palette.size]
    return when (type) {
        TrackType.DRUMS -> Track(Ids.next(), "Drums", type, color, volume = 0.85f)
        TrackType.SYNTH_LEAD -> Track(
            Ids.next(), "Lead", type, color,
            synth = SynthParams(Waveform.SAW, 0.005f, 0.2f, 0.55f, 0.2f, 0.72f, 0.25f, 0.25f),
            fx = FxParams(delayMix = 0.25f, delayTime = 0.32f, reverbMix = 0.2f)
        )
        TrackType.SYNTH_BASS -> Track(
            Ids.next(), "Bass", type, color,
            synth = SynthParams(Waveform.SQUARE, 0.003f, 0.18f, 0.5f, 0.08f, 0.42f, 0.35f, 0f)
        )
        TrackType.PAD -> Track(
            Ids.next(), "Pad", type, color, volume = 0.6f,
            synth = SynthParams(Waveform.SAW, 0.45f, 0.6f, 0.75f, 0.9f, 0.5f, 0.1f, 0.6f, 0.6f),
            fx = FxParams(reverbMix = 0.45f)
        )
        TrackType.SAMPLER -> Track(
            Ids.next(), "Sampler", type, color,
            sampler = SamplerParams(sampleId = "builtin:808")
        )
    }
}
