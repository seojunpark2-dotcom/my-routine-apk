package com.example.myroutine

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.widget.RemoteViews
import org.json.JSONArray

class RoutineWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.routinePreferences()
        val items = runCatching { JSONArray(prefs.getString("todos", "[]")) }.getOrDefault(JSONArray())
        val text = if (items.length() == 0) "할 일 없음" else (0 until minOf(items.length(), 4)).joinToString("\n") { "• ${items.getJSONObject(it).optString("title")}" }
        val light = when (context.readSettings().widgetTheme) {
            "light" -> true
            "dark" -> false
            else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
        }
        val foreground = if (light) 0xff1e2225.toInt() else 0xfff3f3f4.toInt()
        ids.forEach { id ->
            val view = RemoteViews(context.packageName, R.layout.routine_widget)
            view.setInt(R.id.widget_background, "setBackgroundColor", if (light) 0xfff3f3f4.toInt() else 0xff1e2225.toInt())
            view.setTextColor(R.id.widget_items, foreground)
            view.setTextColor(R.id.widget_title, foreground)
            view.setTextColor(R.id.widget_add, foreground)
            view.setTextViewText(R.id.widget_items, text)
            val intent = Intent(context, MainActivity::class.java).putExtra("add_todo", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            view.setOnClickPendingIntent(R.id.widget_add, PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(id, view)
        }
    }
}
