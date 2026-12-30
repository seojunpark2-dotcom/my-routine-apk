package com.example.myroutine

import java.time.LocalDate
import java.time.Month

internal data class Schedule(
    val months: Set<Int> = emptySet(),
    val dates: Set<Int> = emptySet(), // 32 means the last day of the month.
    val weeks: Set<Int> = emptySet(), // 5 means the last occurrence of each weekday.
    val weekdays: Int = 0,
) {
    val mode: String get() = if (dates.isEmpty() && weekdays == 0) "any" else "fixed"

    fun validFor(repeat: String): Boolean {
        if (repeat == "monthly" && months.isNotEmpty() || repeat == "yearly" && months.isEmpty()) return false
        if (repeat != "monthly" && repeat != "yearly" || this == Schedule()) return false
        if (months.any { it !in 1..12 } || dates.any { it !in 1..32 } || weeks.any { it !in 1..5 }) return false
        if (weekdays !in 0..127 || weekdays != 0 && weeks.isEmpty() || dates.isNotEmpty() && weeks.isNotEmpty()) return false
        return dates.isEmpty() || 32 in dates || months.isEmpty() || months.any { month ->
            dates.any { it <= Month.of(month).maxLength() }
        }
    }

    fun occursOn(date: LocalDate): Boolean {
        if (months.isNotEmpty() && date.monthValue !in months) return false
        val day = date.dayOfMonth
        if (dates.isNotEmpty()) return day in dates || 32 in dates && day == date.lengthOfMonth()
        if (weeks.isEmpty()) return true
        if (weekdays != 0 && weekdays and (1 shl (date.dayOfWeek.value - 1)) == 0) return false
        return (day - 1) / 7 + 1 in weeks || 5 in weeks && day > date.lengthOfMonth() - 7
    }

    fun period(date: LocalDate): IntRange {
        val day = date.dayOfMonth
        val last = date.lengthOfMonth()
        if (mode == "fixed") return day..day
        if (weeks.isEmpty()) return 1..last
        // The fourth and last weeks can overlap. Assign a shared day to the last week only.
        if (5 in weeks && day > last - 7) return last - 6..last
        val first = (day - 1) / 7 * 7 + 1
        return first..minOf(first + 6, if (5 in weeks) last - 7 else last)
    }
}

internal fun Routine.withSchedule(value: Schedule): Routine = when (repeat) {
    "weekly" -> copy(mode = if (value.weekdays == 0) "any" else "fixed", choice = 0,
        dayMask = value.weekdays.takeIf { it != 0 } ?: dayMask, schedule = null)
    "monthly", "yearly" -> copy(mode = value.mode, choice = 0, schedule = value.takeUnless { it == Schedule() })
    else -> copy(mode = "fixed", choice = 0, schedule = null)
}

internal fun Routine.currentSchedule(): Schedule = schedule ?: when {
    mode == "any" -> Schedule()
    repeat == "weekly" -> Schedule(weekdays = dayMask)
    repeat == "monthly" && mode == "week" -> Schedule(weeks = setOf(choice))
    repeat == "monthly" -> Schedule(dates = setOf(choice.takeIf { it > 0 } ?: LocalDate.parse(start).dayOfMonth))
    repeat == "yearly" -> Schedule(months = setOf(choice.takeIf { it > 0 } ?: LocalDate.parse(start).monthValue))
    else -> Schedule()
}

private val weekNames = listOf("첫번째", "두번째", "세번째", "네번째", "마지막")

internal fun Routine.scheduleLabel(): String {
    val value = currentSchedule()
    val selectedDays = days.filterIndexed { i, _ -> value.weekdays and (1 shl i) != 0 }.joinToString()
    val unit = when (repeat) {
        "weekly" -> "주"
        "monthly" -> "개월"
        "yearly" -> "년"
        else -> "일"
    }
    return buildString {
        when {
            interval.grouped -> append("매 ${interval.every}$unit 중 아무때나")
            interval.rest > 0 -> append("${interval.every}$unit 하고 ${interval.rest}$unit 쉬기")
            interval.every > 1 -> append("${interval.every}${unit}마다")
            repeat == "monthly" -> append("매달")
            else -> append("매$unit")
        }
        if (repeat == "weekly" && selectedDays.isNotEmpty()) append(" $selectedDays")
        if (value.months.isNotEmpty()) append(" ${value.months.sorted().joinToString()}월")
        if (value.dates.isNotEmpty()) {
            append(" ")
            append(value.dates.sorted().joinToString { if (it == 32) "말" else it.toString() })
            append("일")
        }
        if (value.weeks.isNotEmpty()) {
            append(" ")
            append(value.weeks.sorted().joinToString { if (it == 5 && schedule == null) "다섯번째" else weekNames[it - 1] })
            append(if (selectedDays.isEmpty()) " 주" else " ${selectedDays}요일")
        }
    }
}
