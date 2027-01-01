package com.example.myroutine

import java.time.DayOfWeek.MONDAY
import java.time.LocalDate
import java.time.temporal.ChronoUnit

internal const val MAX_ADDITIONAL_RULES = 30

internal data class Interval(val every: Int = 1, val rest: Int = 0, val grouped: Boolean = false)

internal data class RepeatRule(
    val repeat: String = "daily",
    val mode: String = "fixed",
    val choice: Int = 0,
    val dayMask: Int = 127,
    val schedule: Schedule? = null,
    val interval: Interval = Interval(),
    val time: String = "",
    val remind: Boolean = false,
    val goal: Int = 1,
)

internal fun Routine.rule() = RepeatRule(repeat, mode, choice, dayMask, schedule, interval, time, remind, goal)

internal fun Routine.withRule(rule: RepeatRule): Routine = copy(
    repeat = rule.repeat, mode = rule.mode, choice = rule.choice, dayMask = rule.dayMask,
    schedule = rule.schedule, interval = rule.interval, time = rule.time, remind = rule.remind, goal = rule.goal,
)

private val RepeatRule.unit: ChronoUnit get() = when (repeat) {
    "weekly" -> ChronoUnit.WEEKS
    "monthly" -> ChronoUnit.MONTHS
    "yearly" -> ChronoUnit.YEARS
    else -> ChronoUnit.DAYS
}

private fun RepeatRule.unitStart(date: LocalDate): LocalDate = when (repeat) {
    "weekly" -> date.with(MONDAY)
    "monthly" -> date.withDayOfMonth(1)
    "yearly" -> date.withDayOfYear(1)
    else -> date
}

// Distance in calendar units back to the latest active part of this cycle.
private fun RepeatRule.skippedUnits(first: LocalDate, date: LocalDate): Long {
    if (interval.grouped || interval.every == 1 && interval.rest == 0) return 0L
    val elapsed = unit.between(unitStart(first), unitStart(date))
    val phase = elapsed % (interval.every + interval.rest)
    return if (interval.rest == 0) phase else (phase - interval.every + 1).coerceAtLeast(0L)
}

internal fun RepeatRule.matches(first: LocalDate, date: LocalDate): Boolean =
    skippedUnits(first, date) == 0L && matchesDay(first, date)

private fun RepeatRule.matchesDay(first: LocalDate, date: LocalDate): Boolean {
    if (schedule != null) return schedule.occursOn(date)
    if (mode == "any") return true
    return when (repeat) {
        "weekly" -> dayMask and (1 shl (date.dayOfWeek.value - 1)) != 0
        "monthly" -> if (mode == "week") (date.dayOfMonth - 1) / 7 + 1 == choice
            else date.dayOfMonth == (if (choice == 0) first.dayOfMonth else choice)
        "yearly" -> date.monthValue == (if (choice == 0) first.monthValue else choice)
        else -> true
    }
}

internal fun Routine.lastDue(date: LocalDate): LocalDate? {
    val first = LocalDate.parse(start)
    if (status != "active" || date < first || (end.isNotEmpty() && date > LocalDate.parse(end))) return null
    var latest: LocalDate? = null
    for (rule in listOf(rule()) + additional) {
        var day = date
        while (day >= first && (latest == null || day > latest)) {
            val skip = rule.skippedUnits(first, day)
            if (skip > 0) {
                day = rule.unitStart(day).minus(skip - 1, rule.unit).minusDays(1)
            } else if (rule.matchesDay(first, day)) {
                if (day == date) return date
                latest = day
                break
            } else if (rule.repeat == "yearly" && (rule.schedule == null || day.monthValue !in rule.schedule.months)) {
                day = day.withDayOfMonth(1).minusDays(1)
            } else {
                day = day.minusDays(1)
            }
        }
    }
    return latest
}

// A routine has one switch. Flexible windows already have their own completion periods.
internal val Routine.allowsCarry: Boolean
    get() = mode != "any" && additional.none { it.mode == "any" }

// A late check belongs in history. Today it can only appear for an eligible carry.
internal fun Routine.listDue(date: LocalDate, today: LocalDate, checks: Set<String>): LocalDate? {
    val carry = date == today && keepFrom.isNotEmpty() && allowsCarry
    if (!carry && !occursOn(date) && (date >= today || date.toString() !in completedOn.values)) return null
    val due = lastDue(date) ?: return null
    if (carry && due < date && due < LocalDate.parse(keepFrom)) return null
    val key = completionKey(due)
    if (key in checks) {
        val period = key.substringAfter(':')
        val actual = completedOn[period] ?: maxOf(period, start)
        if (date.toString() != actual) return null
    } else if (due < date && !carry) {
        return null
    }
    return due
}

private fun Routine.selectedRule(first: LocalDate, date: LocalDate): RepeatRule? {
    var fallback = rule().takeIf { it.matches(first, date) }
    if (fallback != null && fallback.mode != "any") return fallback
    for (other in additional) {
        if (!other.matches(first, date)) continue
        if (other.mode != "any") return other
        if (fallback == null) fallback = other
    }
    return fallback
}

// Present the matching time and goal without changing the stored order of the rules.
internal fun Routine.forDate(date: LocalDate): Routine {
    if (additional.isEmpty()) return this
    val selected = selectedRule(LocalDate.parse(start), date) ?: return this
    if (selected == rule()) return this
    return withRule(selected).copy(additional = listOf(rule()) + (additional - selected))
}

private fun RepeatRule.period(first: LocalDate, date: LocalDate): ClosedRange<LocalDate> {
    if (schedule != null) {
        val days = schedule.period(date)
        return date.withDayOfMonth(days.first)..date.withDayOfMonth(days.last)
    }
    val anchor = unitStart(date)
    val size = if (interval.grouped) interval.every.toLong() else 1L
    val offset = if (size > 1) unit.between(unitStart(first), anchor) % size else 0L
    val start = anchor.minus(offset, unit)
    return start..start.plus(size, unit).minusDays(1)
}

internal fun Routine.completionKey(date: LocalDate): String {
    if (additional.isEmpty() && mode != "any") return "$id:$date"
    val first = LocalDate.parse(start)
    val selected = if (additional.isEmpty()) rule() else selectedRule(first, date)
    if (selected == null || selected.mode != "any" || date < first) return "$id:$date"
    val anchor = selected.period(first, date).start
    if (additional.isEmpty()) return "$id:$anchor"
    // Keep the old period key unless another rule actually owns the first eligible day.
    var day = maxOf(first, anchor)
    while (day < date) {
        val other = selectedRule(first, day)
        if (other == selected) break
        day = if (other != null && other.mode == "any") other.period(first, day).endInclusive.plusDays(1)
            else day.plusDays(1)
    }
    return "$id:${if (day == first) anchor else day}"
}

internal fun Routine.remainingDays(date: LocalDate): Long {
    val first = LocalDate.parse(start)
    val selected = if (additional.isEmpty()) rule() else selectedRule(first, date) ?: return 0L
    return ChronoUnit.DAYS.between(date, selected.period(first, date).endInclusive)
}
