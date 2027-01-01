package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineEditorTest {
    private val initial = Routine("1", "일정", 127, start = "2026-12-31")

    @Test fun editingUsesTheAppDayAndClearsCarryForAnytimeRules() {
        val today = LocalDate.parse("2027-01-08")
        val old = initial.copy(repeat = "weekly", dayMask = 32)
        val enabled = old.withCarry(true, today)
        val reopened = decodeData(encodeData(RoutineData(listOf(enabled), emptyList(), emptySet()))).routines.single()
        assertEquals(today.toString(), reopened.keepFrom)
        assertEquals(reopened, reopened.withCarry(true, today.plusDays(5)))
        assertEquals(old, reopened.withCarry(false, today))
        assertEquals("", reopened.selectPeriod("monthly").withCarry(true, today).keepFrom)
        val mixed = reopened.copy(additional = listOf(RepeatRule("yearly", mode = "any")))
        assertEquals("", mixed.withCarry(true, today).keepFrom)
    }

    @Test fun switchingPeriodsPreservesFieldsAndResetsOnlyThePeriodChoice() {
        val source = initial.copy(repeat = "monthly", mode = "date", choice = 31, memo = "메모", tag = "태그")
        assertEquals(source, source.selectPeriod("monthly"))
        assertEquals(source.copy(repeat = "yearly", mode = "any", choice = 0), source.selectPeriod("yearly"))
        assertEquals(source.copy(repeat = "weekly", mode = "any", choice = 0), source.selectPeriod("weekly"))
    }

    @Test fun newlySelectedPeriodsStartFlexibleAndDailyRestoresFixed() {
        for (period in listOf("weekly", "monthly", "yearly")) {
            val item = initial.selectPeriod(period)
            assertEquals("any", item.mode)
            assertEquals(0, item.choice)
            assertEquals(initial, item.selectPeriod("daily"))
            assertEquals(item, decodeData(encodeData(RoutineData(listOf(item), emptyList(), emptySet()))).routines.single())
        }
    }

    @Test fun switchingAwayFromCustomRulesDropsOnlyTheCurrentSchedule() {
        val source = initial.copy(repeat = "monthly", interval = Interval(2), additional = listOf(RepeatRule()),
            notes = mapOf("2026-12-31" to "메모")).withSchedule(Schedule(dates = setOf(15, 32)))
        val weekly = source.selectPeriod("weekly")
        assertEquals("any", weekly.mode)
        assertEquals(Interval(), weekly.interval)
        assertEquals(null, weekly.schedule)
        assertEquals(source.additional, weekly.additional)
        assertEquals(source.notes, weekly.notes)
        assertTrue(weekly.hasValidSchedule())
    }

    @Test fun deletingFirstRulePromotesTheNextAndKeepsTheOriginalId() {
        val source = initial.copy(memo = "기존 메모")
        val dates = initial.selectPeriod("monthly").withSchedule(Schedule(dates = setOf(1, 15, 32)))
        val pair = source.withRules(listOf(source.rule(), dates.rule()))
        assertEquals(dates.copy(memo = source.memo), pair.withRules(pair.additional))
    }

    @Test fun invalidRangesAndEmptyWeeklyMaskCannotBeSaved() {
        assertFalse(initial.copy(end = "2026-12-30").hasValidSchedule())
        assertTrue(initial.copy(end = "2026-12-31").hasValidSchedule())
        assertFalse(initial.copy(dayMask = 0, repeat = "weekly").hasValidSchedule())
        assertTrue(initial.copy(dayMask = 0, repeat = "weekly", mode = "any").hasValidSchedule())
    }

    @Test fun intervalMustReachTheChosenCalendarDay() {
        val feb = initial.copy(start = "2027-02-01").selectPeriod("monthly")
            .withSchedule(Schedule(dates = setOf(31)))
        assertTrue(feb.hasValidSchedule())
        assertFalse(feb.copy(interval = Interval(12)).hasValidSchedule())
        assertFalse(feb.copy(schedule = null, mode = "date", choice = 31, interval = Interval(12)).hasValidSchedule())
        assertFalse(feb.copy(schedule = null, mode = "week", choice = 5, interval = Interval(48)).hasValidSchedule())
        val leap = initial.copy(start = "2027-02-01").selectPeriod("yearly")
            .withSchedule(Schedule(months = setOf(2), dates = setOf(29)))
        assertTrue(leap.hasValidSchedule())
        assertFalse(leap.copy(interval = Interval(4)).hasValidSchedule())
        assertTrue(leap.copy(start = "2028-02-01", interval = Interval(4)).hasValidSchedule())
        assertFalse(initial.copy(additional = listOf(leap.copy(interval = Interval(4)).rule())).hasValidSchedule())
    }

    @Test fun discardWarningOnlyAppliesToDirtyExistingRoutines() {
        val edited = initial.copy(title = "변경")
        assertFalse(needsDiscardPrompt(true, initial, edited))
        assertFalse(needsDiscardPrompt(false, initial, initial))
        assertTrue(needsDiscardPrompt(false, initial, edited))
    }

    @Test fun addingFixedMondayMustNotTakeARecordedFlexibleGoal() {
        val weekly = initial.selectPeriod("weekly")
        val modified = weekly.copy(additional = listOf(RepeatRule("weekly", dayMask = 1)))
        val key = "1:2027-01-04"
        assertTrue(modified.shiftsRecordedPeriod(weekly, setOf(key)))
        assertTrue(modified.shiftsRecordedPeriod(weekly.copy(counts = mapOf("2027-01-04" to 1)), emptySet()))
        assertFalse(modified.shiftsRecordedPeriod(weekly, emptySet()))
        assertFalse(weekly.copy(title = "새 이름").shiftsRecordedPeriod(weekly, setOf(key)))
        val shifted = modified.copy(start = "2027-01-04", counts = mapOf("2027-01-05" to 2))
        assertTrue(shifted.copy(additional = emptyList()).shiftsRecordedPeriod(shifted, emptySet()))
    }
}
