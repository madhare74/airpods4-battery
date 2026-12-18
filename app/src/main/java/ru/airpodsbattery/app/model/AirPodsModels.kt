package ru.airpodsbattery.app.model

enum class PodModel(val code: Int, val displayName: String) {
    AIRPODS_3(0x1320, "AirPods 3"),
    AIRPODS_4(0x1920, "AirPods 4"),
    AIRPODS_4_ANC(0x1B20, "AirPods 4 ANC"),
    UNKNOWN(0, "AirPods");

    companion object {
        fun fromCode(code: Int): PodModel? = entries.firstOrNull { it != UNKNOWN && it.code == code }
    }
}

enum class LidState { OPEN, CLOSED, NOT_IN_CASE, UNKNOWN }

data class AirPodsSnapshot(
    val model: PodModel,
    val leftPercent: Int?,
    val rightPercent: Int?,
    val casePercent: Int?,
    val leftCharging: Boolean,
    val rightCharging: Boolean,
    val caseCharging: Boolean,
    val leftInEar: Boolean,
    val rightInEar: Boolean,
    val bothInCase: Boolean,
    val caseLid: LidState,
    val updatedAt: Long,
    val deviceName: String? = null,
) {
    val title: String
        get() = deviceName?.takeIf { it.isNotBlank() } ?: model.displayName
}
