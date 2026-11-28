package com.bench.bluetimpla

import android.bluetooth.BluetoothClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun versionCompare() {
        assertTrue(Updater.isNewer("v1.2", "1.1"))
        assertTrue(Updater.isNewer("1.10", "1.9"))
        assertTrue(Updater.isNewer("v2.0", "1.9.9"))
        assertFalse(Updater.isNewer("v1.1", "1.1"))
        assertFalse(Updater.isNewer("1.0", "1.1"))
    }

    private fun dev(name: String?, major: Int? = null, cls: Int? = null, uuids: List<String> = emptyList()) =
        BtDevice("00:11:22:33:44:55", name, 0, major, cls, 10, uuids = uuids)

    @Test fun kindFromName() {
        assertEquals("Earbuds (TWS)", dev("Galaxy Buds2 Pro").kind.label)
        assertEquals("Speaker", dev("JBL Flip 6").kind.label)
        assertEquals("Smartwatch / Band", dev("Mi Smart Band 8").kind.label)
        assertEquals("Car audio", dev("My Car").kind.label)
        assertEquals("Hindi matukoy", dev(null).kind.label)
    }

    @Test fun kindFromClassThenName() {
        val av = BluetoothClass.Device.Major.AUDIO_VIDEO
        assertEquals("Car audio", dev("Pioneer", av, BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO).kind.label)
        // Earbuds usually report "headset" class; the name refines it
        assertEquals("Earbuds (TWS)", dev("Redmi Buds 4", av, BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET).kind.label)
        assertEquals("Headset / Hands-free", dev("XYZ-100", av, BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE).kind.label)
        assertEquals("Audio device", dev("XYZ", uuids = listOf("A2DP Sink")).kind.label)
    }
}
