package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LastDueTest {
    private val monday = LocalDate.parse("2027-01-04")
    private val daily = Routine("r", "운동", 127, start = monday.toString())

    @Test fun honorsActiveDatesAndRestCycles() {
        val today = monday.plusDays(4)
        assertEquals(today, daily.lastDue(today))
        assertNull(daily.lastDue(monday.minusDays(1)))
        assertNull(daily.copy(status = "paused").lastDue(today))
        assertNull(daily.copy(end = monday.toString()).lastDue(today))
        assertEquals(monday, daily.copy(end = monday.toString()).lastDue(monday))
        assertEquals(monday.plusDays(2), daily.copy(interval = Interval(3, 2)).lastDue(today))
        assertEquals(monday, daily.copy(interval = Interval(9999)).lastDue(monday.plusDays(9998)))
        assertEquals(today, daily.copy(mode = "any", interval = Interval(3, grouped = true)).lastDue(today))
    }

    @Test fun findsTheLatestWeekdayAcrossRulesWithoutGoingBeforeTheStart() {
        val weekly = daily.copy(repeat = "weekly", dayMask = 5, interval = Interval(2))
        assertEquals(monday.plusDays(2), weekly.lastDue(monday.plusDays(13)))
        assertEquals(monday.plusWeeks(2), weekly.lastDue(monday.plusWeeks(2)))
        assertNull(weekly.copy(start = monday.plusDays(3).toString()).lastDue(monday.plusDays(4)))
        val friday = RepeatRule(repeat = "weekly", dayMask = 16)
        assertEquals(monday.plusDays(11), weekly.copy(additional = listOf(friday)).lastDue(monday.plusDays(13)))
    }

    @Test fun skipsMissingDatesAndFindsLastWeekdaysAndMonthEnds() {
        val monthly = daily.copy(repeat = "monthly")
        val march = LocalDate.parse("2027-03-01")
        assertEquals(LocalDate.parse("2027-01-31"), monthly.copy(choice = 31).lastDue(march))
        assertEquals(LocalDate.parse("2027-02-28"), monthly.withSchedule(Schedule(dates = setOf(32))).lastDue(march))
        val lastFriday = monthly.withSchedule(Schedule(weeks = setOf(5), weekdays = 16))
        assertEquals(LocalDate.parse("2027-02-26"), lastFriday.lastDue(march))
        val leap = daily.copy(repeat = "yearly").withSchedule(Schedule(months = setOf(2), dates = setOf(29)))
        assertNull(leap.lastDue(march))
        assertEquals(LocalDate.parse("2028-02-29"), leap.lastDue(LocalDate.parse("2032-02-28")))
    }

    @Test fun flexibleRulesUseTheMostRecentEligibleDay() {
        val march = LocalDate.parse("2027-03-01")
        val february = daily.copy(repeat = "yearly").withSchedule(Schedule(months = setOf(2)))
        assertEquals(march.minusDays(1), february.lastDue(march))
        assertEquals(march, daily.copy(repeat = "monthly", mode = "any").lastDue(march))
    }
}
