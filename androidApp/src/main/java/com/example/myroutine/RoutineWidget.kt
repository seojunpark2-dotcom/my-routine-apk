@file:Suppress("DEPRECATION")

package com.example.myroutine

import android.animation.ValueAnimator
import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import java.time.LocalDate
import android.content.res.Configuration
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val WIDGET_REVISION = "widgetRevision"
internal const val CELL_DP = 37f // 36dp checkbox + 1dp divider in widget_row.xml

// Keep the original provider name so upgrades retain existing task widgets.
class RoutineWidget : ListWidget(true)
class RoutineListWidget : ListWidget(false)

open class ListWidget(private val todos: Boolean) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        render(context, manager, ids, null)
    }

    internal fun render(context: Context, manager: AppWidgetManager, ids: IntArray, snapshot: RoutineData?) {
        if (ids.isEmpty()) return
        val content = WidgetContent(context, todos, snapshot, animate = snapshot != null)
        val motion = content.motion
        if (motion != null) {
            if (content.slide == null && content.burst == null) {
                currentMotion = null
            } else {
                // Replace only this collection's transient rows, using fresh data and widget IDs.
                val app = context.applicationContext
                Handler(Looper.getMainLooper()).postAtTime({
                    if (currentMotion === motion) {
                        currentMotion = null
                        render(app, manager, manager.getAppWidgetIds(ComponentName(app, javaClass)), null)
                    }
                }, motion.until)
            }
        }
        ids.forEach { id ->
            val views = content.header()
            // Each collection has one template. Only the checkbox fills in a write request.
            val tap = Intent(context, WidgetTapActivity::class.java).setData(widgetUri(id, todos))
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            views.setPendingIntentTemplate(R.id.widget_items, PendingIntent.getActivity(context, id, tap, flags))
            if (Build.VERSION.SDK_INT >= 31 && inlineWidgetRows(content.rows.size)) {
                val items = RemoteViews.RemoteCollectionItems.Builder().setViewTypeCount(2)
                content.rows.indices.forEach { items.addItem(it.toLong(), content.row(it, id)) }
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

private fun widgetDestination(context: Context, add: Boolean = false) = Intent(context, MainActivity::class.java)
    .setAction(if (add) "com.example.myroutine.ADD_TODO" else "com.example.myroutine.HOME")
    .putExtra(if (add) "add_todo" else "widget_home", true)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

internal fun Context.refreshWidgets(snapshot: RoutineData? = null) = renderWidgets(snapshot, null)

private fun Context.renderWidgets(snapshot: RoutineData?, motion: WidgetMotion?) {
    currentMotion = motion
    val manager = AppWidgetManager.getInstance(this)
    for (widget in listOf(RoutineWidget(), RoutineListWidget())) {
        val ids = manager.getAppWidgetIds(ComponentName(this, widget.javaClass))
        widget.render(this, manager, ids, snapshot)
    }
}

// The service-backed adapter can bind later than the inline adapter. Never persist motion.
private class WidgetMotion(val widgetId: Int, val action: WidgetCheck, val before: List<WidgetRow>) {
    val until = SystemClock.uptimeMillis() + if (action.checked) completionBurstMillis + 160 else completionSlideMillis + 300
}

@Volatile private var currentMotion: WidgetMotion? = null

private class WidgetContent(
    val context: Context, val todos: Boolean, snapshot: RoutineData? = null, animate: Boolean = true,
) {
    private val options = context.readSettings()
    private val today = LocalDateTime.now().routineDate(options)
    private val epoch = context.googlePrefs.getString("epoch", "").orEmpty()
    private val data = snapshot ?: runCatching { context.readRoutineData() }.getOrNull()
    val rows = data?.widgetRows(todos, today, options.completedLast).orEmpty()
    val motion = currentMotion?.takeIf {
        animate && it.action.todos == todos && it.action.day == today.toString() && it.action.epoch == epoch &&
            SystemClock.uptimeMillis() < it.until
    }
    val slide = motion?.let { widgetSlide(it.before, rows, it.action.key) }
    val burst = motion?.takeIf { it.action.checked }?.let { widgetBurst(it.before, rows, it.action.key) }
    private val light = when (options.widgetTheme) {
        "light" -> true
        "dark" -> false
        else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK != Configuration.UI_MODE_NIGHT_YES
    }
    private val foreground = if (light) 0xff1f2225.toInt() else 0xffeaeaec.toInt()
    private val muted = if (light) 0xff676c74.toInt() else 0xff81868d.toInt()

    private fun open(add: Boolean): PendingIntent {
        return PendingIntent.getActivity(context, if (add) 1 else 2, widgetDestination(context, add),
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
        val home = open(false)
        setOnClickPendingIntent(R.id.widget_background, home)
        setOnClickPendingIntent(R.id.widget_header, home)
        setOnClickPendingIntent(R.id.widget_body, home)
        setOnClickPendingIntent(R.id.widget_empty, home)
        if (todos) setOnClickPendingIntent(R.id.widget_add, open(true))
    }

    fun row(index: Int, widgetId: Int): RemoteViews {
        if (motion == null || currentMotion !== motion || SystemClock.uptimeMillis() >= motion.until)
            return paint(index, true)
        val layers = slide?.layers(index).orEmpty()
        val papers = if (motion.widgetId == widgetId) burst?.layers(context, index).orEmpty() else emptyList()
        if (layers.isEmpty() && papers.isEmpty()) return paint(index, true)
        return RemoteViews(context.packageName, R.layout.widget_slide).apply {
            removeAllViews(R.id.widget_layers)
            if (layers.isEmpty()) addView(R.id.widget_layers, paint(index, false))
            for (layer in layers) {
                val layout = if (layer.delta > 0) R.layout.widget_down else R.layout.widget_up
                val track = RemoteViews(context.packageName, layout)
                val offset = layer.index - index
                val distance = abs(layer.delta)
                // The flipper translates by 100% of its child's height, clipped to one cell.
                if (Build.VERSION.SDK_INT >= 31) {
                    track.setViewLayoutHeight(R.id.widget_track, distance * CELL_DP, TypedValue.COMPLEX_UNIT_DIP)
                    track.setViewLayoutMargin(R.id.widget_track, RemoteViews.MARGIN_TOP, offset * CELL_DP, TypedValue.COMPLEX_UNIT_DIP)
                } else {
                    val height = (context.resources.displayMetrics.density * CELL_DP).roundToInt()
                    track.setViewPadding(R.id.widget_flipper, 0, offset * height, 0, (1 - offset - distance) * height)
                }
                val copy = paint(layer.index, false)
                if (layer.index == slide?.to) {
                    copy.setInt(R.id.widget_row, "setBackgroundColor", if (light) -1 else 0xff1e2124.toInt())
                }
                track.addView(R.id.widget_track, copy)
                track.setDisplayedChild(R.id.widget_flipper, 0)
                addView(R.id.widget_layers, track)
            }
            papers.forEach { addView(R.id.widget_layers, it) }
            targets(rows[index], badge(rows[index]), moving = layers.isNotEmpty())
        }
    }

    private fun badge(item: WidgetRow) = when {
        item.deadline.isNotEmpty() -> item.deadline
        item.time.isNotBlank() && !options.use24Hour ->
            LocalTime.parse(item.time).format(DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN))
        else -> item.time.take(5)
    }

    private fun paint(index: Int, interactive: Boolean) = RemoteViews(context.packageName, R.layout.widget_row).apply {
        val item = rows[index]
        val color = item.color?.let { routineColors[it].toInt() } ?: 0xffed5e40.toInt()
        val badge = badge(item)
        setImageViewResource(R.id.widget_check, if (item.checked) R.drawable.widget_check_on else R.drawable.widget_check_off)
        setInt(R.id.widget_check, "setColorFilter", color)
        setInt(R.id.widget_divider, "setBackgroundColor", if (light) 0x16000000 else 0xff2e3134.toInt())
        setViewVisibility(R.id.widget_divider, if (index == rows.lastIndex) View.INVISIBLE else View.VISIBLE)
        setTextViewText(R.id.widget_name, item.title.take(256))
        setTextColor(R.id.widget_name, if (item.checked) muted else foreground)
        setInt(R.id.widget_name, "setPaintFlags", Paint.ANTI_ALIAS_FLAG or
            if (item.checked) Paint.STRIKE_THRU_TEXT_FLAG else 0)
        setTextViewText(R.id.widget_badge, badge)
        setTextColor(R.id.widget_badge, if (item.checked || light) muted else 0xffa0a2a7.toInt())
        setViewVisibility(R.id.widget_badge, if (badge.isEmpty()) View.GONE else View.VISIBLE)
        if (interactive) targets(item, badge)
    }

    private fun RemoteViews.targets(item: WidgetRow, badge: String, moving: Boolean = false) {
        val action = if (item.checked) "완료 취소" else "완료"
        setContentDescription(R.id.widget_row, "${item.title.take(256)} $badge 홈 열기")
        setContentDescription(R.id.widget_check, "${item.title.take(256)} $action")
        setOnClickFillInIntent(R.id.widget_row, Intent().putExtra("target", "home"))
        // The launcher can start drawing late. A travelling row must never send a neighbour's key.
        val check = Intent().putExtra("target", "check").putExtra("key", item.key)
            .putExtra("checked", !item.checked).putExtra("epoch", epoch).putExtra("day", today.toString())
        if (moving) {
            setOnClickFillInIntent(R.id.widget_check, Intent().putExtra("target", "settle"))
            // The launcher switches to the final target after the 250ms slide, even if paper is still falling.
            if (burst != null) {
                val settled = RemoteViews(context.packageName, R.layout.widget_settled_check)
                settled.setOnClickFillInIntent(R.id.widget_settled_check, check)
                addView(R.id.widget_layers, settled)
            }
        } else {
            setOnClickFillInIntent(R.id.widget_check, check)
        }
    }
}

// Older launchers and very long lists request one row at a time instead of a large Binder transaction.
class WidgetItemsService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent) = object : RemoteViewsFactory {
        private val todos = intent.data?.host == "tasks"
        private val widgetId = intent.data?.lastPathSegment?.toIntOrNull() ?: -1
        private var content: WidgetContent? = null
        override fun onCreate() = Unit
        override fun onDataSetChanged() { content = WidgetContent(applicationContext, todos) }
        override fun onDestroy() { content = null }
        override fun getCount() = content?.rows?.size ?: 0
        override fun getViewAt(position: Int) = content?.let { if (position in it.rows.indices) it.row(position, widgetId) else null }
        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount() = 2
        override fun getItemId(position: Int) = position.toLong()
        override fun hasStableIds() = false
    }
}

internal sealed interface WidgetTap {
    data object Home : WidgetTap
    data object Settle : WidgetTap
}

internal fun widgetTap(
    target: String?, todos: Boolean, key: String?, checked: Boolean?, epoch: String?, day: String?,
): WidgetTap? = when {
    target == "home" -> WidgetTap.Home
    target == "settle" -> WidgetTap.Settle
    target == "check" && !key.isNullOrBlank() && checked != null && epoch != null && day != null ->
        WidgetCheck(epoch, day, todos, key, checked)
    else -> null
}

internal data class WidgetCheck(
    val epoch: String, val day: String, val todos: Boolean, val key: String, val checked: Boolean
) : WidgetTap {
    fun applyTo(prefs: SharedPreferences, currentEpoch: String, today: LocalDate,
                beforeChange: (RoutineData) -> Unit = {}): RoutineData? {
        if (epoch != currentEpoch || day != today.toString()) return null
        val data = runCatching { prefs.readRoutineData { error("Open app for legacy repair") } }.getOrNull() ?: return null
        val updated = data.setWidgetChecked(todos, today, key, checked)
        if (updated == data) return null
        beforeChange(data)
        prefs.edit().putRoutineData(updated)
            .putLong(WIDGET_REVISION, prefs.getLong(WIDGET_REVISION, 0L) + 1).apply()
        return updated
    }
}

// A non-exported, no-display activity lets the launcher open Home directly without
// asking a background broadcast receiver to start an activity.
class WidgetTapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (savedInstanceState == null) dispatchTap()
        } finally {
            finish()
        }
    }

    private fun dispatchTap() {
        val uri = intent.data ?: return
        val id = uri.lastPathSegment?.toIntOrNull() ?: return
        val todos = uri.host == "tasks"
        if (uri != widgetUri(id, todos)) return
        val provider = if (todos) RoutineWidget::class.java else RoutineListWidget::class.java
        val context = applicationContext
        val manager = AppWidgetManager.getInstance(context)
        if (manager.getAppWidgetInfo(id)?.provider != ComponentName(context, provider)) return
        val action = widgetTap(
            intent.getStringExtra("target"), todos, intent.getStringExtra("key"),
            intent.extras?.get("checked") as? Boolean,
            intent.getStringExtra("epoch"), intent.getStringExtra("day"),
        ) ?: return
        if (action == WidgetTap.Home) {
            startActivity(widgetDestination(this))
            return
        }
        if (action == WidgetTap.Settle) {
            // Recover the static row if the host kept a cached animation after process death.
            if (SystemClock.uptimeMillis() >= (currentMotion?.until ?: 0L)) context.refreshWidgets()
            return
        }
        if (action !is WidgetCheck) return
        val options = context.readSettings()
        val today = LocalDateTime.now().routineDate(options)
        var nextMotion: WidgetMotion? = null
        val updated = action.applyTo(context.routinePreferences(), context.googlePrefs.getString("epoch", "").orEmpty(), today) { before ->
            nextMotion = if (ValueAnimator.areAnimatorsEnabled() && (action.checked || todos || options.completedLast))
                WidgetMotion(id, action, before.widgetRows(todos, today, options.completedLast)) else null
        }
        val active = currentMotion
        if (updated == null && skipWidgetReplay(action, active?.action, active?.until ?: 0, SystemClock.uptimeMillis())) return
        if (updated != null) context.rescheduleRoutineAlerts(updated)
        context.renderWidgets(updated, nextMotion)
    }
}
