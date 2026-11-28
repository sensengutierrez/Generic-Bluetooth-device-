package com.bench.bluetimpla.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.bench.bluetimpla.Analyzer
import com.bench.bluetimpla.BtManager
import com.bench.bluetimpla.SoundEngine
import com.bench.bluetimpla.ToneGen
import java.util.Locale
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

@Composable
fun AnalyzerScreen(bt: BtManager, modifier: Modifier, onNeedMic: () -> Unit) {
    val ctx = LocalContext.current
    val lv by Analyzer.levels.collectAsState()
    val running by Analyzer.running.collectAsState()
    val err by Analyzer.error.collectAsState()
    val devices by bt.devices.collectAsState()
    val mix by SoundEngine.state.collectAsState()
    val toneOn by ToneGen.playing.collectAsState()
    val connected = devices.values.filter { it.audioConnected || it.connected }
    // Refresh the current output whenever the device list changes
    val output = remember(devices) { com.bench.bluetimpla.DeviceKinds.currentOutput(ctx) }

    DisposableEffect(Unit) { onDispose { Analyzer.stop() } }

    fun startAnalyser() {
        val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!ok) onNeedMic() else Analyzer.start(mix.sessionId)
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Analyse", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Tingnan ang tunog na lumalabas at ang status ng device", color = Muted, fontSize = 13.sp)

        Panel {
            SectionTitle("Saan lumalabas ang tunog ngayon")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(output.first, fontSize = 26.sp)
                Text(output.second, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 12.dp))
            }
            SectionTitle("Naka-connect na device")
            if (connected.isEmpty()) Text("Walang naka-connect na Bluetooth.", color = Muted, fontSize = 13.sp)
            connected.forEach { d ->
                val k = d.kind
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(k.icon, fontSize = 26.sp)
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(d.displayName, fontWeight = FontWeight.SemiBold)
                        Text(
                            listOfNotNull(k.label, d.battery?.let { "Battery $it%" }, d.rssi?.let { "$it dBm" }).joinToString(" · "),
                            color = Muted, fontSize = 12.sp,
                        )
                        Text("Nalaman sa: ${k.reason}", color = Muted, fontSize = 11.sp)
                        if (k.features.isNotEmpty()) Text(k.features.joinToString(" · "), fontSize = 11.sp)
                    }
                    SignalBars(d.rssi)
                }
            }
        }

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SectionTitle("Spectrum", "Mag-play ng music, tapos pindutin ang Start")
                }
                if (running) OutlinedButton(onClick = { Analyzer.stop() }) { Text("Stop") }
                else Button(onClick = ::startAnalyser) { Text("Start") }
            }
            err?.let { Text(it, color = Warn, fontSize = 12.sp) }
            Spectrum(lv.spectrum, Modifier.fillMaxWidth().height(160.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf("40", "150", "500", "2k", "6k", "16k").forEach { Text(it, fontSize = 10.sp, color = Muted) }
            }
            Wave(lv.wave, Modifier.fillMaxWidth().height(70.dp))
        }

        // Data counts as live if a frame arrived in the last second
        val live = running || System.currentTimeMillis() - lv.time < 1000
        val clipping = live && lv.peakDb > -1f
        Panel {
            SectionTitle("Readings")
            InfoRow("Level (RMS)", if (live) String.format(Locale.US, "%.1f dBFS", lv.rmsDb) else "—")
            InfoRow("Peak", if (live) String.format(Locale.US, "%.1f dBFS", lv.peakDb) else "—", if (clipping) Bad else androidx.compose.ui.graphics.Color.Unspecified)
            InfoRow("Dominant freq", if (live && lv.dominantHz > 0) "${lv.dominantHz} Hz" else "—")
            Meter("Bass", lv.bassPct, Accent2)
            Meter("Mids", lv.midPct, Accent)
            Meter("Treble", lv.treblePct, Good)
            // Fixed-height lines so the boxes below never jump while reading
            Text(
                if (clipping) "Clipping! Babaan ang loudness/bass para hindi mag-distort." else "",
                color = Bad, fontSize = 12.sp, minLines = 1, maxLines = 1,
            )
            Text(
                if (live) balanceAdvice(lv.bassPct, lv.midPct, lv.treblePct) else "Pindutin ang Start sa taas para mag-analyse.",
                color = Muted, fontSize = 12.sp, minLines = 2, maxLines = 2,
            )
        }

        TonePanel(toneOn)
    }
}

private fun balanceAdvice(b: Int, m: Int, t: Int): String = when {
    b + m + t == 0 -> "Walang tunog na nade-detect."
    b > 70 -> "Sobrang bass-heavy. Kung malabo ang boses, subukan ang preset na Vocal."
    t > 35 -> "Matinis ang tunog. Babaan ang high bands o gamitin ang Bass Boost."
    m > 75 -> "Mid-heavy (boses). Para sa mas buo, dagdagan ng konting bass."
    else -> "Balanced ang timpla."
}

@Composable
private fun Meter(label: String, pct: Int, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = Muted, modifier = Modifier.padding(end = 8.dp).fillMaxWidth(0.18f))
        LinearProgressIndicator(
            progress = { pct / 100f }, color = color, modifier = Modifier.weight(1f).height(8.dp), strokeCap = StrokeCap.Round,
            gapSize = 0.dp, drawStopIndicator = {},
        )
        Text("$pct%", fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.padding(start = 8.dp).width(36.dp))
    }
}

@Composable
private fun TonePanel(on: Boolean) {
    var freq by remember { mutableFloatStateOf(ln(440f)) }
    var pan by remember { mutableStateOf(0f) }
    var sweep by remember { mutableStateOf(false) }
    val hz = exp(freq).roundToInt()
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { SectionTitle("Speaker test", "Test tone para i-check ang left/right at bass/treble") }
            if (on) OutlinedButton(onClick = { ToneGen.stop() }) { Text("Stop") }
            else Button(onClick = { ToneGen.freq = hz.toDouble(); ToneGen.pan = pan; ToneGen.sweep = sweep; ToneGen.start() }) { Text("Play") }
        }
        Text("Volume ingat: magsimula sa mahina.", color = Warn, fontSize = 11.sp)
        Text(if (sweep) "Sweep 20 Hz → 20 kHz" else "Frequency: $hz Hz", fontSize = 13.sp, maxLines = 1)
        Slider(
            value = freq, valueRange = ln(20f)..ln(20000f), enabled = !sweep,
            onValueChange = { freq = it; ToneGen.freq = exp(it).toDouble() },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Left" to -1f, "Both" to 0f, "Right" to 1f).forEach { (l, v) ->
                FilterChip(selected = pan == v, onClick = { pan = v; ToneGen.pan = v }, label = { Text(l) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Frequency sweep", fontSize = 13.sp, modifier = Modifier.weight(1f))
            Switch(checked = sweep, onCheckedChange = { sweep = it; ToneGen.sweep = it })
        }
    }
}

@Composable
private fun Spectrum(data: FloatArray, modifier: Modifier) {
    Canvas(modifier) {
        val n = data.size
        if (n == 0) return@Canvas
        val gap = 3.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val brush = Brush.verticalGradient(listOf(Accent2, Accent, Good), startY = 0f, endY = size.height)
        for (i in 0 until n) {
            val h = (data[i].coerceIn(0f, 1f) * size.height).coerceAtLeast(2.dp.toPx())
            drawRoundRect(
                brush = brush,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
    }
}

@Composable
private fun Wave(data: FloatArray, modifier: Modifier) {
    Canvas(modifier) {
        val mid = size.height / 2
        if (data.isEmpty()) {
            drawLine(Muted, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx()); return@Canvas
        }
        val step = (data.size / 256).coerceAtLeast(1)
        val pts = data.size / step
        val p = Path()
        for (i in 0 until pts) {
            val x = i * size.width / (pts - 1).coerceAtLeast(1)
            val y = mid - data[i * step] * mid
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        drawPath(p, Accent, style = Stroke(1.5.dp.toPx()))
    }
}
