@file:Suppress("DEPRECATION")

package com.example.myroutine

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import java.time.LocalDate
import android.content.res.Configuration
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val WIDGET_REVISION = "widgetRevision"

// Keep the original provider name so upgrades retain existing task widgets.
class RoutineWidget : ListWidget(true)
class RoutineListWidget : ListWidget(false)

open class ListWidget(private val todos: Boolean) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids, null)
    }

    internal fun render(context: Context, manager: AppWidgetManager, ids: IntArray, snapshot: RoutineData?) {
        if (ids.isEmpty()) return
        val content = WidgetContent(context, todos, snapshot)
        ids.forEach { id ->
            val views = content.header()
            // A collection supplies the individual row key through a fill-in intent.
            val toggle = Intent(context, WidgetCheckReceiver::class.java).setData(widgetUri(id, todos))
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            views.setPendingIntentTemplate(R.id.widget_items, PendingIntent.getBroadcast(context, id, toggle, flags))
            if (Build.VERSION.SDK_INT >= 31 && content.rows.size <= 100) {
                val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(1)
                content.rows.indices.forEach { items.addItem(it.toLong(), content.row(it)) }
                views.setRemoteAdapter(R.id.widget_items, items.build())
                manager.updateAppWidget(id, views)
            } else {
                val service = Intent(context, WidgetItemsService::class.java).setData(widgetUri(id, todos))
                views.setRemoteAdapter(R.id.widget_items, service)
                manager.updateAppWidget(id, views)
                manager.notifyAppWidgetViewDataChanged(id, R.id.widget_items)
            }
        }
    }
}

private fun widgetUri(id: Int, todos: Boolean) = Uri.parse("myroutine://${if (todos) "tasks" else "routines"}/$id")

internal fun Context.refreshWidgets(snapshot: RoutineData? = null) {
    val manager = AppWidgetManager.getInstance(this)
    for (widget in listOf(RoutineWidget(), RoutineListWidget())) {
        val ids = manager.getAppWidgetIds(ComponentName(this, widget.javaClass))
        widget.render(this, manager, ids, snapshot)
    }
}

private class WidgetContent(val context: Context, val todos: Boolean, snapshot: RoutineData? = null) {
    private val options = context.readSettings()
    private val today = LocalDateTime.now().routineDate(options)
    private val epoch = context.googlePrefs.getString("epoch", "").orEmpty()
    private val data = snapshot ?: runCatching { context.readRoutineData() }.getOrNull()
    val rows = data?.widgetRows(todos, today, options.completedLast).orEmpty()
    private val light = when (options.widgetTheme) {
        "light" -> true
        "dark" -> false
        else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
    }
    private val foreground = if (light) 0xff1f2225.toInt() else 0xffeaeaec.toInt()
    private val muted = if (light) 0xff676c74.toInt() else 0xff81868d.toInt()

    private fun open(add: Boolean): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(if (add) "com.example.myroutine.ADD_TODO" else "com.example.myroutine.HOME")
            .putExtra(if (add) "add_todo" else "widget_home", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, if (add) 1 else 2, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun header() = RemoteViews(context.packageName, R.layout.routine_widget).apply {
        val title = if (todos) "할 일" else "루틴"
        setInt(R.id.widget_background, "setBackgroundResource", if (light) R.drawable.widget_light else R.drawable.widget_dark)
        setTextColor(R.id.widget_title, foreground)
        setTextColor(R.id.widget_progress, muted)
        setTextColor(R.id.widget_add, foreground)
        setTextColor(R.id.widget_empty, muted)
        setTextViewText(R.id.widget_title, title)
        setTextViewText(R.id.widget_progress, "${rows.count { it.checked }}/${rows.size}")
        setTextViewText(R.id.widget_empty, if (data == null) "앱에서 기록 확인" else "$title 없음")
        setEmptyView(R.id.widget_items, R.id.widget_empty)
        setViewVisibility(R.id.widget_add, if (todos) View.VISIBLE else View.GONE)
        setOnClickPendingIntent(R.id.widget_header, open(false))
        setOnClickPendingIntent(R.id.widget_empty, open(false))
        if (todos) setOnClickPendingIntent(R.id.widget_add, open(true))
    }

    fun row(index: Int) = RemoteViews(context.packageName, R.layout.widget_row).apply {
        val item = rows[index]
        val color = item.color?.let { routineColors[it].toInt() } ?: 0xffed5e40.toInt()
        val badge = when {
            item.deadline.isNotEmpty() -> item.deadline
            item.time.isNotBlank() && !options.use24Hour ->
                LocalTime.parse(item.time).format(DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN))
            else -> item.time.take(5)
        }
        setInt(R.id.widget_stripe, "setBackgroundColor", if (item.checked) color and 0x33ffffff else color)
        setInt(R.id.widget_divider, "setBackgroundColor", if (light) 0x16000000 else 0xff2e3134.toInt())
        setViewVisibility(R.id.widget_divider, if (index == rows.lastIndex) View.INVISIBLE else View.VISIBLE)
        setTextViewText(R.id.widget_name, item.title.take(256))
        setTextColor(R.id.widget_name, if (item.checked) muted else foreground)
        setInt(R.id.widget_name, "setPaintFlags", Paint.ANTI_ALIAS_FLAG or
            if (item.checked) Paint.STRIKE_THRU_TEXT_FLAG else 0)
        setTextViewText(R.id.widget_badge, badge)
        setTextColor(R.id.widget_badge, if (item.checked || light) muted else 0xffa0a2a7.toInt())
        setViewVisibility(R.id.widget_badge, if (badge.isEmpty()) View.GONE else View.VISIBLE)
        val action = if (item.checked) "완료 취소" else "완료"
        setContentDescription(R.id.widget_row, "${item.title.take(256)} $badge $action")
        setOnClickFillInIntent(R.id.widget_row, Intent().putExtra("key", item.key)
            .putExtra("checked", !item.checked).putExtra("epoch", epoch).putExtra("day", today.toString()))
    }
}

// Older launchers and very long lists request one row at a time instead of a large Binder transaction.
class WidgetItemsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent) = object : RemoteViewsFactory {
        private val todos = intent.data?.host == "tasks"
        private var content: WidgetContent? = null
        override fun onCreate() = Unit
        override fun onDataSetChanged() { content = WidgetContent(applicationContext, todos) }
        override fun onDestroy() { content = null }
        override fun getCount() = content?.rows?.size ?: 0
        override fun getViewAt(position: Int) = content?.let { if (position in it.rows.indices) it.row(position) else null }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 1
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
    }
}

internal data class WidgetCheck(
    val epoch: String, val day: String, val todos: Boolean, val key: String, val checked: Boolean
) {
    fun applyTo(prefs: SharedPreferences, currentEpoch: String, today: LocalDate): RoutineData? {
        if (epoch != currentEpoch || day != today.toString()) return null
        val data = runCatching { prefs.readRoutineData { error("Open app for legacy repair") } }.getOrNull() ?: return null
        val updated = data.setWidgetChecked(todos, today, key, checked)
        if (updated == data) return null
        prefs.edit().putRoutineData(updated)
            .putLong(WIDGET_REVISION, prefs.getLong(WIDGET_REVISION, 0L) + 1).apply()
        return updated
    }
}

class WidgetCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.data ?: return
        val id = uri.lastPathSegment?.toIntOrNull() ?: return
        val todos = uri.host == "tasks"
        val provider = if (todos) RoutineWidget::class.java else RoutineListWidget::class.java
        val manager = AppWidgetManager.getInstance(context)
        if (manager.getAppWidgetInfo(id)?.provider != ComponentName(context, provider)) return
        val key = intent.getStringExtra("key") ?: return
        val today = LocalDateTime.now().routineDate(context.readSettings())
        val action = WidgetCheck(intent.getStringExtra("epoch") ?: return, intent.getStringExtra("day") ?: return,
            todos, key, intent.getBooleanExtra("checked", false))
        if (!intent.hasExtra("checked")) return
        val updated = action.applyTo(context.routinePreferences(), context.googlePrefs.getString("epoch", "").orEmpty(), today)
        if (updated != null) context.rescheduleRoutineAlerts(updated)
        context.refreshWidgets(updated)
    }
}
