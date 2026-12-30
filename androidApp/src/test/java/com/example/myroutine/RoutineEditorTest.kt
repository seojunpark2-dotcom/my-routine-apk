package com.example.myroutine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineEditorTest {
    private val initial = Routine("1", "일정", 127, start = "2026-12-31")

    @Test fun switchingPeriodsPreservesFieldsAndResetsOnlyThePeriodChoice() {
        val source = initial.copy(repeat = "monthly", mode = "date", choice = 31, memo = "메모", tag = "태그")
        assertEquals(source, source.selectPeriod("monthly"))
        assertEquals(source.copy(repeat = "yearly", mode = "month", choice = 12), source.selectPeriod("yearly"))
        assertEquals(source.copy(repeat = "weekly", mode = "fixed", choice = 0), source.selectPeriod("weekly"))
    }

    @Test fun invalidRangesAndEmptyWeeklyMaskCannotBeSaved() {
        assertFalse(initial.copy(end = "2026-12-30").hasValidSchedule())
        assertTrue(initial.copy(end = "2026-12-31").hasValidSchedule())
        assertFalse(initial.copy(dayMask = 0, repeat = "weekly").hasValidSchedule())
        assertTrue(initial.copy(dayMask = 0, repeat = "weekly", mode = "any").hasValidSchedule())
    }
}
