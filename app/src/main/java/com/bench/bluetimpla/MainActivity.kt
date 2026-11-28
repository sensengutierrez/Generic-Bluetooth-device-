package com.bench.bluetimpla

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.bench.bluetimpla.ui.AppTopBar
import com.bench.bluetimpla.ui.ExitDialog
import com.bench.bluetimpla.ui.ThemeMode
import com.bench.bluetimpla.ui.UpdateDialog
import com.bench.bluetimpla.ui.isDark
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.bench.bluetimpla.ui.AnalyzerScreen
import com.bench.bluetimpla.ui.AppTheme
import com.bench.bluetimpla.ui.DevicesScreen
import com.bench.bluetimpla.ui.MixerScreen

class MainActivity : ComponentActivity() {
    lateinit var bt: BtManager
        private set
    private val sessionReceiver = SessionReceiver()

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        bt.refresh()
    }
    private val enableLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        bt.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bt = BtManager(this)
        bt.start()
        SoundEngine.init(this)
        ContextCompat.registerReceiver(
            this, sessionReceiver,
            android.content.IntentFilter().apply {
                addAction(AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                addAction(AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION)
            },
            ContextCompat.RECEIVER_EXPORTED,
        )
        askPermissions()

        lifecycleScope.launch { Updater.check(silent = true) }

        setContent {
            var themeMode by remember { mutableStateOf(loadTheme()) }
            val dark = isDark(themeMode)
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                )
            }
            AppTheme(themeMode) {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                var askExit by remember { mutableStateOf(false) }
                val msg by bt.message.collectAsState()
                LaunchedEffect(msg) {
                    msg?.let { Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show(); bt.message.value = null }
                }
                UpdateDialog(
                    onUpdate = { r -> lifecycleScope.launch { Updater.downloadAndInstall(this@MainActivity, r) } },
                )
                if (askExit) ExitDialog(onDismiss = { askExit = false }, onExit = ::exitApp)
                Scaffold(
                    topBar = {
                        AppTopBar(
                            themeMode = themeMode,
                            onTheme = { themeMode = it; saveTheme(it) },
                            onCheckUpdate = { lifecycleScope.launch { Updater.check(silent = false) } },
                            onExit = { askExit = true },
                        )
                    },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Home, null) }, label = { Text("Devices") })
                            NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Filled.Settings, null) }, label = { Text("Timpla") })
                            NavigationBarItem(tab == 2, { tab = 2 }, { Icon(Icons.Filled.Info, null) }, label = { Text("Analyse") })
                        }
                    },
                ) { pad ->
                    val m = Modifier.padding(pad)
                    when (tab) {
                        0 -> DevicesScreen(bt, m, onToggle = ::toggleBluetooth, onSettings = ::openBtSettings)
                        1 -> MixerScreen(m)
                        else -> AnalyzerScreen(bt, m, onNeedMic = ::askPermissions)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        SoundEngine.refreshVolume()
        bt.refresh()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(sessionReceiver) }
        bt.stop()
        Analyzer.stop()
        ToneGen.stop()
        super.onDestroy()
    }

    private fun loadTheme(): ThemeMode =
        runCatching { ThemeMode.valueOf(getSharedPreferences("app", MODE_PRIVATE).getString("theme", "DARK")!!) }
            .getOrDefault(ThemeMode.DARK)

    private fun saveTheme(m: ThemeMode) = getSharedPreferences("app", MODE_PRIVATE).edit().putString("theme", m.name).apply()

    /** Stops everything (scan, analyser, test tone, sound effects) and closes the app. */
    private fun exitApp() {
        bt.stopScan()
        Analyzer.stop()
        ToneGen.stop()
        SoundEngine.shutdown()
        finishAndRemoveTask()
        android.os.Handler(mainLooper).postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 300)
    }

    fun askPermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= 31) {
                add(Manifest.permission.BLUETOOTH_CONNECT); add(Manifest.permission.BLUETOOTH_SCAN)
            } else add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.RECORD_AUDIO)
        }
        permLauncher.launch(perms.toTypedArray())
    }

    private fun toggleBluetooth(on: Boolean) {
        if (bt.setEnabled(on)) {
            // Some phones (e.g. MIUI/HyperOS) accept the call but ignore it.
            // If Bluetooth hasn't started changing after 1.5 s, open Settings.
            window.decorView.postDelayed({
                val st = bt.adapter?.state
                val changing = if (on) st == BluetoothAdapter.STATE_ON || st == BluetoothAdapter.STATE_TURNING_ON
                else st == BluetoothAdapter.STATE_OFF || st == BluetoothAdapter.STATE_TURNING_OFF
                if (!changing) {
                    Toast.makeText(this, "Hindi pinayagan ng phone. I-${if (on) "on" else "off"} dito sa Settings.", Toast.LENGTH_LONG).show()
                    openBtSettings()
                }
            }, 1500)
            return
        }
        if (on) {
            runCatching { enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                .onFailure { openBtSettings() }
        } else {
            Toast.makeText(this, "Sa Android 13+, sa Settings lang pwede i-off ang Bluetooth. Binubuksan ko na.", Toast.LENGTH_LONG).show()
            openBtSettings()
        }
    }

    /** Opens the phone's Bluetooth settings, falling back to the main Settings screen. */
    fun openBtSettings() {
        val tries = listOf(
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
            Intent("android.settings.panel.action.BLUETOOTH"),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (i in tries) {
            val ok = runCatching { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
            if (ok) return
        }
        Toast.makeText(this, "Hindi mabuksan ang Settings. Buksan mo nang manual ang Bluetooth settings.", Toast.LENGTH_LONG).show()
    }
}
