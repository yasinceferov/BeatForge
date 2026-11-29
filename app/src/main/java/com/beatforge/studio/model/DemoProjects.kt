package com.beatforge.studio.model

/** Two built-in demo songs, so the app plays music right after install. */
object DemoProjects {

    val names = listOf("Demo: Trap / Hip-Hop Beat", "Demo: Electronic Synth")

    fun byName(name: String): Project? = when (name) {
        names[0] -> trap()
        names[1] -> electronic()
        else -> null
    }

    private fun clip(start: Int, length: Int, notes: List<Note>) = Clip(Ids.next(), start, length, notes)

    private fun drum(row: Int, steps: List<Int>, vel: Float = 0.85f) = steps.map { Note(row, it, 1, vel) }

    private fun chord(pitches: List<Int>, start: Int, length: Int, vel: Float = 0.6f) =
        pitches.map { Note(it, start, length, vel) }

    fun trap(): Project {
        // Two-bar drum pattern (32 steps)
        val drumNotes = buildList {
            addAll(drum(0, listOf(0, 7, 10, 16, 19, 27), 0.95f))
            addAll(drum(1, listOf(8, 24), 0.9f))
            addAll(drum(4, listOf(8, 24), 0.55f))
            val hats = (0 until 28 step 2).toList()
            hats.forEach { add(Note(2, it, 1, if (it % 4 == 0) 0.7f else 0.45f)) }
            (28 until 32).forEach { add(Note(2, it, 1, 0.35f + (it - 28) * 0.12f)) }
            addAll(drum(3, listOf(14), 0.5f))
        }
        val drums = defaultTrack(TrackType.DRUMS, 0).copy(
            name = "Trap Drums",
            clips = (0 until 4).map { clip(it * 32, 32, drumNotes) }
        )

        // 808 bass on the sampler (note 60 = sample root C)
        val bassNotes = listOf(
            Note(57, 0, 6, 0.9f), Note(57, 7, 3, 0.8f), Note(60, 10, 6, 0.85f),
            Note(53, 16, 6, 0.9f), Note(53, 23, 3, 0.8f), Note(55, 27, 5, 0.85f),
            Note(48, 32, 6, 0.9f), Note(48, 39, 3, 0.8f), Note(52, 42, 6, 0.85f),
            Note(55, 48, 6, 0.9f), Note(55, 55, 3, 0.8f), Note(59, 59, 5, 0.85f)
        )
        val bass808 = defaultTrack(TrackType.SAMPLER, 1).copy(
            name = "808 Bass",
            volume = 0.8f,
            sampler = SamplerParams(sampleId = "builtin:808", pitch = 0, fadeOut = 25f),
            clips = listOf(clip(0, 64, bassNotes), clip(64, 64, bassNotes))
        )

        val padNotes = chord(listOf(69, 72, 76), 0, 16) + chord(listOf(65, 69, 72), 16, 16) +
            chord(listOf(64, 67, 72), 32, 16) + chord(listOf(67, 71, 74), 48, 16)
        val pad = defaultTrack(TrackType.PAD, 2).copy(
            name = "Dark Pad", volume = 0.45f,
            clips = listOf(clip(0, 64, padNotes), clip(64, 64, padNotes))
        )

        val leadNotes = listOf(
            Note(81, 0, 2), Note(79, 3, 1), Note(76, 4, 2), Note(74, 6, 2), Note(76, 8, 4),
            Note(72, 14, 2), Note(77, 16, 3), Note(76, 19, 1), Note(74, 20, 4), Note(72, 26, 2),
            Note(76, 32, 2), Note(74, 35, 1), Note(72, 36, 4), Note(69, 42, 2),
            Note(71, 48, 2), Note(74, 51, 1), Note(79, 52, 4), Note(76, 58, 4)
        ).map { it.copy(velocity = 0.7f) }
        val lead = defaultTrack(TrackType.SYNTH_LEAD, 3).copy(
            name = "Bell Lead", volume = 0.5f,
            synth = SynthParams(Waveform.TRIANGLE, 0.002f, 0.35f, 0.25f, 0.4f, 0.8f, 0.1f, 0.2f),
            fx = FxParams(delayMix = 0.3f, delayTime = 0.32f, delayFeedback = 0.4f, reverbMix = 0.3f),
            clips = listOf(clip(64, 64, leadNotes))
        )

        return Project(
            name = names[0], bpm = 140, masterVolume = 0.85f,
            loopEnabled = true, loopStartBar = 0, loopEndBar = 8,
            tracks = listOf(drums, bass808, pad, lead)
        )
    }

    fun electronic(): Project {
        val drumNotes = buildList {
            addAll(drum(0, listOf(0, 4, 8, 12), 0.95f))
            addAll(drum(4, listOf(4, 12), 0.75f))
            addAll(drum(2, listOf(2, 6, 10, 14), 0.6f))
            addAll(drum(2, listOf(1, 3, 5, 7, 9, 11, 13, 15), 0.25f))
            addAll(drum(3, listOf(14), 0.35f))
        }
        val drums = defaultTrack(TrackType.DRUMS, 0).copy(
            name = "House Drums",
            clips = (0 until 8).map { clip(it * 16, 16, drumNotes) }
        )

        // Progression: Fm - Db - Ab - Eb (one bar each)
        val roots = listOf(41, 37, 44, 39)
        val bassNotes = roots.flatMapIndexed { bar, r ->
            listOf(2, 6, 10, 14).map { s -> Note(r, bar * 16 + s, 2, 0.85f) }
        }
        val bass = defaultTrack(TrackType.SYNTH_BASS, 1).copy(
            name = "Offbeat Bass", volume = 0.75f,
            synth = SynthParams(Waveform.SAW, 0.002f, 0.15f, 0.4f, 0.06f, 0.38f, 0.45f, 0.1f),
            clips = listOf(clip(0, 64, bassNotes), clip(64, 64, bassNotes))
        )

        val chords = listOf(listOf(65, 68, 72), listOf(61, 65, 68), listOf(63, 68, 72), listOf(63, 67, 70))
        val padNotes = chords.flatMapIndexed { bar, c -> chord(c, bar * 16, 16, 0.55f) }
        val pad = defaultTrack(TrackType.PAD, 2).copy(
            name = "Warm Pad", volume = 0.5f,
            clips = listOf(clip(0, 64, padNotes), clip(64, 64, padNotes))
        )

        val arpNotes = chords.flatMapIndexed { bar, c ->
            val seq = listOf(c[0] + 12, c[1] + 12, c[2] + 12, c[1] + 12)
            (0 until 16).map { s -> Note(seq[s % 4], bar * 16 + s, 1, if (s % 4 == 0) 0.75f else 0.55f) }
        }
        val arp = defaultTrack(TrackType.SYNTH_LEAD, 3).copy(
            name = "Arp Lead", volume = 0.42f,
            synth = SynthParams(Waveform.SQUARE, 0.002f, 0.12f, 0.2f, 0.12f, 0.62f, 0.3f, 0.15f),
            fx = FxParams(delayMix = 0.35f, delayTime = 0.363f, delayFeedback = 0.45f, reverbMix = 0.25f),
            clips = listOf(clip(64, 64, arpNotes))
        )

        return Project(
            name = names[1], bpm = 124, masterVolume = 0.85f,
            loopEnabled = true, loopStartBar = 0, loopEndBar = 8,
            tracks = listOf(drums, bass, pad, arp)
        )
    }
}
