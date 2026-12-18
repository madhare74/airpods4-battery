package ru.airpodsbattery.app.scan

data class ScanDiagnostics(
    val allResults: Int = 0,
    val appleAds: Int = 0,
    val parsedAds: Int = 0,
    val appleSamples: List<String> = emptyList(),
    val deviceSamples: List<String> = emptyList(),
    val lastErrorCode: Int? = null,
    val offloadFilteringSupported: Boolean = false,
    val offloadBatchingSupported: Boolean = false,
)
