package ru.airpodsbattery.app.scan

data class ApplePacketSample(
    val hex: String,
    val address: String,
    val rssi: Int,
    val count: Int,
)

data class ScanDiagnostics(
    val allResults: Int = 0,
    val appleAds: Int = 0,
    val parsedAds: Int = 0,
    val appleSamples: List<ApplePacketSample> = emptyList(),
    val appleTypeCounts: Map<Int, Int> = emptyMap(),
    val deviceSamples: List<String> = emptyList(),
    val bondedDevices: List<String> = emptyList(),
    val lastErrorCode: Int? = null,
    val offloadFilteringSupported: Boolean = false,
    val offloadBatchingSupported: Boolean = false,
)
