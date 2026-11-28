package com.bench.bluetimpla.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Accent = Color(0xFF38BDF8)
val Accent2 = Color(0xFFA78BFA)
val Good = Color(0xFF34D399)
val Warn = Color(0xFFFBBF24)
val Bad = Color(0xFFF87171)
val Muted = Color(0xFF94A3B8)

enum class ThemeMode(val label: String) { SYSTEM("Auto (sunod sa phone)"), LIGHT("Light"), DARK("Dark") }

private val darkScheme = darkColorScheme(
    primary = Accent,
    onPrimary = Color(0xFF0B1020),
    secondary = Accent2,
    background = Color(0xFF0B1020),
    surface = Color(0xFF0B1020),
    surfaceVariant = Color(0xFF151C33),
    surfaceContainer = Color(0xFF111831),
    onSurface = Color(0xFFE2E8F0),
    onSurfaceVariant = Muted,
)

private val lightScheme = lightColorScheme(
    primary = Color(0xFF0369A1),
    onPrimary = Color.White,
    secondary = Color(0xFF7C3AED),
    background = Color(0xFFF1F5F9),
    surface = Color(0xFFF1F5F9),
    surfaceVariant = Color.White,
    surfaceContainer = Color(0xFFE2E8F0),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
)

@Composable
fun isDark(mode: ThemeMode) = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun AppTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val scheme = if (isDark(mode)) darkScheme else lightScheme
    MaterialTheme(colorScheme = scheme) {
        Surface(color = scheme.background, content = content)
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun SectionTitle(text: String, sub: String? = null) {
    Column {
        Text(text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        if (sub != null) Text(sub, fontSize = 13.sp, color = Muted)
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.width(110.dp))
        Spacer(Modifier.width(8.dp))
        Text(value, fontSize = 13.sp, color = valueColor, modifier = Modifier.weight(1f))
    }
}
