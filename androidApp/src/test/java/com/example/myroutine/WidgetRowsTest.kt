package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WidgetRowsTest {
    private val today = LocalDate.of(2027, 1, 1)
    private val routine = Routine("r", "산책", 127, start = "2026-01-01", color = 3, time = "08:30")
    private val task = Todo("t", "전화", "2026-12-31", memo = "오후", time = "14:00", dateAssigned = true)

    @Test fun tasksKeepHomeOrderAndOnlyRollOverUnfinishedItems() {
        val data = RoutineData(listOf(routine), listOf(
            task.copy(id = "done", date = "2027-01-01"),
            task.copy(id = "past"),
            task,
            task.copy(id = "later", date = "2027-01-02")
        ), setOf("todo:done", "todo:past"))
        assertEquals(listOf(
            WidgetRow("todo:done", "전화", true, null, "14:00", 1, 1),
            WidgetRow("todo:t", "전화", false, null, "14:00", 0, 1)
        ), data.widgetRows(true, today, completedLast = true))
        assertSame(data, data.setWidgetChecked(true, today, "todo:past", false))
        assertSame(data, data.setWidgetChecked(true, today, "todo:later", true))
    }

    @Test fun checkingAnOverdueTaskRecordsTodayOnceAndUndoKeepsItDueToday() {
        val data = RoutineData(listOf(routine), listOf(task), setOf("r:2027-01-01"))
        val done = data.setWidgetChecked(true, today, "todo:t", true)
        val moved = data.copy(todos = listOf(task.copy(date = "2027-01-01")))
        assertEquals(moved.copy(checks = setOf("r:2027-01-01", "todo:t")), done)
        assertSame(done, done.setWidgetChecked(true, today, "todo:t", true))
        assertTrue(done.widgetRows(true, today.plusDays(1), false).isEmpty())
        assertEquals(moved, done.setWidgetChecked(true, today, "todo:t", false))
    }

    @Test fun completedLastStablyPartitionsOnlyScheduledRoutines() {
        val data = RoutineData(listOf(
            routine,
            routine.copy(id = "a", repeat = "weekly", dayMask = 16),
            routine.copy(id = "b"),
            routine.copy(id = "c"),
            routine.copy(id = "off", repeat = "weekly", dayMask = 1),
            routine.copy(id = "paused", status = "paused"),
            routine.copy(id = "future", start = "2027-01-02"),
            routine.copy(id = "expired", end = "2026-12-31")
        ), listOf(task), setOf("r:2027-01-01", "b:2027-01-01"))
        val rows = data.widgetRows(false, today, completedLast = false)
        assertEquals(listOf("r:2027-01-01", "a:2027-01-01", "b:2027-01-01", "c:2027-01-01"), rows.map { it.key })
        assertEquals(WidgetRow("r:2027-01-01", "산책", true, 3, "08:30", 1, 1), rows.first())
        assertEquals(listOf(rows[1], rows[3], rows[0], rows[2]), data.widgetRows(false, today, completedLast = true))
        assertSame(data, data.setWidgetChecked(false, today, "off:2027-01-01", true))
        assertSame(data, data.setWidgetChecked(false, today, "paused:2027-01-01", true))
    }

    @Test fun wrongWidgetDeletedRowsAndOldPeriodsCannotChangeHistory() {
        val data = RoutineData(listOf(routine), listOf(task), setOf("r:2026-12-31"))
        assertSame(data, data.setWidgetChecked(false, today, "todo:t", true))
        assertSame(data, data.setWidgetChecked(true, today, "r:2027-01-01", true))
        assertSame(data, data.setWidgetChecked(false, today, "deleted:2027-01-01", true))
        assertSame(data, data.setWidgetChecked(true, today, "todo:deleted", true))
        assertSame(data, data.setWidgetChecked(false, today, "r:2026-12-31", false))
    }

    @Test fun flexibleGoalsUsePeriodKeysAcrossTheNewYear() {
        val rows = listOf("weekly", "monthly", "yearly").map {
            routine.copy(id = it, repeat = it, mode = "any", goal = 4)
        }
        val data = RoutineData(rows, emptyList(), emptySet())
        val sunday = data.widgetRows(false, LocalDate.of(2027, 1, 3), false)
        assertEquals(listOf("D-Day", "D-28", "D-362"), sunday.map { it.deadline })
        val keys = sunday.map { it.key }
        assertEquals(listOf("weekly:2026-12-28", "monthly:2027-01-01", "yearly:2027-01-01"), keys)
        val done = data.setWidgetChecked(false, today, keys.first(), true)
        assertEquals(setOf("weekly:2026-12-28"), done.checks)
        assertEquals(4, done.widgetRows(false, today, false).first().count)
        assertEquals(0, done.widgetRows(false, LocalDate.of(2027, 1, 4), false).first().count)
    }

    @Test fun finishingACountedGoalClearsOnlyThatPeriodsPartialCount() {
        val weekly = routine.copy(repeat = "weekly", mode = "any", goal = 3,
            notes = mapOf("2027-01-01" to "메모"), counts = mapOf("2026-12-21" to 1, "2026-12-28" to 2))
        val data = RoutineData(listOf(weekly), listOf(task), emptySet())
        val key = "r:2026-12-28"
        assertEquals(WidgetRow(key, "산책", false, 3, "08:30", 2, 3, "D-2"), data.widgetRows(false, today, true).single())
        assertSame(data, data.setWidgetChecked(false, today, key, false))
        val done = data.setWidgetChecked(false, today, key, true)
        val reset = data.copy(routines = listOf(weekly.copy(counts = mapOf("2026-12-21" to 1))))
        assertEquals(reset.copy(checks = setOf(key)), done)
        assertSame(done, done.setWidgetChecked(false, today, key, true))
        assertEquals(reset, done.setWidgetChecked(false, today, key, false))
    }

    @Test fun loweredGoalCannotDisplayAsCompletedWithoutACheck() {
        val row = routine.copy(goal = 2, counts = mapOf("2027-01-01" to 5))
        val data = RoutineData(listOf(row), emptyList(), emptySet())
        assertEquals(WidgetRow("r:2027-01-01", "산책", false, 3, "08:30", 1, 2),
            data.widgetRows(false, today, false).single())
    }

    @Test fun staleSessionAndYesterdayCannotWriteOrReplayAWidgetClick() {
        val state = RoutineData(emptyList(), listOf(task), emptySet())
        val original = memoryPreferences().apply { edit().putRoutineData(state).apply() }
        val other = memoryPreferences().apply { edit().putRoutineData(state).apply() }
        val action = WidgetCheck("first", today.toString(), true, task.key, true)
        assertNull(action.applyTo(other, "second", today))
        assertNull(action.applyTo(original, "first", today.plusDays(1)))
        assertEquals(state, other.readRoutineData())
        assertEquals(0L, other.getLong(WIDGET_REVISION, 0L))
        assertEquals(state, original.readRoutineData())
        assertNotNull(action.applyTo(original, "first", today))
        assertNull(action.applyTo(original, "first", today))
        assertEquals(1L, original.getLong(WIDGET_REVISION, 0L))
        assertEquals(setOf(task.key), original.readRoutineData().checks)
        assertEquals(emptySet<String>(), action.copy(checked = false).applyTo(original, "first", today)?.checks)
        assertEquals(2L, original.getLong(WIDGET_REVISION, 0L))
    }
}
