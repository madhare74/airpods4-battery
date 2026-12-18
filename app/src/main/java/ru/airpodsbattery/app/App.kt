package ru.airpodsbattery.app

import android.app.Application
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ловит необработанные исключения, сохраняет краткий отчёт в SharedPreferences,
 * чтобы показать его в приложении (карточка «Последняя ошибка приложения»).
 */
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val trace = throwable.stackTraceToString().take(1800)
                val stamp = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
                prefs(this).edit()
                    .putString(KEY_LAST_CRASH, "$stamp ${throwable.javaClass.name}: ${throwable.message}\n$trace")
                    .apply()
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val PREFS = "airpods_battery"
        private const val KEY_LAST_CRASH = "last_crash"

        fun lastCrash(context: Context): String? =
            prefs(context).getString(KEY_LAST_CRASH, null)

        fun clearLastCrash(context: Context) {
            prefs(context).edit().remove(KEY_LAST_CRASH).apply()
        }

        private fun prefs(context: Context) =
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }
}
