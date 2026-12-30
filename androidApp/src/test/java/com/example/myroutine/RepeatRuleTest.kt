package com.example.myroutine

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RepeatRuleTest {
    private val first = LocalDate.of(2027, 1, 1)
    private val daily = Routine("r", "걷기", 127, start = first.toString())
    private fun data(r: Routine) = RoutineData(listOf(r), emptyList(), emptySet())

    @Test fun everyNthDayAndRestCyclesUseTheStartAsDayOne() {
        val skip = daily.copy(interval = Interval(3))
        val rest = daily.copy(interval = Interval(3, 2))
        fun active(row: Routine) = (1..9).filter { row.occursOn(first.withDayOfMonth(it)) }
        assertEquals(listOf(1, 4, 7), active(skip))
        assertEquals(listOf(1, 2, 3, 6, 7, 8), active(rest))
        assertEquals(listOf(1, 5, 9), active(daily.copy(interval = Interval(1, 3))))
        assertEquals("3일마다", skip.scheduleLabel())
        assertEquals("3일 하고 2일 쉬기", rest.scheduleLabel())
    }

    @Test fun calendarIntervalsUseUnitsNotElapsedDays() {
        val weekly = daily.copy(repeat = "weekly", dayMask = 1, interval = Interval(2))
        assertFalse(weekly.occursOn(LocalDate.parse("2027-01-04")))
        assertTrue(weekly.occursOn(LocalDate.parse("2027-01-11")))
        val monthly = daily.copy(start = "2027-01-31", repeat = "monthly", interval = Interval(2))
            .withSchedule(Schedule(dates = setOf(1)))
        assertFalse(monthly.occursOn(LocalDate.parse("2027-02-01")))
        assertTrue(monthly.occursOn(LocalDate.parse("2027-03-01")))
        val yearly = daily.copy(repeat = "yearly", mode = "any", interval = Interval(2))
        assertFalse(yearly.occursOn(first.plusYears(1)))
        assertTrue(yearly.occursOn(first.plusYears(2)))
    }

    @Test fun flexibleBlocksShareOneKeyAndExpireAtTheCalendarBoundary() {
        val grouped = daily.copy(mode = "any", interval = Interval(3, grouped = true))
        assertEquals("매 3일 중 아무때나", grouped.scheduleLabel())
        assertTrue(grouped.occursOn(first.plusDays(2)))
        assertEquals("r:2027-01-01", grouped.completionKey(first.plusDays(2)))
        assertEquals("r:2027-01-04", grouped.completionKey(first.plusDays(3)))
        assertEquals(0L, grouped.remainingDays(first.plusDays(2)))
        val weekly = grouped.copy(repeat = "weekly", interval = Interval(2, grouped = true))
        assertEquals("r:2026-12-28", weekly.completionKey(LocalDate.parse("2027-01-10")))
        assertEquals(9L, weekly.remainingDays(first))
        assertEquals("r:2027-01-11", weekly.completionKey(LocalDate.parse("2027-01-11")))
        val monthly = weekly.copy(repeat = "monthly", start = "2028-01-31")
        assertEquals("r:2028-01-01", monthly.completionKey(LocalDate.parse("2028-02-29")))
        assertEquals(29L, monthly.remainingDays(LocalDate.parse("2028-01-31")))
        val yearly = weekly.copy(repeat = "yearly")
        assertEquals("r:2027-01-01", yearly.completionKey(LocalDate.parse("2028-12-31")))
        assertEquals(1L, yearly.remainingDays(LocalDate.parse("2028-12-30")))
    }

    @Test fun extraRulesUseTheirOwnGoalAndNeverOverrideRoutineBounds() {
        val monday = daily.copy(repeat = "weekly", dayMask = 1, time = "08:00", goal = 2)
        val friday = monday.copy(dayMask = 16, time = "14:30", goal = 4)
        val r = monday.copy(additional = listOf(friday.rule()))
        assertEquals(friday, monday.withRule(friday.rule()))
        assertEquals(friday.rule(), r.forDate(first).rule())
        assertEquals(monday.rule(), r.forDate(first.plusDays(3)).rule())
        assertTrue(r.occursOn(first))
        assertFalse(r.occursOn(first.plusDays(1)))
        assertFalse(r.occursOn(first.minusWeeks(1)))
        assertFalse(r.copy(end = first.toString()).occursOn(first.plusWeeks(1)))
        assertFalse(r.copy(status = "paused").occursOn(first))
    }

    @Test fun fixedDaysHavePrecedenceAndCannotConsumeTheFlexibleGoal() {
        val monday = LocalDate.parse("2027-01-04")
        val flexible = RepeatRule(repeat = "weekly", mode = "any", goal = 3)
        val fixed = RepeatRule(repeat = "weekly", dayMask = 5, goal = 1)
        for ((a, b) in listOf(flexible to fixed, fixed to flexible)) {
            val r = daily.withRule(a).copy(additional = listOf(b))
            assertEquals(fixed, r.forDate(monday).rule())
            assertEquals("r:2027-01-04", r.completionKey(monday))
            assertEquals("r:2027-01-05", r.completionKey(monday.plusDays(1)))
            assertEquals("r:2027-01-06", r.completionKey(monday.plusDays(2)))
            assertEquals("r:2027-01-05", r.completionKey(monday.plusDays(3)))
            assertEquals(3L, r.remainingDays(monday.plusDays(3)))
            val stats = timelineStats(monday, monday.plusDays(6), setOf("r:2027-01-05"), "", r::timelineKey)
            assertEquals(3, stats.total)
            assertEquals(1, stats.done)
        }
    }

    @Test fun addingASecondRulePreservesExistingPartialWeekHistory() {
        val weekly = daily.copy(repeat = "weekly", mode = "any",
            additional = listOf(RepeatRule(repeat = "weekly", dayMask = 1)))
        assertEquals("r:2026-12-28", weekly.completionKey(first))
        assertEquals("r:2026-12-28", weekly.completionKey(first.plusDays(2)))
        assertEquals(setOf(first), weekly.recordedDates(setOf("r:2026-12-28")))
        assertEquals("r:2026-12-28", weekly.timelineKey(first))
        assertNull(weekly.timelineKey(first.plusDays(1)))
    }

    @Test fun eachMatchingReminderFiresOnceUntilTheEffectiveGoalIsDone() {
        val morning = RepeatRule(time = "08:30", remind = true)
        val night = morning.copy(time = "20:00")
        val r = daily.copy(additional = listOf(morning, morning, night, morning.copy(repeat = "weekly",
            dayMask = 1, time = "11:30")))
        val options = AppSettings()
        assertEquals(first.atTime(8, 30), nextAlertTime(first.atTime(7, 0), options, data(r)))
        assertEquals(listOf("걷기"), alertTitles(first.atTime(8, 30), options, data(r)))
        assertEquals(first.atTime(20, 0), nextAlertTime(first.atTime(10, 0), options, data(r)))
        assertTrue(alertTitles(first.atTime(20, 0), options, data(r).copy(checks = setOf("r:2027-01-01"))).isEmpty())
    }

    @Test fun rulesRoundTripThroughCloudMergeAndLocalStorage() {
        val second = RepeatRule("yearly", "any", schedule = Schedule(months = setOf(1, 5)),
            interval = Interval(1, 2), time = "12:30", remind = true, goal = 4)
        val local = daily.copy(mode = "any", interval = Interval(2, grouped = true), additional = listOf(second))
        val remote = daily.copy(notes = mapOf("2027-01-01" to "추가"))
        val merged = mergeData(data(daily), data(local), data(remote), ConflictResolution.ASK)
        assertEquals(data(local.copy(notes = remote.notes)), merged)
        val encoded = encodeData(merged)
        assertEquals(2, JSONObject(encoded).getInt("schema"))
        assertEquals(merged, decodeData(encoded))
        val prefs = memoryPreferences()
        prefs.edit().putRoutineData(merged).apply()
        assertEquals(merged, prefs.readRoutineData())
        assertEquals(1, JSONObject(encodeData(data(daily))).getInt("schema"))
    }

    @Test fun invalidAndNestedRulesCannotBeSaved() {
        for (bad in listOf(Interval(0), Interval(10000), Interval(1, -1), Interval(1, 10000),
            Interval(1, grouped = true), Interval(2, 1, true))) {
            assertFalse(daily.copy(mode = "any", interval = bad).validRecurrence())
        }
        assertFalse(daily.copy(interval = Interval(3, grouped = true)).validRecurrence())
        assertFalse(daily.copy(additional = listOf(RepeatRule(goal = 0))).validRecurrence())
        assertFalse(daily.copy(additional = List(MAX_ADDITIONAL_RULES + 1) { RepeatRule() }).validRecurrence())
        val valid = data(daily.copy(additional = listOf(RepeatRule())))
        val root = JSONObject(encodeData(valid))
        val child = root.getJSONArray("items").getJSONObject(0).getJSONArray("additional").getJSONObject(0)
        child.put("additional", org.json.JSONArray())
        assertThrows(IllegalArgumentException::class.java) { decodeData(root.toString()) }
        child.remove("additional")
        child.put("interval", JSONObject("""{"every":"3","rest":0,"grouped":true}"""))
        assertThrows(IllegalArgumentException::class.java) { decodeData(root.toString()) }
    }
}
