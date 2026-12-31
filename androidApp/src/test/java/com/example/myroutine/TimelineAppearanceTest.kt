package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineAppearanceTest {
    private val monday = LocalDate.of(2026, 12, 28)
    private val tuesday = monday.plusDays(1)
    private val daily = Routine("daily", "하루 한 번", 127, start = monday.toString())

    @Test fun equalCheckCountsAreDarkerWhenMoreRoutinesAreDue() {
        val once = Routine("weekly", "월요일", 1, "weekly", start = monday.toString())
        val marks = mapOf(daily.id to setOf(monday, tuesday), once.id to emptySet())

        val levels = timelineHeatLevels(listOf(daily, once), marks, tuesday)

        assertEquals(mapOf(monday to .5f, tuesday to 1f), levels)
    }

    @Test fun oldMarksStayVisibleEvenIfTheRoutineNoLongerOccursOnThatDay() {
        val paused = daily.copy(status = "paused")
        val marks = mapOf(paused.id to setOf(monday, tuesday, monday.minusYears(1)))

        assertEquals(mapOf(monday to 1f), timelineHeatLevels(listOf(paused), marks, monday))
    }

    @Test fun weeklyFlexiblePeriodContributesOnlyOneDayToTheDenominator() {
        val weekly = daily.copy(id = "week", repeat = "weekly", mode = "any")
        val marks = mapOf(daily.id to setOf(tuesday), weekly.id to setOf(monday))

        assertEquals(mapOf(monday to .5f, tuesday to 1f),
            timelineHeatLevels(listOf(daily, weekly), marks, tuesday))
    }
}
