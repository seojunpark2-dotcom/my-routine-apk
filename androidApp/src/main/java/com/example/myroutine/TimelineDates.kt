package com.example.myroutine

import java.time.LocalDate
import java.time.YearMonth

internal fun timelineWeeks(today: LocalDate, weekStart: Int = 1, weeks: Int = 22): List<List<LocalDate?>> {
    val first = today.minusDays(((today.dayOfWeek.value - weekStart + 7) % 7).toLong()).minusWeeks(weeks - 1L)
    return List(weeks) { week ->
        List(7) { day -> first.plusDays(week * 7L + day).takeIf { it <= today } }
    }
}

internal fun timelineMonth(month: YearMonth, weekStart: Int = 1): List<List<LocalDate?>> {
    val leading = (month.atDay(1).dayOfWeek.value - weekStart + 7) % 7
    return List((leading + month.lengthOfMonth() + 6) / 7) { week ->
        List(7) { day ->
            val number = week * 7 + day + 1 - leading
            if (number in 1..month.lengthOfMonth()) month.atDay(number) else null
        }
    }
}

internal fun timelineStatus(start: String, end: String, status: String, today: LocalDate): String {
    val date = today.toString()
    return when {
        status == "ended" || (end.isNotBlank() && end < date) -> "ended"
        status == "paused" -> "paused"
        start > date -> "upcoming"
        else -> "active"
    }
}

internal data class TimelineStats(
    val total: Int,
    val done: Int,
    val current: Int,
    val longest: Int,
    val lastMiss: LocalDate?,
)

// A fixed day can interrupt a flexible block. Count that block only at its first eligible day.
internal fun Routine.timelineKey(date: LocalDate): String? {
    if (!occursOn(date)) return null
    val key = completionKey(date)
    return key.takeIf { date.toString() == start || it == "$id:$date" }
}

internal fun <T : Any> timelineStats(
    start: LocalDate,
    until: LocalDate,
    completed: Set<T>,
    pending: T,
    keyFor: (LocalDate) -> T?,
): TimelineStats {
    var previous: T? = null
    var lastMiss: LocalDate? = null
    var total = 0
    var done = 0
    var current = 0
    var longest = 0
    for (epoch in start.toEpochDay()..until.toEpochDay()) {
        val date = LocalDate.ofEpochDay(epoch)
        val key = keyFor(date) ?: continue
        if (key == previous) continue
        previous = key
        total++
        if (key in completed) {
            done++
            current++
            longest = maxOf(longest, current)
        } else if (key != pending) {
            lastMiss = date
            current = 0
        }
    }
    return TimelineStats(total, done, current, longest, lastMiss)
}
