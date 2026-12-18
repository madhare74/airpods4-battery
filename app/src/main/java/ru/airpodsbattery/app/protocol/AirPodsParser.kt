package ru.airpodsbattery.app.protocol

import ru.airpodsbattery.app.model.LidState
import ru.airpodsbattery.app.model.PodModel

data class ParsedAd(
    val model: PodModel,
    val leftPercent: Int?,
    val rightPercent: Int?,
    val casePercent: Int?,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val caseCharging: Boolean,
    val leftInEar: Boolean,
    val rightInEar: Boolean,
    val bothPodsInCase: Boolean,
    val lidState: LidState,
)

/**
 * Разбор BLE-рекламы Apple (Company ID 0x004C) с сообщением Proximity Pairing (тип 0x07, длина 25).
 * Формат одинаков для AirPods 3 (0x1320), AirPods 4 (0x1920) и AirPods 4 ANC (0x1B20).
 */
object AirPodsParser {
    const val APPLE_COMPANY_ID = 0x004C
    private const val MESSAGE_TYPE_PROXIMITY = 0x07
    private const val PAIRING_MESSAGE_LENGTH = 25
    private const val PAYLOAD_PREFIX = 0x01

    fun parseManufacturerData(manufacturerData: ByteArray): ParsedAd? {
        var offset = 0
        while (offset + 2 <= manufacturerData.size) {
            val type = manufacturerData[offset].toInt() and 0xFF
            val length = manufacturerData[offset + 1].toInt() and 0xFF
            val dataStart = offset + 2
            val dataEnd = dataStart + length
            if (dataEnd > manufacturerData.size) return null
            if (type == MESSAGE_TYPE_PROXIMITY && length == PAIRING_MESSAGE_LENGTH) {
                parseProximityPayload(manufacturerData.copyOfRange(dataStart, dataEnd))?.let { return it }
            }
            offset = dataEnd
        }
        return null
    }

    fun parseProximityPayload(data: ByteArray): ParsedAd? {
        if (data.size != PAIRING_MESSAGE_LENGTH) return null
        if ((data[0].toInt() and 0xFF) != PAYLOAD_PREFIX) return null

        val modelCode = ((data[1].toInt() and 0xFF) shl 8) or (data[2].toInt() and 0xFF)
        val model = PodModel.fromCode(modelCode) ?: return null

        val status = data[3].toInt() and 0xFF
        val podsBattery = data[4].toInt() and 0xFF
        val flagsByte = data[5].toInt() and 0xFF
        val lidRaw = data[6].toInt() and 0xFF

        val flags = (flagsByte shr 4) and 0x0F
        val caseBatteryNibble = flagsByte and 0x0F

        val valuesFlipped = (status and 0x20) == 0
        val thisPodInCase = (status and 0x40) != 0
        val onePodInCase = (status and 0x10) != 0
        val bothPodsInCase = (status and 0x04) != 0

        val upper = (podsBattery shr 4) and 0x0F
        val lower = podsBattery and 0x0F
        val leftNibble = if (valuesFlipped) upper else lower
        val rightNibble = if (valuesFlipped) lower else upper

        val leftInEar = if (valuesFlipped xor thisPodInCase) {
            (status and 0x08) != 0
        } else {
            (status and 0x02) != 0
        }
        val rightInEar = if (valuesFlipped xor thisPodInCase) {
            (status and 0x02) != 0
        } else {
            (status and 0x08) != 0
        }

        val leftCharging = if (valuesFlipped) (flags and 0x02) != 0 else (flags and 0x01) != 0
        val rightCharging = if (valuesFlipped) (flags and 0x01) != 0 else (flags and 0x02) != 0
        val caseCharging = (flags and 0x04) != 0

        val hasCaseContext = thisPodInCase || onePodInCase || bothPodsInCase
        val lidReliable = thisPodInCase || bothPodsInCase
        val lidState = when {
            !hasCaseContext -> LidState.NOT_IN_CASE
            !lidReliable -> LidState.UNKNOWN
            ((lidRaw shr 3) and 0x01) == 0 -> LidState.OPEN
            else -> LidState.CLOSED
        }

        return ParsedAd(
            model = model,
            leftPercent = nibbleToPercent(leftNibble),
            rightPercent = nibbleToPercent(rightNibble),
            casePercent = nibbleToPercent(caseBatteryNibble),
            leftCharging = leftCharging,
            rightCharging = rightCharging,
            caseCharging = caseCharging,
            leftInEar = leftInEar,
            rightInEar = rightInEar,
            bothPodsInCase = bothPodsInCase,
            lidState = lidState,
        )
    }

    private fun nibbleToPercent(value: Int): Int? = when {
        value == 15 -> null
        value > 10 -> 100
        else -> value * 10
    }
}
