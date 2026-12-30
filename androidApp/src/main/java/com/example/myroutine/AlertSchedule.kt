package com.example.myroutine

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

private fun LocalDate.atMinute(minutes: Int): LocalDateTime =
    atTime(minutes / 60, minutes % 60)

internal fun LocalDateTime.routineDate(settings: AppSettings) =
    minusMinutes(settings.dayEndMinutes.toLong()).toLocalDate()

private fun alertsOn(day: LocalDate, options: AppSettings, data: RoutineData): List<Pair<LocalDateTime, String>> =
    buildList {
        fun append(time: String, title: String) {
            val localTime = runCatching { LocalTime.parse(time) }.getOrNull() ?: return
            val at = day.atTime(localTime).withSecond(0).withNano(0)
            add((if (at.routineDate(options) < day) at.plusDays(1) else at) to title)
        }
        data.routines.forEach {
            if (it.remind && it.status == "active" && it.occursOn(day) && it.completionKey(day) !in data.checks) {
                append(it.time, it.title)
            }
        }
        data.todos.forEach {
            if (it.remind && it.key !in data.checks && it.effectiveDate(day, false) == day) {
                append(it.time, it.title)
            }
        }
    }

internal fun alertTitles(at: LocalDateTime, options: AppSettings, data: RoutineData): List<String> =
    alertsOn(at.routineDate(options), options, data).filter { it.first == at }.map { it.second }

internal fun nextAlertTime(now: LocalDateTime, options: AppSettings, data: RoutineData): LocalDateTime? {
    val nextDaily = if (options.dailyAlert) {
        val today = now.toLocalDate().atMinute(options.alertMinutes)
        if (today <= now) today.plusDays(1) else today
    } else null
    if (data.routines.none { it.remind && it.status == "active" } &&
        data.todos.none { it.remind && it.key !in data.checks }) return nextDaily
    val day = now.routineDate(options)
    // Re-evaluate recurring schedules at the next day boundary, even on days off.
    val nextItem = alertsOn(day, options, data).map { it.first }.filter { it > now }.minOrNull()
        ?: day.plusDays(1).atMinute(options.dayEndMinutes)
    return if (nextDaily == null) nextItem else minOf(nextDaily, nextItem)
}
