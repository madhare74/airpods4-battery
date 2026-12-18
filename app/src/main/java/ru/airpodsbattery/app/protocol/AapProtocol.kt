package ru.airpodsbattery.app.protocol

/**
 * Чистый разбор протокола AAP (Apple Accessory Protocol, AACP) — того же, что используют
 * iPhone и приложения CAPod/LibrePods для прямого подключения к AirPods по L2CAP (PSM 0x1001).
 *
 * Формат кадра: [тип пакета le16][service le16][...]. Для типа 0x0004 (Message) байты 4-5 —
 * 16-битный код команды, далее payload. Батарея приходит в команде 0x0004 с точностью 1%.
 */
object AapProtocol {
    const val PACKET_TYPE_MESSAGE = 0x0004

    const val CMD_BATTERY_INFO = 0x0004
    const val CMD_EAR_DETECTION = 0x0006
    const val CMD_BUD_ROLE = 0x0008
    const val CMD_INFORMATION = 0x001D

    const val BATTERY_SINGLE = 0x01
    const val BATTERY_RIGHT = 0x02
    const val BATTERY_LEFT = 0x04
    const val BATTERY_CASE = 0x08

    const val PLACEMENT_IN_EAR = 0x00
    const val PLACEMENT_NOT_IN_EAR = 0x01
    const val PLACEMENT_IN_CASE = 0x02

    data class Message(val commandType: Int, val payload: ByteArray)

    data class BatteryEntry(val type: Int, val percent: Int, val charging: Int) {
        val isCharging: Boolean
            get() = charging == 0x01 || charging == 0x05
    }

    data class EarPlacements(val primary: Int, val secondary: Int)

    fun readLe16(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or ((data[offset + 1].toInt() and 0xFF) shl 8)

    fun parseMessage(raw: ByteArray): Message? {
        if (raw.size < 6) return null
        if (readLe16(raw, 0) != PACKET_TYPE_MESSAGE) return null
        val commandType = readLe16(raw, 4)
        val payload = if (raw.size > 6) raw.copyOfRange(6, raw.size) else ByteArray(0)
        return Message(commandType, payload)
    }

    /**
     * Разбор команды Battery Info (0x0004).
     * payload: [count] затем count записей по 5 байт: [type][reserved][percent][charging][reserved].
     * Значения percent > 100 (127 = заглушка, 255 = отключено) пропускаются.
     */
    fun parseBattery(payload: ByteArray): List<BatteryEntry> {
        if (payload.isEmpty()) return emptyList()
        val count = payload[0].toInt() and 0xFF
        val result = mutableListOf<BatteryEntry>()
        var offset = 1
        for (i in 0 until count) {
            if (offset + 5 > payload.size) break
            val type = payload[offset].toInt() and 0xFF
            val percent = payload[offset + 2].toInt() and 0xFF
            val charging = payload[offset + 3].toInt() and 0xFF
            offset += 5
            if (percent <= 100) result += BatteryEntry(type, percent, charging)
        }
        return result
    }

    fun parseEarDetection(payload: ByteArray): EarPlacements? {
        if (payload.size < 2) return null
        return EarPlacements(payload[0].toInt() and 0xFF, payload[1].toInt() and 0xFF)
    }

    /** 0x01 — левый наушник основной, 0x02 — правый. */
    fun parseBudRole(payload: ByteArray): Int? {
        if (payload.isEmpty()) return null
        return payload[0].toInt() and 0xFF
    }

    /**
     * Information (0x001D): пропускаем непечатаемый двоичный заголовок, далее строки через NUL:
     * [0] имя, [1] номер модели (например, A2564), [2] производитель, [3] серийный номер, ...
     */
    fun parseDeviceInfoStrings(payload: ByteArray): List<String> {
        var offset = 0
        while (offset < payload.size) {
            val b = payload[offset].toInt() and 0xFF
            if (b in 0x20..0x7E) break
            offset++
        }
        val strings = mutableListOf<String>()
        while (strings.size < 11 && offset < payload.size) {
            while (offset < payload.size && payload[offset] == 0.toByte()) offset++
            if (offset >= payload.size) break
            val start = offset
            while (offset < payload.size && payload[offset] != 0.toByte()) offset++
            strings += String(payload, start, offset - start, Charsets.UTF_8)
        }
        return strings
    }

    fun parseDeviceInfoModelNumber(payload: ByteArray): String? =
        parseDeviceInfoStrings(payload).getOrNull(1)?.takeIf { it.isNotBlank() }

    fun displayNameForModelNumber(modelNumber: String?): String? = when (modelNumber?.uppercase()) {
        "A2564", "A2565" -> "AirPods 3"
        else -> null
    }
}
