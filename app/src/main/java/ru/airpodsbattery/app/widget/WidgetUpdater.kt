package ru.airpodsbattery.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import ru.airpodsbattery.app.MainActivity
import ru.airpodsbattery.app.QuickScanActivity
import ru.airpodsbattery.app.R
import ru.airpodsbattery.app.data.BatteryStore
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object WidgetUpdater {
    fun update(context: Context, manager: AppWidgetManager, widgetId: Int) {
        val views = RemoteViews(context.packageName, R.layout.widget_battery)
        val saved = BatteryStore.load(context)

        views.setTextViewText(
            R.id.widget_title,
            saved?.model?.displayName ?: context.getString(R.string.app_name),
        )
        views.setTextViewText(
            R.id.widget_time,
            saved?.let { formatTimestamp(it.updatedAt) } ?: "",
        )

        bindValue(views, saved?.leftPercent, R.id.widget_value_left, R.id.widget_bar_left)
        bindValue(views, saved?.rightPercent, R.id.widget_value_right, R.id.widget_bar_right)
        bindValue(views, saved?.casePercent, R.id.widget_value_case, R.id.widget_bar_case)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val refreshIntent = Intent(context, QuickScanActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
            )
        }
        val immutable = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        views.setOnClickPendingIntent(
            R.id.widget_root,
            PendingIntent.getActivity(context, 101, openIntent, immutable),
        )
        views.setOnClickPendingIntent(
            R.id.widget_refresh,
            PendingIntent.getActivity(context, 102, refreshIntent, immutable),
        )

        manager.updateAppWidget(widgetId, views)
    }

    private fun bindValue(views: RemoteViews, percent: Int?, valueId: Int, barId: Int) {
        views.setTextViewText(valueId, percent?.let { "$it%" } ?: "—")
        views.setProgressBar(barId, 100, percent ?: 0, false)
    }

    private fun formatTimestamp(timestamp: Long): String {
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = timestamp }
        val sameDay = now.get(Calendar.YEAR) == then.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "'обн.' HH:mm" else "'обн.' dd.MM HH:mm"
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(timestamp))
    }
}
