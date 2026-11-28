package com.bench.bluetimpla.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bench.bluetimpla.BuildConfig
import com.bench.bluetimpla.Release
import com.bench.bluetimpla.UpdateState
import com.bench.bluetimpla.Updater

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(themeMode: ThemeMode, onTheme: (ThemeMode) -> Unit, onCheckUpdate: () -> Unit, onExit: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val dark = isDark(themeMode)
    TopAppBar(
        title = { Text("BlueTimpla", fontWeight = FontWeight.Bold) },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        actions = {
            // Quick dark/light switch
            TextButton(onClick = { onTheme(if (dark) ThemeMode.LIGHT else ThemeMode.DARK) }) {
                Text(if (dark) "☀️" else "🌙", fontSize = 18.sp)
            }
            TextButton(onClick = onExit) { Text("Exit") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Menu") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    Text("Theme", fontSize = 12.sp, color = Muted, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
                    ThemeMode.entries.forEach { m ->
                        DropdownMenuItem(
                            text = { Text((if (m == themeMode) "✓ " else "    ") + m.label) },
                            onClick = { onTheme(m); menu = false },
                        )
                    }
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Check for update") }, onClick = { onCheckUpdate(); menu = false })
                    DropdownMenuItem(text = { Text("Version ${BuildConfig.VERSION_NAME}", color = Muted) }, onClick = { menu = false })
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text("Exit", color = Bad) }, onClick = { onExit(); menu = false })
                }
            }
        },
    )
}

@Composable
fun ExitDialog(onDismiss: () -> Unit, onExit: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exit BlueTimpla?") },
        text = { Text("Isasara ang app at babalik sa normal ang sound (mawawala ang EQ/bass habang sarado).") },
        confirmButton = { Button(onClick = onExit) { Text("Exit") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Shows when a newer version is on GitHub, while downloading, and update check results. */
@Composable
fun UpdateDialog(onUpdate: (Release) -> Unit) {
    val st by Updater.state.collectAsState()
    val close = { Updater.state.value = UpdateState.Idle }
    when (val s = st) {
        is UpdateState.Available -> AlertDialog(
            onDismissRequest = close,
            title = { Text("May bagong version! v${s.release.version}") },
            text = {
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    Text("Ikaw ngayon: v${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 13.sp)
                    if (s.release.notes.isNotBlank()) Text(s.release.notes, fontSize = 13.sp)
                }
            },
            confirmButton = { Button(onClick = { onUpdate(s.release) }) { Text("Update") } },
            dismissButton = { TextButton(onClick = close) { Text("Mamaya na") } },
        )
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Dina-download v${s.release.version}…") },
            text = { LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {},
        )
        UpdateState.Checking -> {}
        UpdateState.UpToDate -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Updated ka na") },
            text = { Text("Pinakabagong version na ang v${BuildConfig.VERSION_NAME}.") },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
        )
        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = close,
            title = { Text("Update") },
            text = { Text(s.message) },
            confirmButton = { TextButton(onClick = close) { Text("OK") } },
        )
        UpdateState.Idle -> {}
    }
}
