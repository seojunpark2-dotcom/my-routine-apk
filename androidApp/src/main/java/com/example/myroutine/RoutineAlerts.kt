package com.example.myroutine

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.LocalDateTime
import java.time.ZoneId

private const val DUE = "com.example.myroutine.REMINDER"
internal const val DAILY_CHANNEL = "daily"
internal const val ITEM_CHANNEL = "routine"

internal fun Context.alertManager(): NotificationManager {
    val manager = requireNotNull(getSystemService(NotificationManager::class.java))
    manager.createNotificationChannels(listOf(
        NotificationChannel(DAILY_CHANNEL, "오늘의 알림", NotificationManager.IMPORTANCE_DEFAULT),
        NotificationChannel(ITEM_CHANNEL, "루틴 및 할 일", NotificationManager.IMPORTANCE_HIGH).apply {
            enableVibration(true)
        }
    ))
    return manager
}

internal fun Context.rescheduleRoutineAlerts(snapshot: RoutineData? = null) {
    val manager = getSystemService(AlarmManager::class.java) ?: return
    val next = if (getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true) {
        (snapshot ?: runCatching { readRoutineData() }.getOrNull())?.let { nextAlertTime(LocalDateTime.now(), readSettings(), it) }
    } else null
    val intent = Intent(this, RoutineAlerts::class.java).setAction(DUE)
    if (next != null) intent.putExtra("when", next.toString())
    val operation = PendingIntent.getBroadcast(
        this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    if (next == null) manager.cancel(operation)
    else manager.setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), operation
    )
}

class RoutineAlerts : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DUE) context.refreshWidgets()
        if (intent.action == DUE) {
            val at = intent.getStringExtra("when")?.let { LocalDateTime.parse(it) }
            if (at != null && !at.isBefore(LocalDateTime.now().minusHours(2))) {
                val options = context.readSettings()
                if (options.dailyAlert && options.alertMinutes == at.hour * 60 + at.minute) {
                    notify(context, DAILY_CHANNEL, "오늘의 알림", "오늘의 루틴과 할 일을 확인해 보세요.")
                }
                val titles = runCatching { context.readRoutineData() }.getOrNull()
                    ?.let { alertTitles(at, options, it) }.orEmpty()
                if (titles.isNotEmpty()) {
                    notify(context, ITEM_CHANNEL, "루틴 및 할 일", titles.joinToString(" · "))
                }
            }
        }
        context.rescheduleRoutineAlerts()
    }

    private fun notify(context: Context, channel: String, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.alertManager()
        val launch = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notice = Notification.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_routine_alert)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(launch)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .build()
        manager.notify(channel.hashCode(), notice)
    }
}
