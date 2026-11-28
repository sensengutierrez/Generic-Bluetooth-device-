package com.bench.bluetimpla.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bench.bluetimpla.SoundEngine
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MixerScreen(modifier: Modifier) {
    val s by SoundEngine.state.collectAsState()
    val sessions by SoundEngine.sessions.collectAsState()

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Timpla ng Sound", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Equalizer, bass, 3D at lakas ng tunog ng naka-connect na speaker/earbuds", color = Muted, fontSize = 13.sp)

        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sound effects", fontWeight = FontWeight.SemiBold)
                    Text(s.sessionLabel, color = Muted, fontSize = 12.sp)
                }
                Switch(checked = s.enabled, onCheckedChange = SoundEngine::setEnabled)
            }
            Text("Target audio", color = Muted, fontSize = 12.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = s.sessionId == 0, onClick = { SoundEngine.attach(0, "Global (lahat ng tunog)") }, label = { Text("Global") })
                sessions.forEach { p ->
                    val label = p.pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
                    FilterChip(selected = s.sessionId == p.id, onClick = { SoundEngine.attach(p.id, "$label (session ${p.id})") }, label = { Text(label) })
                }
            }
            if (sessions.isEmpty()) Text(
                "Tip: kung walang epekto ang Global sa phone mo, mag-play sa music app (Spotify, YT Music, VLC…). Lalabas dito ang app para direktang ma-timpla.",
                color = Muted, fontSize = 12.sp,
            )
            s.error?.let { Text(it, color = Warn, fontSize = 12.sp) }
        }

        Panel {
            SectionTitle("Volume", "Media volume ng phone (${s.volume}/${s.maxVolume})")
            Slider(
                value = s.volume.toFloat(), onValueChange = { SoundEngine.setVolume(it.roundToInt()) },
                valueRange = 0f..s.maxVolume.toFloat().coerceAtLeast(1f), steps = (s.maxVolume - 1).coerceAtLeast(0),
            )
        }

        Panel {
            SectionTitle("Presets")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (SoundEngine.presetNames + if (s.preset == "Custom") listOf("Custom") else emptyList()).forEach { p ->
                    FilterChip(selected = s.preset == p, onClick = { if (p != "Custom") SoundEngine.applyPreset(p) }, label = { Text(p) }, enabled = s.eqAvailable)
                }
            }
        }

        Panel {
            SectionTitle("Equalizer", if (s.eqAvailable) "${s.bands.size} bands · ±${s.maxLevel / 100} dB" else "Hindi available sa target na ito")
            if (s.eqAvailable) {
                Row(Modifier.fillMaxWidth().height(230.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    s.bands.forEach { b ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                            Text(String.format(Locale.US, "%+.0f", b.level / 100f), fontSize = 11.sp)
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                VerticalSlider(
                                    value = b.level.toFloat(),
                                    range = s.minLevel.toFloat()..s.maxLevel.toFloat(),
                                    onChange = { SoundEngine.setBand(b.index, it.roundToInt()) },
                                )
                            }
                            Text(hz(b.centerHz), fontSize = 11.sp, color = Muted)
                        }
                    }
                }
            }
        }

        Panel {
            SectionTitle("Bass Boost", if (s.bassAvailable) "${s.bass / 10}%" else "Hindi suportado")
            Slider(value = s.bass.toFloat(), onValueChange = { SoundEngine.setBass(it.roundToInt()) }, valueRange = 0f..1000f, enabled = s.bassAvailable)
            SectionTitle("3D / Surround", if (s.virtAvailable) "${s.virtualizer / 10}%" else "Hindi suportado (madalas earphones lang)")
            Slider(value = s.virtualizer.toFloat(), onValueChange = { SoundEngine.setVirtualizer(it.roundToInt()) }, valueRange = 0f..1000f, enabled = s.virtAvailable)
            SectionTitle("Loudness (extra lakas)", if (s.loudAvailable) String.format(Locale.US, "+%.1f dB", s.loudness / 100f) else "Hindi suportado")
            Slider(value = s.loudness.toFloat(), onValueChange = { SoundEngine.setLoudness(it.roundToInt()) }, valueRange = 0f..2000f, enabled = s.loudAvailable)
            Text("Ingat: sobrang loudness ay pwedeng mag-distort o makasira ng maliit na speaker.", color = Muted, fontSize = 11.sp)
        }
    }
}

private fun hz(v: Int) = if (v >= 1000) String.format(Locale.US, "%.1fk", v / 1000f).replace(".0k", "k") else "$v"

/** A Material slider rotated to vertical. */
@Composable
private fun VerticalSlider(value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Slider(
        value = value,
        onValueChange = onChange,
        valueRange = range,
        modifier = Modifier
            .graphicsLayer {
                rotationZ = 270f
                transformOrigin = TransformOrigin(0f, 0f)
            }
            .layout { measurable, constraints ->
                val placeable = measurable.measure(
                    Constraints(
                        minWidth = constraints.minHeight, maxWidth = constraints.maxHeight,
                        minHeight = constraints.minWidth, maxHeight = constraints.maxWidth,
                    ),
                )
                layout(placeable.height, placeable.width) { placeable.place(-placeable.width, 0) }
            },
    )
}
