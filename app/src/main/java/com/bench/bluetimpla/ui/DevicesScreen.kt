package com.bench.bluetimpla.ui

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bench.bluetimpla.BtDevice
import com.bench.bluetimpla.BtManager
import java.util.Locale

@Composable
fun DevicesScreen(bt: BtManager, modifier: Modifier, onToggle: (Boolean) -> Unit, onSettings: () -> Unit) {
    val state by bt.state.collectAsState()
    val devices by bt.devices.collectAsState()
    val scanning by bt.scanning.collectAsState()
    var showAll by rememberSaveable { mutableStateOf(true) }
    val on = state == BluetoothAdapter.STATE_ON

    val list = devices.values
        .filter { showAll || it.isAudio }
        .sortedWith(
            compareByDescending<BtDevice> { it.audioConnected || it.connected }
                .thenByDescending { it.bond == BluetoothDevice.BOND_BONDED }
                .thenByDescending { it.rssi ?: -200 },
        )

    LazyColumn(
        modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Devices", fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text("Connect, timpla, at i-analyse ang kahit anong Bluetooth", color = Muted, fontSize = 13.sp)
        }
        item {
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(14.dp).clip(CircleShape)
                            .background(if (on) Good else if (state == BluetoothAdapter.STATE_TURNING_ON || state == BluetoothAdapter.STATE_TURNING_OFF) Warn else Bad),
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Bluetooth " + stateLabel(state), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(
                            bt.adapter?.let { a -> runCatching { a.name }.getOrNull() ?: "This phone" } ?: "Walang Bluetooth ang phone na ito",
                            color = Muted, fontSize = 12.sp,
                        )
                    }
                    Switch(checked = on, onCheckedChange = onToggle)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { if (scanning) bt.stopScan() else bt.startScan() }, enabled = on) {
                        if (scanning) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color(0xFF0B1020))
                            Spacer(Modifier.width(8.dp)); Text("Stop")
                        } else Text("Scan devices")
                    }
                    OutlinedButton(onClick = onSettings) { Text("BT Settings") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ipakita lahat (hindi lang audio)", fontSize = 13.sp, color = Muted, modifier = Modifier.weight(1f))
                    Switch(checked = showAll, onCheckedChange = { showAll = it })
                }
            }
        }
        if (list.isEmpty()) item {
            Text(
                if (on) "Wala pang device. Pindutin ang Scan devices, at siguraduhing naka-pairing mode ang speaker/earbuds mo."
                else "I-on ang Bluetooth para makita ang mga device.",
                color = Muted, modifier = Modifier.padding(8.dp),
            )
        }
        items(list, key = { it.address }) { d -> DeviceCard(d, bt, onSettings) }
    }
}

private fun stateLabel(s: Int) = when (s) {
    BluetoothAdapter.STATE_ON -> "ON"
    BluetoothAdapter.STATE_TURNING_ON -> "turning on…"
    BluetoothAdapter.STATE_TURNING_OFF -> "turning off…"
    else -> "OFF"
}

@Composable
private fun DeviceCard(d: BtDevice, bt: BtManager, onSettings: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val bonded = d.bond == BluetoothDevice.BOND_BONDED
    val status = when {
        d.audioConnected -> "Connected (audio)" to Good
        d.connected -> "Connected" to Good
        d.bond == BluetoothDevice.BOND_BONDING -> "Pairing…" to Warn
        bonded -> "Paired" to Accent
        else -> "Nearby" to Muted
    }
    val kind = d.kind
    Panel(Modifier.animateContentSize().clickable { open = !open }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(kind.icon, fontSize = 28.sp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.displayName, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("${kind.label} · ${d.typeLabel}", color = Muted, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(status.first, color = status.second, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    d.battery?.let { Text("🔋 $it%  ", fontSize = 12.sp) }
                    SignalBars(d.rssi)
                }
            }
        }
        if (open) {
            InfoRow("Uri ng device", "${kind.icon} ${kind.label}")
            InfoRow("Paano nalaman", kind.reason)
            if (kind.features.isNotEmpty()) InfoRow("Kaya niya", kind.features.joinToString())
            InfoRow("Address", d.address)
            InfoRow("Signal", d.rssi?.let { "$it dBm · ${d.signalLabel}" } ?: "No reading (mag-Scan para makuha)")
            d.distanceMeters?.let { InfoRow("Layo (approx)", String.format(Locale.US, "~%.1f m", it)) }
            d.txPower?.let { InfoRow("TX power", "$it dBm") }
            InfoRow("Battery", d.battery?.let { "$it%" } ?: "Hindi nire-report ng device")
            InfoRow("Profiles", d.uuids.distinct().joinToString().ifEmpty { "—" })
            d.gattStatus?.let { InfoRow("BLE inspect", it) }
            d.gattServices?.forEach { Text("• $it", fontSize = 12.sp, color = Muted) }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!bonded) Button(onClick = { bt.pair(d.address) }) { Text("Pair") }
                if (bonded && !d.audioConnected) Button(onClick = { if (!bt.connect(d.address)) onSettings() }) { Text("Connect") }
                if (d.audioConnected || d.connected) OutlinedButton(onClick = { if (!bt.disconnect(d.address)) onSettings() }) { Text("Disconnect") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (d.type != BluetoothDevice.DEVICE_TYPE_CLASSIC) TextButton(onClick = { bt.inspectGatt(d.address) }) { Text("Inspect BLE") }
                if (bonded) TextButton(onClick = { bt.unpair(d.address) }) { Text("Unpair", color = Bad) }
            }
        }
    }
}

@Composable
fun SignalBars(rssi: Int?) {
    val level = when (rssi) {
        null -> 0
        in -60..0 -> 4
        in -70..-61 -> 3
        in -80..-71 -> 2
        else -> 1
    }
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.height(20.dp)) {
        for (i in 1..4) {
            Box(
                Modifier.width(4.dp).height((5 * i).dp).clip(RoundedCornerShape(1.dp))
                    .background(if (i <= level) Accent else Color(0xFF334155)),
            )
        }
    }
}
