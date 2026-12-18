package ru.airpodsbattery.app.scan

import ru.airpodsbattery.app.model.AirPodsSnapshot
import ru.airpodsbattery.app.model.PodModel
import ru.airpodsbattery.app.protocol.ParsedAd

/**
 * Собирает последние значения из потока рекламных пакетов.
 * Если в очередном пакете процент не передан (15), остаётся последнее известное значение.
 */
class ScanAccumulator {
    private val snapshots = mutableMapOf<PodModel, AirPodsSnapshot>()

    var current: AirPodsSnapshot? = null
        private set

    fun merge(ad: ParsedAd): AirPodsSnapshot {
        val now = System.currentTimeMillis()
        val prev = snapshots[ad.model]
        val next = if (prev == null) {
            AirPodsSnapshot(
                model = ad.model,
                leftPercent = ad.leftPercent,
                rightPercent = ad.rightPercent,
                casePercent = ad.casePercent,
                leftCharging = ad.leftCharging,
                rightCharging = ad.rightCharging,
                caseCharging = ad.caseCharging,
                leftInEar = ad.leftInEar,
                rightInEar = ad.rightInEar,
                bothInCase = ad.bothPodsInCase,
                caseLid = ad.lidState,
                updatedAt = now,
            )
        } else {
            prev.copy(
                leftPercent = ad.leftPercent ?: prev.leftPercent,
                rightPercent = ad.rightPercent ?: prev.rightPercent,
                casePercent = ad.casePercent ?: prev.casePercent,
                leftCharging = ad.leftCharging,
                rightCharging = ad.rightCharging,
                caseCharging = ad.caseCharging,
                leftInEar = ad.leftInEar,
                rightInEar = ad.rightInEar,
                bothInCase = ad.bothPodsInCase,
                caseLid = ad.lidState,
                updatedAt = now,
            )
        }
        snapshots[ad.model] = next
        current = next
        return next
    }
}
