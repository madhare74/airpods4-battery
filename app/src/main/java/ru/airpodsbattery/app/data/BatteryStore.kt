package ru.airpodsbattery.app.data

import android.content.Context
import ru.airpodsbattery.app.model.AirPodsSnapshot
import ru.airpodsbattery.app.model.LidState
import ru.airpodsbattery.app.model.PodModel

object BatteryStore {
    private const val PREFS = "airpods_battery"
    private const val KEY_MODEL = "model"
    private const val KEY_DEVICE_NAME = "device_name"
    private const val KEY_LEFT = "left"
    private const val KEY_RIGHT = "right"
    private const val KEY_CASE = "case"
    private const val KEY_LEFT_CHARGING = "left_charging"
    private const val KEY_RIGHT_CHARGING = "right_charging"
    private const val KEY_CASE_CHARGING = "case_charging"
    private const val KEY_LEFT_IN_EAR = "left_in_ear"
    private const val KEY_RIGHT_IN_EAR = "right_in_ear"
    private const val KEY_BOTH_IN_CASE = "both_in_case"
    private const val KEY_LID = "lid"
    private const val KEY_UPDATED_AT = "updated_at"
    private const val NO_VALUE = -1

    fun save(context: Context, snapshot: AirPodsSnapshot) {
        prefs(context).edit()
            .putString(KEY_MODEL, snapshot.model.name)
            .putString(KEY_DEVICE_NAME, snapshot.deviceName)
            .putInt(KEY_LEFT, snapshot.leftPercent ?: NO_VALUE)
            .putInt(KEY_RIGHT, snapshot.rightPercent ?: NO_VALUE)
            .putInt(KEY_CASE, snapshot.casePercent ?: NO_VALUE)
            .putBoolean(KEY_LEFT_CHARGING, snapshot.leftCharging)
            .putBoolean(KEY_RIGHT_CHARGING, snapshot.rightCharging)
            .putBoolean(KEY_CASE_CHARGING, snapshot.caseCharging)
            .putBoolean(KEY_LEFT_IN_EAR, snapshot.leftInEar)
            .putBoolean(KEY_RIGHT_IN_EAR, snapshot.rightInEar)
            .putBoolean(KEY_BOTH_IN_CASE, snapshot.bothInCase)
            .putString(KEY_LID, snapshot.caseLid.name)
            .putLong(KEY_UPDATED_AT, snapshot.updatedAt)
            .apply()
    }

    fun load(context: Context): AirPodsSnapshot? {
        val p = prefs(context)
        if (!p.contains(KEY_UPDATED_AT)) return null
        val model = p.getString(KEY_MODEL, null)
            ?.let { name -> PodModel.entries.firstOrNull { it.name == name } }
            ?: return null
        val lid = p.getString(KEY_LID, LidState.UNKNOWN.name)
            ?.let { name -> LidState.entries.firstOrNull { it.name == name } }
            ?: LidState.UNKNOWN
        return AirPodsSnapshot(
            model = model,
            leftPercent = p.getInt(KEY_LEFT, NO_VALUE).takeIf { it >= 0 },
            rightPercent = p.getInt(KEY_RIGHT, NO_VALUE).takeIf { it >= 0 },
            casePercent = p.getInt(KEY_CASE, NO_VALUE).takeIf { it >= 0 },
            leftCharging = p.getBoolean(KEY_LEFT_CHARGING, false),
            rightCharging = p.getBoolean(KEY_RIGHT_CHARGING, false),
            caseCharging = p.getBoolean(KEY_CASE_CHARGING, false),
            leftInEar = p.getBoolean(KEY_LEFT_IN_EAR, false),
            rightInEar = p.getBoolean(KEY_RIGHT_IN_EAR, false),
            bothInCase = p.getBoolean(KEY_BOTH_IN_CASE, false),
            caseLid = lid,
            updatedAt = p.getLong(KEY_UPDATED_AT, 0L),
            deviceName = p.getString(KEY_DEVICE_NAME, null),
        )
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
