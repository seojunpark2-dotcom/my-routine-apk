package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LastDueTest {
    private val monday = LocalDate.parse("2027-01-04")
    private val daily = Routine("r", "운동", 127, start = monday.toString())

    @Test fun fridayDoesNotInheritThePreviousWeekendButMissedDaysStillCarryAfterEnabling() {
        val friday = LocalDate.parse("2027-01-01")
        val saturday = friday.plusDays(1)
        val sunday = saturday.plusDays(1)
        val saturdayOnly = daily.copy(start = "2026-03-01", repeat = "weekly", dayMask = 32, keepFrom = friday.toString())
        val weekend = saturdayOnly.copy(dayMask = 96)
        for (row in listOf(saturdayOnly, weekend)) {
            assertNull(row.listDue(friday, friday, emptySet()))
            assertEquals(saturday, row.listDue(saturday, saturday, emptySet()))
        }
        assertEquals(saturday, saturdayOnly.listDue(monday, monday, emptySet()))
        assertEquals(saturday, saturdayOnly.listDue(friday.plusWeeks(1), friday.plusWeeks(1), emptySet()))
        val checked = setOf("r:2027-01-02")
        assertNull(saturdayOnly.listDue(sunday, sunday, checked))
        assertEquals(sunday, weekend.listDue(sunday, sunday, checked))
        assertEquals(sunday, weekend.listDue(monday, monday, checked))
        assertEquals(saturday.plusWeeks(1), saturdayOnly.listDue(saturday.plusWeeks(1), saturday.plusWeeks(1), checked))
    }

    @Test fun offScheduleCheckStaysInHistoryButDoesNotCreateAnOccurrenceToday() {
        val friday = LocalDate.parse("2027-01-01")
        val previous = LocalDate.parse("2026-12-26")
        val row = daily.copy(start = "2026-03-01", repeat = "weekly", dayMask = 32)
        assertEquals(previous, row.listDue(previous, friday, emptySet()))
        for (mask in listOf(32, 96)) {
            val routine = row.copy(dayMask = mask)
            val due = if (mask == 32) previous else previous.plusDays(1)
            val key = routine.completionKey(due)
            val data = RoutineData(listOf(routine), emptyList(), emptySet()).setRoutineChecked(key, friday, true)
            val completed = data.routines.single()
            assertNull(completed.listDue(friday, friday, data.checks))
            assertTrue(data.widgetRows(false, friday, true).isEmpty())
            assertEquals(data, data.setWidgetChecked(false, friday, key, false))
            assertEquals(setOf(friday), completed.recordedDates(data.checks))
            assertEquals(due, completed.listDue(friday, friday.plusDays(1), data.checks))
            assertFalse(data.widgetRows(false, friday.plusDays(1), true).single().checked)
            assertEquals(mask == 96, data.widgetRows(false, friday.plusDays(2), true).isNotEmpty())
            assertEquals(due, completed.copy(keepFrom = due.toString()).listDue(friday, friday, data.checks))
            assertNull(completed.copy(keepFrom = friday.toString()).listDue(friday, friday, data.checks))
        }
        val weekly = row.copy(mode = "any")
        assertEquals(friday, weekly.listDue(friday, friday, emptySet()))
        assertNull(weekly.listDue(friday, friday, setOf("r:2026-12-28")))
    }

    @Test fun saturdayOnlyIsOffByDefaultRegardlessOfCompletion() {
        val saturday = monday.minusDays(2)
        val routine = daily.copy(start = "2026-03-01", repeat = "weekly", dayMask = 32)
        assertEquals("", routine.keepFrom)
        for (checks in listOf(emptySet(), setOf("r:2027-01-02"))) {
            assertEquals(saturday, routine.listDue(saturday, saturday, checks))
            for (n in 1L..6) {
                val day = saturday.plusDays(n)
                assertNull(routine.listDue(day, day, checks))
            }
            val next = saturday.plusWeeks(1)
            assertEquals(next, routine.listDue(next, next, checks))
        }
    }

    @Test fun saturdayCarriedToWednesdayHidesAfterCompletionUntilNextSaturday() {
        val saturday = monday.minusDays(2)
        val wednesday = monday.plusDays(2)
        val row = daily.copy(start = "2026-03-01", repeat = "weekly", dayMask = 32, keepFrom = saturday.toString())
        val data = RoutineData(listOf(row), emptyList(), emptySet())
        assertEquals(saturday, row.listDue(wednesday, wednesday, data.checks))
        val saved = data.setWidgetChecked(false, wednesday, "r:2027-01-02", true)
        assertTrue(saved.widgetRows(false, wednesday, true).single().checked)
        for (n in 1L..2) assertTrue(saved.widgetRows(false, wednesday.plusDays(n), true).isEmpty())
        assertFalse(saved.widgetRows(false, saturday.plusWeeks(1), true).single().checked)
        assertNull(row.copy(keepFrom = "").listDue(wednesday, wednesday, data.checks))
    }

    @Test fun flexiblePeriodsIgnoreCarryAndResetOnlyAtTheNextBoundary() {
        val wednesday = monday.plusDays(2)
        val boundaries = mapOf("weekly" to monday.plusWeeks(1), "monthly" to LocalDate.parse("2027-02-01"),
            "yearly" to LocalDate.parse("2028-01-01"))
        for ((repeat, next) in boundaries) for (keep in listOf("", "2026-01-01")) {
            val r = daily.copy(keepFrom = keep).selectPeriod(repeat)
            assertFalse(r.allowsCarry)
            assertEquals(monday, r.listDue(monday, monday, emptySet()))
            val last = next.minusDays(1)
            assertEquals(last, r.listDue(last, last, emptySet()))
            val saved = RoutineData(listOf(r), emptyList(), emptySet())
                .setWidgetChecked(false, wednesday, r.completionKey(wednesday), true)
            assertTrue(saved.widgetRows(false, wednesday, true).single().checked)
            assertTrue(saved.widgetRows(false, wednesday.plusDays(1), true).isEmpty())
            assertTrue(saved.widgetRows(false, last, true).isEmpty())
            assertFalse(saved.widgetRows(false, next, true).single().checked)
        }
        assertTrue(daily.copy(repeat = "weekly", dayMask = 32).allowsCarry)
        assertFalse(daily.copy(additional = listOf(RepeatRule("weekly", mode = "any"))).allowsCarry)
    }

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
