package `in`.evorez.browser.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import `in`.evorez.browser.MainActivity
import `in`.evorez.browser.R

/** The home-screen widget: the EVO emblem, a search pill and quick new-tab actions. */
class EvoWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) manager.updateAppWidget(id, views(context))
    }

    companion object {
        fun views(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_evo)

            fun action(viewId: Int, act: String) {
                val intent = Intent(context, MainActivity::class.java).apply {
                    action = act
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val pending = PendingIntent.getActivity(
                    context, act.hashCode(), intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                views.setOnClickPendingIntent(viewId, pending)
            }

            action(R.id.widget_logo, MainActivity.ACTION_WIDGET_SEARCH)
            action(R.id.widget_search, MainActivity.ACTION_WIDGET_SEARCH)
            action(R.id.widget_new_tab, MainActivity.ACTION_WIDGET_NEW_TAB)
            action(R.id.widget_private, MainActivity.ACTION_WIDGET_PRIVATE)
            return views
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, EvoWidgetProvider::class.java))
            for (id in ids) manager.updateAppWidget(id, views(context))
        }
    }
}
