package ru.airpodsbattery.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.airpodsbattery.app.model.LidState
import ru.airpodsbattery.app.model.PodModel

class AirPodsParserTest {

    private fun hex(s: String): ByteArray =
        s.split(" ").filter { it.isNotBlank() }.map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun parsesAirPods4AncInEars() {
        val ad = AirPodsParser.parseManufacturerData(
            hex("07 19 01 1B 20 0B 9A 8F 10 00 04 43 DF EC 1D D3 F1 C3 F4 A1 9B 29 26 B9 E7 3A A0"),
        )
        assertNotNull(ad)
        ad!!
        assertEquals(PodModel.AIRPODS_4_ANC, ad.model)
        assertEquals(90, ad.leftPercent ?: -1)
        assertEquals(100, ad.rightPercent ?: -1)
        assertNull(ad.casePercent)
        assertFalse(ad.leftCharging)
        assertFalse(ad.rightCharging)
        assertFalse(ad.caseCharging)
        assertTrue(ad.leftInEar)
        assertTrue(ad.rightInEar)
        assertEquals(LidState.NOT_IN_CASE, ad.lidState)
    }

    @Test
    fun parsesAirPods3CaseOpenAndCharging() {
        val ad = AirPodsParser.parseManufacturerData(
            hex("07 19 01 13 20 75 AA B9 31 00 04 67 9A 57 DF BE F6 90 52 B0 04 1F 8D 89 DA F4 9E"),
        )
        assertNotNull(ad)
        ad!!
        assertEquals(PodModel.AIRPODS_3, ad.model)
        assertEquals(100, ad.leftPercent ?: -1)
        assertEquals(100, ad.rightPercent ?: -1)
        assertEquals(90, ad.casePercent ?: -1)
        assertTrue(ad.leftCharging)
        assertTrue(ad.rightCharging)
        assertFalse(ad.caseCharging)
        assertFalse(ad.leftInEar)
        assertFalse(ad.rightInEar)
        assertTrue(ad.bothPodsInCase)
        assertEquals(LidState.OPEN, ad.lidState)
    }

    @Test
    fun parsesAirPods3RandomAdvertisement() {
        val ad = AirPodsParser.parseManufacturerData(
            hex("07 19 01 13 20 2B 88 8F 01 00 08 E2 0E 84 37 C5 98 16 D4 B7 37 ED 23 8B 08 EA A1"),
        )
        assertNotNull(ad)
        ad!!
        assertEquals(PodModel.AIRPODS_3, ad.model)
        assertEquals(80, ad.leftPercent ?: -1)
        assertEquals(80, ad.rightPercent ?: -1)
        assertNull(ad.casePercent)
        assertFalse(ad.leftCharging)
        assertFalse(ad.rightCharging)
        assertFalse(ad.caseCharging)
        assertTrue(ad.leftInEar)
        assertTrue(ad.rightInEar)
        assertEquals(LidState.NOT_IN_CASE, ad.lidState)
    }

    @Test
    fun parsesAirPods4InEars() {
        val ad = AirPodsParser.parseManufacturerData(
            hex("07 19 01 19 20 2B 33 8F 11 00 04 59 D4 57 20 0F 1C 13 38 B2 00 74 E9 DD 70 D7 A5"),
        )
        assertNotNull(ad)
        ad!!
        assertEquals(PodModel.AIRPODS_4, ad.model)
        assertEquals(30, ad.leftPercent ?: -1)
        assertEquals(30, ad.rightPercent ?: -1)
        assertNull(ad.casePercent)
        assertTrue(ad.leftInEar)
        assertTrue(ad.rightInEar)
        assertEquals(LidState.NOT_IN_CASE, ad.lidState)
    }

    @Test
    fun rejectsUnsupportedPayloadPrefix() {
        val ad = AirPodsParser.parseManufacturerData(
            hex("07 19 07 19 20 35 DF DE 46 76 CE 66 5C F4 6E BA B6 AC 1B 69 4C A7 D8 09 BF 9A 04"),
        )
        assertNull(ad)
    }

    @Test
    fun rejectsUnknownModelAndTruncatedData() {
        assertNull(
            AirPodsParser.parseManufacturerData(
                hex("07 19 01 99 99 00 55 0F 10 00 04 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00"),
            ),
        )
        assertNull(AirPodsParser.parseManufacturerData(hex("07 19 01 1B")))
    }
}
