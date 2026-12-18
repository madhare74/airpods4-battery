package ru.airpodsbattery.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AapProtocolTest {

    @Test
    fun parsesBatteryInfoMessage() {
        // Message-пакет: тип 0x0004, service 0x0004, команда 0x0004, payload:
        // count=3; left 80% (не заряжается), right 90% (не заряжается), case 60% (заряжается)
        val payload = byteArrayOf(
            0x03,
            0x04, 0x00, 80.toByte(), 0x02, 0x00,
            0x02, 0x00, 90.toByte(), 0x02, 0x00,
            0x08, 0x00, 60.toByte(), 0x01, 0x00,
        )
        val raw = byteArrayOf(0x04, 0x00, 0x04, 0x00, 0x04, 0x00) + payload
        val msg = AapProtocol.parseMessage(raw)
        assertNotNull(msg)
        msg!!
        assertEquals(AapProtocol.CMD_BATTERY_INFO, msg.commandType)
        val entries = AapProtocol.parseBattery(msg.payload)
        assertEquals(3, entries.size)
        val left = entries.first { it.type == AapProtocol.BATTERY_LEFT }
        val right = entries.first { it.type == AapProtocol.BATTERY_RIGHT }
        val case = entries.first { it.type == AapProtocol.BATTERY_CASE }
        assertEquals(80, left.percent)
        assertEquals(90, right.percent)
        assertEquals(60, case.percent)
        assertFalse(left.isCharging)
        assertFalse(right.isCharging)
        assertTrue(case.isCharging)
    }

    @Test
    fun skipsInvalidBatteryPercentsAndKeepsOptimizedCharging() {
        val payload = byteArrayOf(
            0x02,
            0x04, 0x00, 127, 0x02, 0x00,
            0x02, 0x00, 50, 0x05, 0x00,
        )
        val entries = AapProtocol.parseBattery(payload)
        assertEquals(1, entries.size)
        assertEquals(AapProtocol.BATTERY_RIGHT, entries[0].type)
        assertTrue(entries[0].isCharging)
    }

    @Test
    fun ignoresNonMessagePackets() {
        val raw = byteArrayOf(0x01, 0x00, 0x04, 0x00, 0x00, 0x00, 0x02, 0x00)
        assertNull(AapProtocol.parseMessage(raw))
    }

    @Test
    fun parsesDeviceInfoModelNumber() {
        val payload = byteArrayOf(0x02, 0x00, 0x00, 0x04, 0x00) +
            "AirPods\u0000A2564\u0000Apple Inc.\u0000C8XXXXXX\u0000".toByteArray(Charsets.UTF_8)
        assertEquals("A2564", AapProtocol.parseDeviceInfoModelNumber(payload))
        assertEquals("AirPods 3", AapProtocol.displayNameForModelNumber("A2564"))
        assertNull(AapProtocol.displayNameForModelNumber("ZZZZ"))
    }

    @Test
    fun parsesEarDetectionAndBudRole() {
        val ear = AapProtocol.parseEarDetection(byteArrayOf(0x00, 0x01))
        assertNotNull(ear)
        assertEquals(AapProtocol.PLACEMENT_IN_EAR, ear!!.primary)
        assertEquals(AapProtocol.PLACEMENT_NOT_IN_EAR, ear.secondary)
        assertEquals(0x01, AapProtocol.parseBudRole(byteArrayOf(0x01, 0x00)))
    }
}
