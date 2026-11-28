package com.bench.bluetimpla

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.Visualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Levels(
    val spectrum: FloatArray = FloatArray(BANDS),   // 0..1 per log band
    val wave: FloatArray = FloatArray(0),           // -1..1
    val rmsDb: Float = -90f,
    val peakDb: Float = -90f,
    val dominantHz: Int = 0,
    val bassPct: Int = 0,
    val midPct: Int = 0,
    val treblePct: Int = 0,
    val time: Long = 0L,
) {
    companion object { const val BANDS = 32 }
}

/** Live audio analysis using android.media.audiofx.Visualizer on the output mix. */
object Analyzer {
    val levels = MutableStateFlow(Levels())
    val running = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    private var vis: Visualizer? = null
    private val smooth = FloatArray(Levels.BANDS)
    private var lastWave = FloatArray(0)
    private var rms = -90f
    private var peak = -90f
    // Smoothed so the bass/mids/treble meters don't jump around every frame
    private var bassS = 0.0
    private var midS = 0.0
    private var trebS = 0.0
    private var peakHold = -90f

    fun start(session: Int) {
        stop()
        try {
            val v = Visualizer(session)
            v.enabled = false
            v.captureSize = Visualizer.getCaptureSizeRange()[1]
            val rate = Visualizer.getMaxCaptureRate()
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(vz: Visualizer, wf: ByteArray, sr: Int) = onWave(wf)
                override fun onFftDataCapture(vz: Visualizer, fft: ByteArray, sr: Int) = onFft(fft, sr)
            }, rate, true, true)
            v.enabled = true
            vis = v
            running.value = true
            error.value = null
        } catch (e: Throwable) {
            error.value = "Hindi ma-start ang analyser (${e.javaClass.simpleName}). Payagan ang Microphone permission; ginagamit lang ito para mabasa ang tunog ng phone."
            running.value = false
        }
    }

    fun stop() {
        runCatching { vis?.enabled = false; vis?.release() }
        vis = null
        running.value = false
    }

    private fun onWave(wf: ByteArray) {
        // 8-bit unsigned PCM
        var sum = 0.0
        var pk = 0.0
        val out = FloatArray(wf.size)
        for (i in wf.indices) {
            val s = ((wf[i].toInt() and 0xff) - 128) / 128.0
            out[i] = s.toFloat()
            sum += s * s
            pk = max(pk, kotlin.math.abs(s))
        }
        rms = (20 * log10(sqrt(sum / wf.size).coerceAtLeast(1e-5))).toFloat()
        peak = (20 * log10(pk.coerceAtLeast(1e-5))).toFloat()
        lastWave = out
    }

    private fun onFft(fft: ByteArray, samplingMilliHz: Int) {
        val n = fft.size / 2
        if (n < 2) return
        val sr = samplingMilliHz / 1000.0
        val binHz = sr / 2 / n
        val mags = FloatArray(n)
        mags[0] = kotlin.math.abs(fft[0].toFloat())
        for (k in 1 until n) mags[k] = hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())

        var domK = 1
        for (k in 2 until n) if (mags[k] > mags[domK]) domK = k

        var bassE = 0.0; var midE = 0.0; var trebE = 0.0
        for (k in 1 until n) {
            val hz = k * binHz
            val e = (mags[k] * mags[k]).toDouble()
            when {
                hz < 250 -> bassE += e
                hz < 4000 -> midE += e
                else -> trebE += e
            }
        }
        val total = (bassE + midE + trebE).coerceAtLeast(1e-9)
        val a = 0.15
        bassS += a * (bassE / total * 100 - bassS)
        midS += a * (midE / total * 100 - midS)
        trebS += a * (trebE / total * 100 - trebS)
        // Peak hold: jumps up instantly, falls back slowly
        peakHold = if (peak > peakHold) peak else peakHold - 0.5f

        // Log-spaced bands 40 Hz .. 16 kHz
        val lo = 40.0; val hi = minOf(16000.0, sr / 2)
        for (b in 0 until Levels.BANDS) {
            val f0 = lo * (hi / lo).pow(b.toDouble() / Levels.BANDS)
            val f1 = lo * (hi / lo).pow((b + 1).toDouble() / Levels.BANDS)
            val k0 = (f0 / binHz).toInt().coerceIn(1, n - 1)
            val k1 = (f1 / binHz).toInt().coerceIn(k0, n - 1)
            var m = 0f
            for (k in k0..k1) m = max(m, mags[k])
            val db = 20 * log10(m.coerceAtLeast(0.5f) / 128f)       // ~ -48..0
            val norm = ((db + 48f) / 48f).coerceIn(0f, 1f)
            smooth[b] = if (norm > smooth[b]) norm else smooth[b] * 0.85f + norm * 0.15f
        }

        levels.value = Levels(
            spectrum = smooth.copyOf(),
            wave = lastWave,
            rmsDb = rms,
            peakDb = peakHold,
            dominantHz = if (mags[domK] > 2f) (domK * binHz).toInt() else 0,
            bassPct = bassS.toInt(),
            midPct = midS.toInt(),
            treblePct = trebS.toInt(),
            time = System.currentTimeMillis(),
        )
        if (vis != null) running.value = true
    }
}

/** Test tone for checking each speaker / earbud (left, right, both) and frequency response. */
object ToneGen {
    val playing = MutableStateFlow(false)
    @Volatile var freq = 440.0
    @Volatile var pan = 0f      // -1 left, 0 both, 1 right
    @Volatile var sweep = false
    private var thread: Thread? = null
    var sessionId = 0
        private set

    fun start() {
        if (playing.value) return
        val sr = 44100
        val buf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(sr).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(buf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        sessionId = track.audioSessionId
        playing.value = true
        thread = Thread {
            val frames = 1024
            val data = ShortArray(frames * 2)
            var phase = 0.0
            var sweepHz = 20.0
            track.play()
            while (playing.value) {
                for (i in 0 until frames) {
                    val f = if (sweep) sweepHz else freq
                    if (sweep) { sweepHz *= 1.0000522; if (sweepHz > 20000) sweepHz = 20.0 } // 20 Hz to 20 kHz in about 3 seconds
                    phase += 2 * PI * f / sr
                    if (phase > 2 * PI) phase -= 2 * PI
                    val s = sin(phase) * 0.4
                    val l = if (pan > 0) s * (1 - pan) else s
                    val r = if (pan < 0) s * (1 + pan) else s
                    data[2 * i] = (l * Short.MAX_VALUE).toInt().toShort()
                    data[2 * i + 1] = (r * Short.MAX_VALUE).toInt().toShort()
                }
                track.write(data, 0, data.size)
            }
            runCatching { track.stop(); track.release() }
        }.apply { start() }
    }

    fun stop() { playing.value = false; thread = null }
}
