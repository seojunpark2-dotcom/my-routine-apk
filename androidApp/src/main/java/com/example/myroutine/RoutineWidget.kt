package com.example.myroutine

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONArray

class RoutineWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val prefs = context.getSharedPreferences("routines", Context.MODE_PRIVATE)
        val items = runCatching { JSONArray(prefs.getString("todos", "[]")) }.getOrDefault(JSONArray())
        val text = if (items.length() == 0) "할 일 없음" else (0 until minOf(items.length(), 4)).joinToString("\n") { "• ${items.getJSONObject(it).optString("title")}" }
        ids.forEach { id ->
            val view = RemoteViews(context.packageName, R.layout.routine_widget)
            view.setTextViewText(R.id.widget_items, text)
            val intent = Intent(context, MainActivity::class.java).putExtra("add_todo", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            view.setOnClickPendingIntent(R.id.widget_add, PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            manager.updateAppWidget(id, view)
        }
    }
}
