package com.example.myroutine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class TimelineTest {
    private val today = LocalDate.of(2026, 12, 31)

    @Test fun heatmapEndsWithCurrentWeekAndLeavesFutureDaysEmpty() {
        val cells = timelineWeeks(today)
        assertEquals(22, cells.size)
        assertEquals(LocalDate.of(2026, 8, 3), cells.first().first())
        assertEquals(today, cells.last()[3])
        assertNull(cells.last()[4])
        assertEquals(LocalDate.of(2026, 12, 27), cells[20].last())
    }

    @Test fun calendarKeepsMondayAlignmentAndDoesNotDropSixthWeek() {
        val rows = timelineMonth(YearMonth.of(2026, 3))
        assertEquals(6, rows.size)
        assertNull(rows.first()[5])
        assertEquals(LocalDate.of(2026, 3, 1), rows.first()[6])
        assertEquals(LocalDate.of(2026, 3, 31), rows.last()[1])
        assertNull(rows.last()[2])
        assertEquals(LocalDate.of(2024, 2, 29), timelineMonth(YearMonth.of(2024, 2)).last()[3])
    }

    @Test fun statusUsesInclusiveEndpointsAndHonorsManualPauseAndEnd() {
        val start = "2026-12-31"
        assertEquals("active", timelineStatus(start, start, "active", today))
        assertEquals("upcoming", timelineStatus("2027-01-01", "", "active", today))
        assertEquals("paused", timelineStatus(start, "", "paused", today))
        assertEquals("ended", timelineStatus(start, "", "ended", today))
        assertEquals("ended", timelineStatus("2026-01-01", "2026-12-30", "paused", today))
    }

    @Test fun aSundayStartRealignsBothGridTypes() {
        val rows = timelineMonth(YearMonth.of(2026, 3), 7)
        assertEquals(5, rows.size)
        assertEquals(LocalDate.of(2026, 3, 1), rows.first().first())
        assertEquals(LocalDate.of(2026, 12, 27), timelineWeeks(today, 7).last().first())
    }

    @Test fun aPendingDayDoesNotBreakAStreakAndWeeklyGoalsCountOnce() {
        val daily = timelineStats(today.minusDays(6), today, setOf(25, 26, 28, 29, 30), 31) { it.dayOfMonth }
        assertEquals(7, daily.total)
        assertEquals(5, daily.done)
        assertEquals(3, daily.current)
        assertEquals(3, daily.longest)
        assertEquals(LocalDate.of(2026, 12, 27), daily.lastMiss)
        val weekly = timelineStats(today.minusDays(8), today, setOf(21), 28) { it.dayOfMonth - it.dayOfWeek.value + 1 }
        assertEquals(2, weekly.total)
        assertEquals(1, weekly.done)
        assertEquals(1, weekly.current)
    }
}
