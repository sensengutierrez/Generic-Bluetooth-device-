package com.bench.bluetimpla

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID
import kotlin.math.pow

data class BtDevice(
    val address: String,
    val name: String?,
    val type: Int,
    val majorClass: Int?,
    val deviceClass: Int?,
    val bond: Int,
    val rssi: Int? = null,
    val txPower: Int? = null,
    val uuids: List<String> = emptyList(),
    val connected: Boolean = false,
    val audioConnected: Boolean = false,
    val battery: Int? = null,
    val lastSeen: Long = System.currentTimeMillis(),
    val gattServices: List<String>? = null,
    val gattStatus: String? = null,
) {
    val displayName get() = name?.takeIf { it.isNotBlank() } ?: "Unknown device"

    val typeLabel
        get() = when (type) {
            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Classic"
            BluetoothDevice.DEVICE_TYPE_LE -> "BLE"
            BluetoothDevice.DEVICE_TYPE_DUAL -> "Dual"
            else -> "Unknown"
        }

    val kindLabel
        get() = when (majorClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> when (deviceClass) {
                BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES -> "Headphones"
                BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET -> "Headset"
                BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> "Hands-free"
                BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> "Speaker"
                BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> "Car audio"
                BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> "Hi-Fi audio"
                BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO -> "Portable audio"
                else -> "Audio / Video"
            }
            BluetoothClass.Device.Major.PHONE -> "Phone"
            BluetoothClass.Device.Major.COMPUTER -> "Computer"
            BluetoothClass.Device.Major.PERIPHERAL -> "Keyboard / Mouse / Controller"
            BluetoothClass.Device.Major.WEARABLE -> "Wearable"
            BluetoothClass.Device.Major.HEALTH -> "Health device"
            BluetoothClass.Device.Major.IMAGING -> "Printer / Camera"
            BluetoothClass.Device.Major.TOY -> "Toy"
            BluetoothClass.Device.Major.NETWORKING -> "Network"
            else -> if (uuids.any { it in AUDIO_PROFILES }) "Audio" else "Other"
        }

    val isAudio get() = majorClass == BluetoothClass.Device.Major.AUDIO_VIDEO || uuids.any { it in AUDIO_PROFILES }

    /** Very rough distance estimate from RSSI (log-distance path loss, n = 2.2). */
    val distanceMeters: Double?
        get() {
            val r = rssi ?: return null
            val tx = txPower?.takeIf { it in -100..20 }?.let { it - 41 } ?: -59
            return 10.0.pow((tx - r) / (10 * 2.2))
        }

    val signalLabel
        get() = when (val r = rssi) {
            null -> "No reading"
            in -60..0 -> "Excellent"
            in -70..-61 -> "Good"
            in -80..-71 -> "Fair"
            else -> "Weak"
        }

    companion object {
        val AUDIO_PROFILES = setOf("A2DP Sink", "A2DP Source", "Headset", "Hands-free", "AVRCP", "LE Audio")
    }
}

/** Everything Bluetooth: on/off state, scanning, pairing, connecting, battery and GATT inspection. */
@SuppressLint("MissingPermission")
class BtManager(private val ctx: Context) {
    private val manager = ctx.getSystemService(BluetoothManager::class.java)
    val adapter: BluetoothAdapter? = manager?.adapter
    private val main = Handler(Looper.getMainLooper())

    val state = MutableStateFlow(adapter?.state ?: BluetoothAdapter.STATE_OFF)
    val devices = MutableStateFlow<Map<String, BtDevice>>(emptyMap())
    val scanning = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    private var a2dp: BluetoothA2dp? = null
    private var headset: BluetoothHeadset? = null
    private var gatt: BluetoothGatt? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val dev: BluetoothDevice? = deviceExtra(i)
            when (i.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    state.value = i.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.STATE_OFF)
                    if (state.value == BluetoothAdapter.STATE_ON) refresh()
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> scanning.value = true
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning.value = false
                BluetoothDevice.ACTION_FOUND -> dev?.let {
                    val rssi = i.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                    upsert(it) { d -> d.copy(rssi = if (rssi == Short.MIN_VALUE) d.rssi else rssi.toInt()) }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                BluetoothDevice.ACTION_NAME_CHANGED,
                BluetoothDevice.ACTION_UUID -> dev?.let { upsert(it) }
                BluetoothDevice.ACTION_ACL_CONNECTED -> dev?.let { upsert(it) { d -> d.copy(connected = true) } }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> dev?.let {
                    upsert(it) { d -> d.copy(connected = false, audioConnected = false) }
                }
                BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED,
                BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED -> refreshAudioConnections()
                ACTION_BATTERY -> dev?.let {
                    val lvl = i.getIntExtra(EXTRA_BATTERY, -1)
                    upsert(it) { d -> d.copy(battery = lvl.takeIf { l -> l in 0..100 } ?: d.battery) }
                }
            }
        }
    }

    private val leCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val tx = if (Build.VERSION.SDK_INT >= 26) result.txPower.takeIf { it != ScanResult.TX_POWER_NOT_PRESENT } else null
            val advUuids = result.scanRecord?.serviceUuids?.map { uuidName(it.uuid) }
            upsert(result.device) { d ->
                d.copy(
                    rssi = result.rssi,
                    txPower = tx ?: d.txPower,
                    name = d.name ?: result.scanRecord?.deviceName,
                    uuids = (d.uuids + (advUuids ?: emptyList())).distinct(),
                )
            }
        }
    }

    fun start() {
        val f = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_NAME_CHANGED)
            addAction(BluetoothDevice.ACTION_UUID)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(ACTION_BATTERY)
        }
        ContextCompat.registerReceiver(ctx, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        bindProfiles()
        refresh()
    }

    fun stop() {
        runCatching { ctx.unregisterReceiver(receiver) }
        stopScan()
        closeGatt()
    }

    private fun bindProfiles() {
        val a = adapter ?: return
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                when (profile) {
                    BluetoothProfile.A2DP -> a2dp = proxy as BluetoothA2dp
                    BluetoothProfile.HEADSET -> headset = proxy as BluetoothHeadset
                }
                refreshAudioConnections()
            }

            override fun onServiceDisconnected(profile: Int) {
                if (profile == BluetoothProfile.A2DP) a2dp = null
                if (profile == BluetoothProfile.HEADSET) headset = null
            }
        }
        safe {
            a.getProfileProxy(ctx, listener, BluetoothProfile.A2DP)
            a.getProfileProxy(ctx, listener, BluetoothProfile.HEADSET)
        }
    }

    /** Reload paired devices + connection state. */
    fun refresh() = safe {
        adapter?.bondedDevices?.forEach { upsert(it) }
        refreshAudioConnections()
        devices.value.keys.forEach { addr -> readBattery(addr) }
    }

    private fun refreshAudioConnections() = safe {
        val connected = buildSet {
            a2dp?.connectedDevices?.forEach { add(it.address) }
            headset?.connectedDevices?.forEach { add(it.address) }
        }
        connected.forEach { addr -> adapter?.getRemoteDevice(addr)?.let { upsert(it) } }
        devices.update { m ->
            m.mapValues { (k, d) ->
                val audio = k in connected
                d.copy(audioConnected = audio, connected = audio || (d.connected && d.bond == BluetoothDevice.BOND_BONDED))
            }
        }
    }

    private fun readBattery(addr: String) = safe {
        val dev = adapter?.getRemoteDevice(addr) ?: return@safe
        // Hidden API, works on most phones for headsets that report battery.
        val lvl = runCatching {
            BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(dev) as Int
        }.getOrNull()
        if (lvl != null && lvl in 0..100) devices.update { m -> m[addr]?.let { m + (addr to it.copy(battery = lvl)) } ?: m }
    }

    private fun upsert(dev: BluetoothDevice, change: (BtDevice) -> BtDevice = { it }) = safe {
        val cls = runCatching { dev.bluetoothClass }.getOrNull()
        val fresh = BtDevice(
            address = dev.address,
            name = runCatching { dev.name }.getOrNull(),
            type = runCatching { dev.type }.getOrDefault(BluetoothDevice.DEVICE_TYPE_UNKNOWN),
            majorClass = cls?.majorDeviceClass,
            deviceClass = cls?.deviceClass,
            bond = runCatching { dev.bondState }.getOrDefault(BluetoothDevice.BOND_NONE),
            uuids = runCatching { dev.uuids?.map { uuidName(it.uuid) } }.getOrNull() ?: emptyList(),
        )
        devices.update { m ->
            val old = m[dev.address]
            val merged = if (old == null) fresh else old.copy(
                name = fresh.name ?: old.name,
                type = if (fresh.type != BluetoothDevice.DEVICE_TYPE_UNKNOWN) fresh.type else old.type,
                majorClass = fresh.majorClass ?: old.majorClass,
                deviceClass = fresh.deviceClass ?: old.deviceClass,
                bond = fresh.bond,
                uuids = (old.uuids + fresh.uuids).distinct(),
                lastSeen = System.currentTimeMillis(),
            )
            m + (dev.address to change(merged))
        }
    }

    // ---------- Scanning ----------
    fun startScan() = safe {
        val a = adapter ?: return@safe
        if (!a.isEnabled) { message.value = "I-on muna ang Bluetooth"; return@safe }
        if (a.isDiscovering) a.cancelDiscovery()
        a.startDiscovery()
        a.bluetoothLeScanner?.startScan(leCallback)
        scanning.value = true
        main.removeCallbacksAndMessages(SCAN_TOKEN)
        main.postAtTime({ stopScan() }, SCAN_TOKEN, android.os.SystemClock.uptimeMillis() + 15_000)
    }

    fun stopScan() = safe {
        adapter?.cancelDiscovery()
        adapter?.bluetoothLeScanner?.stopScan(leCallback)
        scanning.value = false
    }

    // ---------- On / Off ----------
    /** Returns true if done directly; false means the UI must ask the system (Android 13+). */
    fun setEnabled(on: Boolean): Boolean {
        val a = adapter ?: return true
        if (Build.VERSION.SDK_INT < 33) {
            @Suppress("DEPRECATION")
            val ok = runCatching { if (on) a.enable() else a.disable() }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    // ---------- Pair / connect ----------
    fun pair(addr: String) = safe {
        stopScan()
        val ok = adapter?.getRemoteDevice(addr)?.createBond() ?: false
        message.value = if (ok) "Nagpa-pair… tingnan ang popup sa phone/device" else "Hindi ma-start ang pairing"
    }

    fun unpair(addr: String) = safe {
        val dev = adapter?.getRemoteDevice(addr) ?: return@safe
        val ok = runCatching { dev.javaClass.getMethod("removeBond").invoke(dev) as Boolean }.getOrDefault(false)
        message.value = if (ok) "Na-unpair na" else "Hindi pinayagan ng phone. I-unpair sa Bluetooth settings."
        if (ok) devices.update { it + (addr to it[addr]!!.copy(bond = BluetoothDevice.BOND_NONE)) }
    }

    /** Try to connect audio profiles. Returns false if the phone blocks it (then open settings). */
    fun connect(addr: String): Boolean {
        val dev = adapter?.getRemoteDevice(addr) ?: return false
        stopScan()
        var any = false
        for (proxy in listOfNotNull(a2dp, headset)) {
            any = any or runCatching {
                proxy.javaClass.getMethod("connect", BluetoothDevice::class.java).invoke(proxy, dev) as Boolean
            }.getOrDefault(false)
        }
        message.value = if (any) "Kumokonekta sa ${dev.address}…" else null
        return any
    }

    fun disconnect(addr: String): Boolean {
        val dev = adapter?.getRemoteDevice(addr) ?: return false
        var any = false
        for (proxy in listOfNotNull(a2dp, headset)) {
            any = any or runCatching {
                proxy.javaClass.getMethod("disconnect", BluetoothDevice::class.java).invoke(proxy, dev) as Boolean
            }.getOrDefault(false)
        }
        if (gatt?.device?.address == addr) { closeGatt(); any = true }
        return any
    }

    // ---------- GATT inspection (for BLE devices) ----------
    fun inspectGatt(addr: String) = safe {
        closeGatt()
        stopScan()
        val dev = adapter?.getRemoteDevice(addr) ?: return@safe
        setGatt(addr, null, "Kumokonekta…")
        gatt = dev.connectGatt(ctx, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    setGatt(addr, null, "Connected, binabasa ang services…")
                    safe { g.discoverServices() }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    setGatt(addr, devices.value[addr]?.gattServices, "Disconnected (status $status)")
                }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                val list = g.services.map { s ->
                    val chars = s.characteristics.joinToString { c -> uuidName(c.uuid) + props(c) }
                    "${uuidName(s.uuid)}\n   $chars"
                }
                setGatt(addr, list, "${list.size} services")
                g.getService(BATTERY_SERVICE)?.getCharacteristic(BATTERY_LEVEL)?.let { safe { g.readCharacteristic(it) } }
            }

            @Deprecated("Deprecated in Java")
            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                @Suppress("DEPRECATION")
                if (c.uuid == BATTERY_LEVEL) c.value?.firstOrNull()?.let { b -> setBattery(addr, b.toInt() and 0xff) }
            }

            override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                if (c.uuid == BATTERY_LEVEL) value.firstOrNull()?.let { b -> setBattery(addr, b.toInt() and 0xff) }
            }
        })
    }

    private fun props(c: BluetoothGattCharacteristic): String {
        val p = c.properties
        val s = buildList {
            if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("R")
            if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 || p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("W")
            if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("N")
        }
        return if (s.isEmpty()) "" else " [${s.joinToString("")}]"
    }

    private fun setGatt(addr: String, services: List<String>?, status: String) =
        devices.update { m -> m[addr]?.let { m + (addr to it.copy(gattServices = services, gattStatus = status)) } ?: m }

    private fun setBattery(addr: String, lvl: Int) =
        devices.update { m -> m[addr]?.let { m + (addr to it.copy(battery = lvl)) } ?: m }

    fun closeGatt() = safe { gatt?.close(); gatt = null }

    private inline fun safe(block: () -> Unit) {
        try { block() } catch (e: SecurityException) {
            message.value = "Kulang ang permission: payagan ang Nearby devices / Bluetooth"
        } catch (e: Exception) {
            message.value = e.message
        }
    }

    @Suppress("DEPRECATION")
    private fun deviceExtra(i: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)

    companion object {
        private val SCAN_TOKEN = Any()
        const val ACTION_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
        const val EXTRA_BATTERY = "android.bluetooth.device.extra.BATTERY_LEVEL"
        val BATTERY_SERVICE: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
        val BATTERY_LEVEL: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

        private val KNOWN = mapOf(
            "1101" to "Serial Port", "1103" to "Dial-up", "1105" to "File Transfer (OPP)",
            "1108" to "Headset", "110a" to "A2DP Source", "110b" to "A2DP Sink",
            "110c" to "AVRCP", "110e" to "AVRCP", "110f" to "AVRCP",
            "1112" to "Headset", "1115" to "PAN", "1116" to "PAN", "111e" to "Hands-free", "111f" to "Hands-free",
            "1124" to "HID (Keyboard/Mouse)", "112d" to "SIM Access", "112f" to "Phonebook", "1132" to "Messages",
            "1200" to "Device ID", "1800" to "Generic Access", "1801" to "Generic Attribute",
            "180a" to "Device Information", "180d" to "Heart Rate", "180f" to "Battery", "1812" to "HID over BLE",
            "1814" to "Running Speed", "1816" to "Cycling", "1819" to "Location", "181c" to "User Data",
            "184e" to "LE Audio", "184f" to "LE Audio", "1850" to "LE Audio", "1853" to "LE Audio",
            "184d" to "Mic Control", "1844" to "Volume Control", "fe2c" to "Google Fast Pair",
            "2a00" to "Device Name", "2a19" to "Battery Level", "2a29" to "Manufacturer", "2a24" to "Model",
            "2a25" to "Serial No.", "2a26" to "Firmware", "2a27" to "Hardware Rev", "2a28" to "Software Rev",
            "2a37" to "Heart Rate Meas.", "2a01" to "Appearance", "2a05" to "Service Changed",
        )

        fun uuidName(u: UUID): String {
            val s = u.toString().lowercase()
            return if (s.endsWith("-0000-1000-8000-00805f9b34fb") && s.startsWith("0000")) {
                val short = s.substring(4, 8)
                KNOWN[short] ?: "0x${short.uppercase()}"
            } else s.take(8) + "…"
        }

        @Suppress("unused")
        fun uuidName(p: ParcelUuid) = uuidName(p.uuid)
    }
}
