package com.beatforge.studio.model

import org.json.JSONArray
import org.json.JSONObject

/** JSON (de)serialization of the whole project using the platform org.json API. */
object ProjectSerializer {

    fun toJson(p: Project): String = projectToJson(p).toString(2)

    fun fromJson(text: String): Project = projectFromJson(JSONObject(text))

    fun projectToJson(p: Project): JSONObject = JSONObject().apply {
        put("format", "beatforge-project")
        put("version", 1)
        put("name", p.name)
        put("bpm", p.bpm)
        put("masterVolume", p.masterVolume.toDouble())
        put("loopEnabled", p.loopEnabled)
        put("loopStartBar", p.loopStartBar)
        put("loopEndBar", p.loopEndBar)
        put("tracks", JSONArray().apply { p.tracks.forEach { put(trackToJson(it)) } })
    }

    fun projectFromJson(o: JSONObject): Project {
        val tracksArr = o.optJSONArray("tracks") ?: JSONArray()
        val tracks = (0 until tracksArr.length()).map { trackFromJson(tracksArr.getJSONObject(it)) }
        return Project(
            name = o.optString("name", "Untitled"),
            bpm = o.optInt("bpm", 120).coerceIn(60, 200),
            masterVolume = o.optDouble("masterVolume", 0.85).toFloat(),
            loopEnabled = o.optBoolean("loopEnabled", true),
            loopStartBar = o.optInt("loopStartBar", 0),
            loopEndBar = o.optInt("loopEndBar", 4),
            tracks = tracks
        )
    }

    private fun trackToJson(t: Track): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("name", t.name)
        put("type", t.type.name)
        put("color", t.color)
        put("volume", t.volume.toDouble())
        put("pan", t.pan.toDouble())
        put("mute", t.mute)
        put("solo", t.solo)
        put("synth", synthToJson(t.synth))
        put("sampler", samplerToJson(t.sampler))
        put("fx", fxToJson(t.fx))
        put("drumSamples", JSONArray().apply { t.drumSamples.forEach { put(it) } })
        put("clips", JSONArray().apply { t.clips.forEach { put(clipToJson(it)) } })
    }

    private fun trackFromJson(o: JSONObject): Track {
        val clipsArr = o.optJSONArray("clips") ?: JSONArray()
        val drumArr = o.optJSONArray("drumSamples")
        val drums = if (drumArr == null) DrumRows.defaultSamples else
            (0 until DrumRows.COUNT).map { i ->
                if (i < drumArr.length()) drumArr.getString(i) else DrumRows.defaultSamples[i]
            }
        return Track(
            id = o.optLong("id", Ids.next()),
            name = o.optString("name", "Track"),
            type = runCatching { TrackType.valueOf(o.getString("type")) }.getOrDefault(TrackType.SYNTH_LEAD),
            color = o.optLong("color", 0xFFFF7A00),
            volume = o.optDouble("volume", 0.8).toFloat(),
            pan = o.optDouble("pan", 0.0).toFloat(),
            mute = o.optBoolean("mute", false),
            solo = o.optBoolean("solo", false),
            synth = o.optJSONObject("synth")?.let { synthFromJson(it) } ?: SynthParams(),
            sampler = o.optJSONObject("sampler")?.let { samplerFromJson(it) } ?: SamplerParams(),
            fx = o.optJSONObject("fx")?.let { fxFromJson(it) } ?: FxParams(),
            drumSamples = drums,
            clips = (0 until clipsArr.length()).map { clipFromJson(clipsArr.getJSONObject(it)) }
        )
    }

    private fun clipToJson(c: Clip): JSONObject = JSONObject().apply {
        put("id", c.id)
        put("start", c.start)
        put("length", c.length)
        put("notes", JSONArray().apply {
            c.notes.forEach { n ->
                put(JSONObject().apply {
                    put("p", n.pitch); put("s", n.start); put("l", n.length); put("v", n.velocity.toDouble())
                })
            }
        })
    }

    private fun clipFromJson(o: JSONObject): Clip {
        val arr = o.optJSONArray("notes") ?: JSONArray()
        val notes = (0 until arr.length()).map {
            val n = arr.getJSONObject(it)
            Note(n.getInt("p"), n.getInt("s"), n.optInt("l", 1).coerceAtLeast(1), n.optDouble("v", 0.8).toFloat())
        }
        return Clip(o.optLong("id", Ids.next()), o.getInt("start"), o.optInt("length", 16).coerceAtLeast(1), notes)
    }

    fun synthToJson(s: SynthParams): JSONObject = JSONObject().apply {
        put("waveform", s.waveform.name)
        put("attack", s.attack.toDouble())
        put("decay", s.decay.toDouble())
        put("sustain", s.sustain.toDouble())
        put("release", s.release.toDouble())
        put("cutoff", s.cutoff.toDouble())
        put("resonance", s.resonance.toDouble())
        put("detune", s.detune.toDouble())
        put("gain", s.gain.toDouble())
    }

    fun synthFromJson(o: JSONObject): SynthParams = SynthParams(
        waveform = runCatching { Waveform.valueOf(o.getString("waveform")) }.getOrDefault(Waveform.SAW),
        attack = o.optDouble("attack", 0.01).toFloat(),
        decay = o.optDouble("decay", 0.25).toFloat(),
        sustain = o.optDouble("sustain", 0.6).toFloat(),
        release = o.optDouble("release", 0.25).toFloat(),
        cutoff = o.optDouble("cutoff", 0.75).toFloat(),
        resonance = o.optDouble("resonance", 0.2).toFloat(),
        detune = o.optDouble("detune", 0.0).toFloat(),
        gain = o.optDouble("gain", 0.8).toFloat()
    )

    fun samplerToJson(s: SamplerParams): JSONObject = JSONObject().apply {
        put("sampleId", s.sampleId ?: JSONObject.NULL)
        put("pitch", s.pitch)
        put("start", s.start.toDouble())
        put("end", s.end.toDouble())
        put("fadeIn", s.fadeIn.toDouble())
        put("fadeOut", s.fadeOut.toDouble())
        put("reverse", s.reverse)
    }

    fun samplerFromJson(o: JSONObject): SamplerParams = SamplerParams(
        sampleId = if (o.isNull("sampleId")) null else o.optString("sampleId"),
        pitch = o.optInt("pitch", 0).coerceIn(-12, 12),
        start = o.optDouble("start", 0.0).toFloat(),
        end = o.optDouble("end", 1.0).toFloat(),
        fadeIn = o.optDouble("fadeIn", 2.0).toFloat(),
        fadeOut = o.optDouble("fadeOut", 10.0).toFloat(),
        reverse = o.optBoolean("reverse", false)
    )

    fun fxToJson(f: FxParams): JSONObject = JSONObject().apply {
        put("delayMix", f.delayMix.toDouble())
        put("delayTime", f.delayTime.toDouble())
        put("delayFeedback", f.delayFeedback.toDouble())
        put("reverbMix", f.reverbMix.toDouble())
    }

    fun fxFromJson(o: JSONObject): FxParams = FxParams(
        delayMix = o.optDouble("delayMix", 0.0).toFloat(),
        delayTime = o.optDouble("delayTime", 0.375).toFloat(),
        delayFeedback = o.optDouble("delayFeedback", 0.35).toFloat(),
        reverbMix = o.optDouble("reverbMix", 0.0).toFloat()
    )

    fun presetToJson(p: Preset): JSONObject = JSONObject().apply {
        put("name", p.name)
        put("synth", synthToJson(p.synth))
        put("sampler", samplerToJson(p.sampler))
        put("fx", fxToJson(p.fx))
    }

    fun presetFromJson(o: JSONObject): Preset = Preset(
        name = o.optString("name", "Preset"),
        synth = o.optJSONObject("synth")?.let { synthFromJson(it) } ?: SynthParams(),
        sampler = o.optJSONObject("sampler")?.let { samplerFromJson(it) } ?: SamplerParams(),
        fx = o.optJSONObject("fx")?.let { fxFromJson(it) } ?: FxParams()
    )
}
