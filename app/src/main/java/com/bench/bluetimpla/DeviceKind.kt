package com.bench.bluetimpla

import android.bluetooth.BluetoothClass
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

/** What kind of device it is, plus how we figured that out. */
data class DeviceKind(
    val icon: String,
    val label: String,
    val reason: String,
    val features: List<String>,
)

object DeviceKinds {
    private data class Rule(val icon: String, val label: String, val words: List<String>)

    // Checked in order: more specific first.
    private val nameRules = listOf(
        Rule("🎧", "Earbuds (TWS)", listOf("buds", "airpods", "pods", "tws", "earbud", "freebuds", "liberty", "soundcore life p", "wf-", "elite ", "redmi buds", "nothing ear", "ear (")),
        Rule("🎧", "Headphones", listOf("headphone", "wh-", "qc", "quietcomfort", "studio", "momentum", "tune 5", "tune 7", "live 6", "life q", "beats solo", " max")),
        Rule("🎙️", "Headset / Hands-free", listOf("headset", "handsfree", "hands-free", "hfp", "plantronics", "jabra talk", "voyager")),
        Rule("🔊", "Soundbar", listOf("soundbar", "sound bar", "bar ", "beam", " arc")),
        Rule("🔊", "Speaker", listOf("speaker", "jbl", "flip", "charge", "go 3", "boombox", "xtreme", "clip", "pulse", "partybox", "soundlink", "soundcore", "ue boom", "megaboom", "wonderboom", "srs-", "xb", "marshall", "bose", "anker", "tribit", "aiwa", "kevler", "speaker")),
        Rule("🚗", "Car audio", listOf(" car", "my car", "toyota", "honda", "mitsubishi", "ford", "nissan", "hyundai", "kia", "suzuki", "mazda", "bmw", "audi", "vw", "uconnect", "sync", "carkit", "pioneer", "kenwood", "sony xav", "android auto", "fm transmitter")),
        Rule("⌚", "Smartwatch / Band", listOf("watch", "band", "gt 2", "gt 3", "gt 4", "fit", "mi band", "amazfit", "galaxy watch", "fitbit", "garmin", "huawei band", "honor band")),
        Rule("📺", "TV / TV box", listOf(" tv", "bravia", "chromecast", "fire tv", "roku", "android tv", "mi box")),
        Rule("🎮", "Game controller", listOf("controller", "gamepad", "dualshock", "dualsense", "xbox", "joy-con", "8bitdo", "pro controller")),
        Rule("⌨️", "Keyboard", listOf("keyboard", "keys", "k380", "k480")),
        Rule("🖱️", "Mouse", listOf("mouse", "mx master", "mx anywhere", "m337")),
        Rule("💻", "Laptop / PC", listOf("laptop", "desktop", " pc", "macbook", "thinkpad", "-pc", "windows")),
        Rule("📱", "Phone / Tablet", listOf("phone", "iphone", "galaxy", "redmi", "xiaomi", "oppo", "vivo", "realme", "infinix", "tecno", "pixel", "ipad", " tab ")),
        Rule("🖨️", "Printer", listOf("printer", "print", "epson", "canon", "hp ")),
        Rule("🏷️", "Tracker / Tag", listOf(" tag", "tile", "airtag", "smarttag", "tracker")),
        Rule("💡", "Smart home", listOf("bulb", "light", " led", "plug", "lock", "sensor", "thermo")),
    )

    fun classify(d: BtDevice): DeviceKind {
        val features = buildList {
            if ("A2DP Sink" in d.uuids) add("Music (stereo)")
            if ("Headset" in d.uuids || "Hands-free" in d.uuids) add("Calls / mic")
            if ("AVRCP" in d.uuids) add("Play/pause controls")
            if ("LE Audio" in d.uuids) add("LE Audio")
            if (d.uuids.any { it.startsWith("HID") }) add("Input (buttons/keys)")
            if ("Battery" in d.uuids || d.battery != null) add("Battery report")
            if ("Heart Rate" in d.uuids) add("Heart rate")
            if ("Google Fast Pair" in d.uuids) add("Fast Pair")
        }

        // 1) Bluetooth class of device: most reliable for classic devices
        classLabel(d.majorClass, d.deviceClass)?.let { (icon, label) ->
            val refined = if (label == "Headset / Hands-free" || label == "Headphones" || label == "Audio device") byName(d.name) else null
            return if (refined != null && refined.second in AUDIO_NAMES) {
                DeviceKind(refined.first, refined.second, "Bluetooth class + pangalan", features)
            } else DeviceKind(icon, label, "Bluetooth class ng device", features)
        }
        // 2) BLE appearance value
        appearanceLabel(d.appearance)?.let { (icon, label) -> return DeviceKind(icon, label, "BLE appearance", features) }
        // 3) Name keywords
        byName(d.name)?.let { (icon, label) -> return DeviceKind(icon, label, "Pangalan ng device", features) }
        // 4) Profiles / services
        return when {
            "A2DP Sink" in d.uuids -> DeviceKind("🔊", "Audio device", "Audio profile", features)
            "Headset" in d.uuids || "Hands-free" in d.uuids -> DeviceKind("🎙️", "Headset / Hands-free", "Call profile", features)
            d.uuids.any { it.startsWith("HID") } -> DeviceKind("⌨️", "Input device", "HID profile", features)
            "Heart Rate" in d.uuids -> DeviceKind("❤️", "Fitness sensor", "Heart rate service", features)
            "LE Audio" in d.uuids -> DeviceKind("🎧", "LE Audio device", "LE Audio service", features)
            else -> DeviceKind("❔", "Hindi matukoy", "Walang sapat na info (subukan mag-Scan o i-Inspect BLE)", features)
        }
    }

    private val AUDIO_NAMES = setOf("Earbuds (TWS)", "Headphones", "Speaker", "Soundbar", "Car audio", "Headset / Hands-free")

    private fun byName(name: String?): Pair<String, String>? {
        val n = " " + (name ?: return null).lowercase() + " "
        return nameRules.firstOrNull { r -> r.words.any { n.contains(it) } }?.let { it.icon to it.label }
    }

    private fun classLabel(major: Int?, cls: Int?): Pair<String, String>? = when (major) {
        BluetoothClass.Device.Major.AUDIO_VIDEO -> when (cls) {
            BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES -> "🎧" to "Headphones"
            BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
            BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE -> "🎙️" to "Headset / Hands-free"
            BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER -> "🔊" to "Speaker"
            BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO -> "🚗" to "Car audio"
            BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO -> "🎼" to "Hi-Fi system"
            BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO -> "🔊" to "Portable speaker"
            BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER,
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_MONITOR -> "📺" to "TV / Display"
            BluetoothClass.Device.AUDIO_VIDEO_VIDEO_GAMING_TOY -> "🎮" to "Gaming device"
            BluetoothClass.Device.AUDIO_VIDEO_MICROPHONE -> "🎤" to "Microphone"
            else -> "🔊" to "Audio device"
        }
        BluetoothClass.Device.Major.PHONE -> "📱" to "Phone"
        BluetoothClass.Device.Major.COMPUTER -> if (cls == BluetoothClass.Device.COMPUTER_HANDHELD_PC_PDA || cls == BluetoothClass.Device.COMPUTER_PALM_SIZE_PC_PDA) "📱" to "Tablet" else "💻" to "Laptop / PC"
        BluetoothClass.Device.Major.PERIPHERAL -> when (cls?.and(0xC0)) {
            0x40 -> "⌨️" to "Keyboard"
            0x80 -> "🖱️" to "Mouse"
            0xC0 -> "⌨️" to "Keyboard + Mouse"
            else -> if (cls != null && cls and 0x1C in listOf(0x04, 0x08)) "🎮" to "Game controller" else "🕹️" to "Input device"
        }
        BluetoothClass.Device.Major.WEARABLE -> when (cls) {
            BluetoothClass.Device.WEARABLE_WRIST_WATCH -> "⌚" to "Smartwatch"
            BluetoothClass.Device.WEARABLE_GLASSES -> "👓" to "Smart glasses"
            else -> "⌚" to "Wearable"
        }
        BluetoothClass.Device.Major.HEALTH -> "❤️" to "Health device"
        BluetoothClass.Device.Major.IMAGING -> "🖨️" to "Printer / Camera"
        BluetoothClass.Device.Major.TOY -> "🧸" to "Toy"
        BluetoothClass.Device.Major.NETWORKING -> "🌐" to "Network device"
        else -> null
    }

    /** Bluetooth SIG appearance categories (value >> 6). */
    private fun appearanceLabel(a: Int?): Pair<String, String>? {
        if (a == null || a == 0) return null
        return when (a shr 6) {
            0x001 -> "📱" to "Phone"
            0x002 -> "💻" to "Computer"
            0x003 -> "⌚" to "Smartwatch"
            0x00D -> "❤️" to "Heart-rate sensor"
            0x00F -> when (a and 0x3F) {
                1 -> "⌨️" to "Keyboard"
                2 -> "🖱️" to "Mouse"
                3, 4 -> "🎮" to "Game controller"
                else -> "🕹️" to "Input device"
            }
            0x011, 0x012 -> "🏃" to "Fitness sensor"
            0x021 -> "🔊" to "Speaker"
            0x025 -> "🎧" to "Earbuds / Headphones"
            0x024 -> "🎙️" to "Headset"
            0x026, 0x027 -> "🎧" to "Earbuds / Headphones"
            0x01F -> "💡" to "Light"
            0x022 -> "🎤" to "Microphone"
            0x029 -> "🚗" to "Car audio"
            0x00E -> "🏷️" to "Tag / Tracker"
            else -> null
        }
    }

    /** Where the phone is sending sound right now. */
    fun currentOutput(ctx: Context): Pair<String, String> {
        val am = ctx.getSystemService(AudioManager::class.java)
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val bt = outs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                (Build.VERSION.SDK_INT >= 31 && (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
        }
        if (bt != null) {
            val kind = if (bt.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) "Bluetooth (A2DP)" else "Bluetooth LE Audio"
            return "📶" to "${bt.productName} · $kind"
        }
        outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET }
            ?.let { return "🎧" to "Wired earphones" }
        outs.firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE }
            ?.let { return "🔌" to "USB audio · ${it.productName}" }
        return "📱" to "Phone speaker"
    }
}
