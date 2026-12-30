package com.example.myroutine

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

internal data class AppSettings(
    val theme: String = "system",
    val widgetTheme: String = "system",
    val firstTab: Int = 0,
    val weekStart: Int = 1,
    val dayEndMinutes: Int = 0,
    val use24Hour: Boolean = true,
    val completedLast: Boolean = true,
    val showTodos: Boolean = true,
    val assignDate: Boolean = false,
    val dailyAlert: Boolean = false,
    val alertMinutes: Int = 540,
)

private val Context.settingsStore
    get() = getSharedPreferences("display_preferences", Context.MODE_PRIVATE)

internal fun Context.readSettings() = settingsStore.readDisplaySettings()

internal fun android.content.SharedPreferences.readDisplaySettings() =
    AppSettings(
        theme = getString("theme", null) ?: "system",
        widgetTheme = getString("widgetTheme", null) ?: "system",
        firstTab = getInt("firstTab", 0).coerceIn(0, 3),
        weekStart = getInt("weekStart", 1).coerceIn(1, 7),
        dayEndMinutes = getInt("dayEndMinutes", 0).coerceIn(0, 1439),
        use24Hour = getBoolean("use24Hour", true),
        completedLast = getBoolean("completedLast", true),
        showTodos = getBoolean("showTodos", true),
        assignDate = getBoolean("assignDate", false),
        dailyAlert = getBoolean("dailyAlert", false),
        alertMinutes = getInt("alertMinutes", 540).coerceIn(0, 1439),
    )

internal fun android.content.SharedPreferences.writeDisplaySettings(value: AppSettings) {
    edit()
        .putString("theme", value.theme)
        .putString("widgetTheme", value.widgetTheme)
        .putInt("firstTab", value.firstTab)
        .putInt("weekStart", value.weekStart)
        .putInt("dayEndMinutes", value.dayEndMinutes)
        .putBoolean("use24Hour", value.use24Hour)
        .putBoolean("completedLast", value.completedLast)
        .putBoolean("showTodos", value.showTodos)
        .putBoolean("assignDate", value.assignDate)
        .putBoolean("dailyAlert", value.dailyAlert)
        .putInt("alertMinutes", value.alertMinutes)
        .apply()
}

internal fun Context.saveSettings(value: AppSettings) {
    val refreshWidget = readSettings().widgetTheme != value.widgetTheme
    settingsStore.writeDisplaySettings(value)
    if (refreshWidget) {
        val widgets = AppWidgetManager.getInstance(this)
        RoutineWidget().onUpdate(this, widgets, widgets.getAppWidgetIds(ComponentName(this, RoutineWidget::class.java)))
    }
}
