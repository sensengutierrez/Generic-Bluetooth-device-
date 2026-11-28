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

        setContent {
            AppTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val msg by bt.message.collectAsState()
                LaunchedEffect(msg) {
                    msg?.let { Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show(); bt.message.value = null }
                }
                Scaffold(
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
        if (bt.setEnabled(on)) return
        if (on) {
            runCatching { enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
                .onFailure { openBtSettings() }
        } else {
            Toast.makeText(this, "Sa Android 13+, sa Settings lang pwede i-off ang Bluetooth. Binubuksan ko na.", Toast.LENGTH_LONG).show()
            openBtSettings()
        }
    }

    fun openBtSettings() {
        runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    }
}
