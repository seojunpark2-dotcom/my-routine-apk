package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class HomeTest {
    private val thursday = LocalDate.of(2026, 12, 31)
    @Test fun headersUseTheConfiguredFirstDay() {
        assertEquals(LocalDate.of(2026,12,27),thursday.weekStart(7))
        assertEquals(LocalDate.of(2026,12,28),thursday.weekStart(1))
        assertEquals(thursday.weekStart(1),thursday.plusDays(1).weekStart(1))
    }

    @Test fun ringsUseDoneRoutinesAndVisibleTasks() {
        val r = Routine("a","test",127,start="2026-12-30")
        val t = Todo("b","sample","2026-12-30")
        val data = RoutineData(listOf(r), listOf(t), setOf(r.completionKey(thursday)))
        assertEquals(0.5f, data.fraction(thursday,thursday,true))
        assertEquals(1f, data.fraction(thursday,thursday,false))
        assertEquals(0f, data.fraction(thursday.plusDays(1),thursday,true))
    }

    @Test fun repeatingCompletionDoesNotFillPastDayRings() {
        val r = Routine("a","test",127,repeat="weekly",mode="any",start="2026-12-01")
        val data = RoutineData(listOf(r), emptyList(), emptySet()).setRoutineChecked(r.completionKey(thursday), thursday, true)
        assertEquals(1f,data.fraction(thursday,thursday,true))
        assertEquals(0f,data.fraction(thursday.minusDays(1),thursday,true))
        assertEquals(1f,data.fraction(thursday,thursday.plusDays(1),true))
        assertEquals(0f,data.fraction(thursday.plusDays(1),thursday.plusDays(1),true))
    }

    @Test fun flexibleChecksSurviveReloadButLeaveTheListAfterTheActualDay() {
        val date = LocalDate.parse("2027-01-15")
        for ((repeat, reset) in listOf("weekly" to "2027-01-18", "monthly" to "2027-02-01", "yearly" to "2028-01-01")) {
            val next = LocalDate.parse(reset)
            val last = next.minusDays(1)
            val routine = Routine("r", "운동", 127, start = "2027-01-12").selectPeriod(repeat)
            val fresh = RoutineData(listOf(routine), emptyList(), emptySet())
            val key = fresh.widgetRows(false, date, true).single().key
            val saved = decodeData(encodeData(fresh.setWidgetChecked(false, date, key, true)))
            assertTrue(repeat, saved.widgetRows(false, date, true).single().checked)
            assertEquals(repeat, 1f, saved.fraction(date, date, true), 0f)
            assertTrue(repeat, saved.widgetRows(false, last, true).isEmpty())
            assertTrue(repeat, routine.completionKey(last) in saved.checks)
            assertEquals(repeat, 0f, saved.fraction(last, last, true), 0f)
            assertEquals(setOf(date), saved.routines.single().recordedDates(saved.checks))
            assertFalse(repeat, saved.widgetRows(false, next, true).single().checked)
            assertEquals(repeat, 0f, saved.fraction(next, next, true), 0f)
            assertEquals(fresh, saved.setWidgetChecked(false, date, key, false))
        }
    }

    @Test fun sundayCarriesUntilDoneAndReturnsOnSundayEvenIfFinishedOnSaturday() {
        val sunday = LocalDate.parse("2027-01-03")
        val routine = Routine("r", "교체", 64, "weekly", "2027-01-01", keepFrom = "2027-01-01")
        val data = RoutineData(listOf(routine), emptyList(), emptySet())
        assertTrue(data.widgetRows(false, sunday.minusDays(1), true).isEmpty())
        for (offset in listOf(0L, 1L, 6L)) {
            val day = sunday.plusDays(offset)
            val row = data.widgetRows(false, day, true).single()
            assertEquals("r:2027-01-03", row.key)
            val done = decodeData(encodeData(data.setWidgetChecked(false, day, row.key, true)))
            assertTrue(done.widgetRows(false, day, true).single().checked)
            assertEquals(1f, done.fraction(day, day, false))
            assertEquals(setOf(day), done.routines.single().recordedDates(done.checks))
            assertEquals(data, done.setWidgetChecked(false, day, row.key, false))
            if (offset < 6) assertTrue(done.widgetRows(false, day.plusDays(1), true).isEmpty())
            val next = done.widgetRows(false, sunday.plusWeeks(1), true).single()
            assertEquals("r:2027-01-10", next.key)
            assertFalse(next.checked)
        }
    }

    @Test fun overdueTaskAndRoutineStayCheckedOnlyOnTheirActualDayAfterReload() {
        val r = Routine("a", "매일", 127, start = "2026-12-01")
        val task = Todo("a", "할 일", "2026-12-30")
        val next = task.copy(id = "b", date = "2027-01-01")
        val pending = task.copy(id = "c")
        val data = RoutineData(listOf(r),listOf(task, next, pending),setOf("a:2026-12-31"))
        val checked = data.setWidgetChecked(true, thursday, task.key, true)
        val tomorrow = thursday.plusDays(1)
        val prefs = memoryPreferences()
        prefs.edit().putRoutineData(checked).apply()
        val refreshed = prefs.readRoutineData()
        assertEquals(checked, refreshed)
        assertEquals(checked, mergeData(data, decodeData(encodeData(refreshed)), data, ConflictResolution.ASK))
        assertEquals(listOf(task.completedOn(thursday)), refreshed.tasksFor(thursday, tomorrow))
        assertTrue(task.key in refreshed.checks)
        assertTrue(refreshed.tasksFor(thursday.minusDays(1), tomorrow).isEmpty())
        assertEquals(1f, refreshed.fraction(thursday, tomorrow, true))
        assertEquals(listOf(next, pending), refreshed.tasksFor(tomorrow, tomorrow))
        assertEquals(listOf(next, pending), refreshed.todoGroups(tomorrow)[tomorrow])
        assertEquals(listOf(next.key, pending.key), refreshed.widgetRows(true, tomorrow, true).map { it.key })
        assertSame(refreshed, refreshed.setWidgetChecked(true, tomorrow, task.key, false))
        assertFalse(refreshed.widgetRows(false, tomorrow, true).single().checked)
        assertEquals(listOf(task.completedOn(thursday)), refreshed.tasksFor(thursday, tomorrow.plusMonths(2)))
    }

    @Test fun previewsDoNotInventOverdueRowsButHistoryShowsTheLateCheck() {
        val sunday = LocalDate.parse("2027-01-03")
        val monday = sunday.plusDays(1)
        val r = Routine("r", "교체", 64, "weekly", "2027-01-01", keepFrom = "2027-01-01")
        assertNull(r.listDue(monday, sunday, emptySet()))
        assertEquals(sunday, r.listDue(monday, monday, emptySet()))
        val saved = RoutineData(listOf(r), emptyList(), emptySet())
            .setRoutineChecked("r:2027-01-03", monday, true)
        val row = saved.routines.single()
        assertEquals(sunday, row.listDue(monday, monday.plusDays(1), saved.checks))
        assertNull(row.listDue(sunday, monday.plusDays(1), saved.checks))
        assertEquals(1f, saved.fraction(monday, monday.plusDays(1), false))
    }

    @Test fun expiredFlexibleWindowIgnoresEvenAPreviouslyEnabledSwitch() {
        val march = LocalDate.parse("2027-03-01")
        val r = Routine("r", "운동", 127, "yearly", "2027-01-01", keepFrom = "2027-01-01")
            .withSchedule(Schedule(months = setOf(2)))
        assertFalse(r.allowsCarry)
        assertNull(r.listDue(march, march, emptySet()))
        assertEquals("", r.homeDeadline(march))
    }

    @Test fun lateCheckCountsTheGoalForItsScheduledRule() {
        val sunday = LocalDate.parse("2027-01-03")
        val tuesday = sunday.plusDays(2)
        val routine = Routine("r", "운동", 4, "weekly", "2027-01-01",
            additional = listOf(RepeatRule("weekly", dayMask = 64, goal = 3)), keepFrom = "2027-01-01")
        val checked = RoutineData(listOf(routine), emptyList(), emptySet())
            .setWidgetChecked(false, tuesday, "r:2027-01-03", true)
        val row = checked.routines.single()
        assertEquals(setOf(tuesday), row.recordedDates(checked.checks))
        assertEquals(3L, row.completedUnits(checked.checks, sunday, tuesday))
    }

    @Test fun reconfirmingTheSameDateKeepsTheCheckButPostponingReopensIt() {
        val task = Todo("t", "할 일", thursday.toString())
        val done = RoutineData(emptyList(), listOf(task), setOf(task.key))
        val same = done.moveTodo(task, thursday)
        assertEquals(setOf(task.key), same.checks)
        assertTrue(same.todos.single().dateAssigned)
        val moved = done.moveTodo(task, thursday.plusDays(1))
        assertTrue(moved.checks.isEmpty())
        assertEquals("2027-01-01", moved.todos.single().date)
    }
}
