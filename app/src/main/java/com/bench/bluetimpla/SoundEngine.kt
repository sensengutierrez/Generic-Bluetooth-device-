package com.bench.bluetimpla

import android.content.Context
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.ln
import kotlin.math.roundToInt

data class Band(val index: Short, val centerHz: Int, val level: Int)

data class MixState(
    val sessionId: Int = 0,
    val sessionLabel: String = "Global (lahat ng tunog)",
    val enabled: Boolean = true,
    val eqAvailable: Boolean = false,
    val bands: List<Band> = emptyList(),
    val minLevel: Int = -1500,
    val maxLevel: Int = 1500,
    val bass: Int = 0,           // 0..1000
    val bassAvailable: Boolean = false,
    val virtualizer: Int = 0,    // 0..1000
    val virtAvailable: Boolean = false,
    val loudness: Int = 0,       // 0..2000 millibels
    val loudAvailable: Boolean = false,
    val preset: String = "Flat",
    val volume: Int = 0,
    val maxVolume: Int = 15,
    val error: String? = null,
)

data class PlayerSession(val id: Int, val pkg: String)

/** Holds the audio effects (EQ, bass, 3D, loudness) attached to an audio session. */
object SoundEngine {
    val state = MutableStateFlow(MixState())
    val sessions = MutableStateFlow<List<PlayerSession>>(emptyList())

    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null
    private lateinit var audio: AudioManager
    private lateinit var appCtx: Context

    val presetNames = listOf("Flat", "Bass Boost", "Super Bass", "Vocal", "Rock", "Pop", "Treble", "Party", "Podcast")

    fun init(ctx: Context) {
        if (::appCtx.isInitialized) return
        appCtx = ctx.applicationContext
        audio = appCtx.getSystemService(AudioManager::class.java)
        refreshVolume()
        attach(0, "Global (lahat ng tunog)")
    }

    fun refreshVolume() {
        if (!::audio.isInitialized) return
        state.update {
            it.copy(
                volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
                maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            )
        }
    }

    fun setVolume(v: Int) {
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)
        refreshVolume()
    }

    fun attach(session: Int, label: String) {
        val prev = state.value
        release()
        val errors = mutableListOf<String>()
        val prio = 1000
        eq = runCatching { Equalizer(prio, session) }.onFailure { errors += "EQ" }.getOrNull()
        bass = runCatching { BassBoost(prio, session) }.onFailure { errors += "Bass" }.getOrNull()
        virt = runCatching { Virtualizer(prio, session) }.onFailure { errors += "3D" }.getOrNull()
        loud = runCatching { LoudnessEnhancer(session) }.onFailure { errors += "Loudness" }.getOrNull()

        val e = eq
        val bands = e?.let { q ->
            (0 until q.numberOfBands).map { i ->
                val b = i.toShort()
                Band(b, q.getCenterFreq(b) / 1000, q.getBandLevel(b).toInt())
            }
        } ?: emptyList()
        val range = e?.bandLevelRange
        state.value = prev.copy(
            sessionId = session,
            sessionLabel = label,
            eqAvailable = e != null,
            bands = bands,
            minLevel = range?.get(0)?.toInt() ?: -1500,
            maxLevel = range?.get(1)?.toInt() ?: 1500,
            bassAvailable = bass?.strengthSupported == true,
            virtAvailable = virt?.strengthSupported == true,
            loudAvailable = loud != null,
            error = if (errors.isEmpty()) null
            else "Hindi suportado ng phone sa session na ito: ${errors.joinToString()}. Subukan pumili ng music app sa itaas.",
        )
        // Re-apply the user's previous mix to the new session
        if (prev.bands.isNotEmpty()) applyPreset(prev.preset, keepCustom = prev.bands)
        setBass(prev.bass); setVirtualizer(prev.virtualizer); setLoudness(prev.loudness)
        setEnabled(prev.enabled)
    }

    fun setEnabled(on: Boolean) {
        listOfNotNull(eq, bass, virt, loud).forEach { runCatching { it.enabled = on } }
        state.update { it.copy(enabled = on) }
    }

    fun setBand(index: Short, level: Int) {
        runCatching { eq?.setBandLevel(index, level.toShort()) }
        state.update { s -> s.copy(preset = "Custom", bands = s.bands.map { if (it.index == index) it.copy(level = level) else it }) }
    }

    fun setBass(v: Int) {
        runCatching { bass?.setStrength(v.toShort()) }
        state.update { it.copy(bass = v) }
    }

    fun setVirtualizer(v: Int) {
        runCatching { virt?.setStrength(v.toShort()) }
        state.update { it.copy(virtualizer = v) }
    }

    fun setLoudness(mb: Int) {
        runCatching { loud?.setTargetGain(mb) }
        state.update { it.copy(loudness = mb) }
    }

    /** Gain curve in dB for a preset, as a function of frequency. */
    private fun curve(name: String, hz: Int): Double {
        val x = ln(hz.coerceAtLeast(20).toDouble()) // ~3 (20 Hz) .. ~9.9 (20 kHz)
        return when (name) {
            "Bass Boost" -> if (hz < 250) 6.0 else if (hz < 1000) 2.0 else 0.0
            "Super Bass" -> if (hz < 150) 10.0 else if (hz < 400) 6.0 else if (hz > 8000) 2.0 else 0.0
            "Vocal" -> if (hz in 800..4000) 5.0 else if (hz < 200) -2.0 else 1.0
            "Rock" -> if (hz < 200) 5.0 else if (hz in 400..2000) -1.0 else 4.0
            "Pop" -> if (hz in 500..3000) 3.0 else if (hz < 150) 2.0 else 0.0
            "Treble" -> ((x - 6.5) * 2.5).coerceIn(0.0, 8.0)
            "Party" -> if (hz < 200) 7.0 else if (hz > 6000) 5.0 else 1.0
            "Podcast" -> if (hz < 120) -6.0 else if (hz in 1500..5000) 4.0 else 0.0
            else -> 0.0
        }
    }

    fun applyPreset(name: String, keepCustom: List<Band>? = null) {
        val s = state.value
        val newBands = s.bands.map { b ->
            val level = if (name == "Custom" && keepCustom != null) {
                keepCustom.firstOrNull { it.index == b.index }?.level ?: 0
            } else (curve(name, b.centerHz) * 100).roundToInt()
            val clamped = level.coerceIn(s.minLevel, s.maxLevel)
            runCatching { eq?.setBandLevel(b.index, clamped.toShort()) }
            b.copy(level = clamped)
        }
        state.update { it.copy(bands = newBands, preset = name) }
    }

    fun addSession(id: Int, pkg: String) {
        sessions.update { (it.filterNot { s -> s.id == id } + PlayerSession(id, pkg)).takeLast(6) }
    }

    fun removeSession(id: Int) {
        sessions.update { it.filterNot { s -> s.id == id } }
        if (state.value.sessionId == id) attach(0, "Global (lahat ng tunog)")
    }

    /** Turns all effects off so the phone's sound goes back to normal. */
    fun shutdown() {
        setEnabled(false)
        release()
    }

    private fun release() {
        listOfNotNull(eq, bass, virt, loud).forEach { runCatching { it.release() } }
        eq = null; bass = null; virt = null; loud = null
    }
}
