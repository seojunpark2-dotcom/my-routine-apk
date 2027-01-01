package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WidgetRowsTest {
    private val today = LocalDate.of(2027, 1, 1)
    private val routine = Routine("r", "산책", 127, start = "2026-01-01", color = 3, time = "08:30")
    private val task = Todo("t", "전화", "2026-12-31", memo = "오후", time = "14:00", dateAssigned = true)

    @Test fun oldWeekendIsHiddenInListProgressAndWidgetEvenForAStaleTap() {
        val old = routine.copy(id = "old", repeat = "weekly", dayMask = 96)
        val data = RoutineData(listOf(old, routine), emptyList(), setOf("r:2027-01-01"))
        assertEquals(1f, data.fraction(today, today, true))
        assertEquals(listOf("r:2027-01-01"), data.widgetRows(false, today, true).map { it.key })
        val prefs = memoryPreferences()
        prefs.edit().putRoutineData(data).apply()
        val stale = WidgetCheck("e", today.toString(), false, "old:2026-12-27", true)
        assertNull(stale.applyTo(prefs, "e", today))
        assertEquals(data, prefs.readRoutineData())
        assertEquals("old:2027-01-02", data.widgetRows(false, today.plusDays(1), true).first().key)
        assertEquals("old:2027-01-03", data.widgetRows(false, today.plusDays(2), true).first().key)
        assertEquals(1, data.widgetRows(false, today.plusDays(3), true).size)
    }

    @Test fun tasksKeepHomeOrderAndOnlyRollOverUnfinishedItems() {
        val data = RoutineData(listOf(routine), listOf(
            task.copy(id = "done", date = "2027-01-01"),
            task.copy(id = "past"),
            task,
            task.copy(id = "later", date = "2027-01-02")
        ), setOf("todo:done", "todo:past"))
        assertEquals(listOf(
            WidgetRow("todo:t", "전화", false, null, "14:00", 0, 1),
            WidgetRow("todo:done", "전화", true, null, "14:00", 1, 1)
        ), data.widgetRows(true, today, completedLast = true))
        assertSame(data, data.setWidgetChecked(true, today, "todo:past", false))
        assertSame(data, data.setWidgetChecked(true, today, "todo:later", true))
    }

    @Test fun tasksAlwaysMoveBehindUnfinishedOnesAndReturnToManualOrder() {
        val tasks = listOf("c", "a", "b", "d").map { task.copy(id = it, date = today.toString()) }
        val data = RoutineData(emptyList(), tasks, setOf("todo:a"))
        for (setting in listOf(true, false)) {
            fun order(d: RoutineData) = d.widgetRows(true, today, setting).map { it.key.substringAfter(':') }
            assertEquals(listOf("c", "b", "d", "a"), order(data))
            val done = data.setWidgetChecked(true, today, "todo:c", true)
            assertEquals(listOf("b", "d", "c", "a"), order(done))
            assertEquals(tasks, done.todos)
            assertEquals(order(data), order(done.setWidgetChecked(true, today, "todo:c", false)))
        }
    }

    @Test fun keepTheSameAdapterEvenWhenEveryItemMoves() {
        assertTrue(inlineWidgetRows(0))
        assertTrue(inlineWidgetRows(25))
        assertFalse(inlineWidgetRows(26))
        assertFalse(inlineWidgetRows(101))
        val motion = WidgetSlide(0, 24)
        assertTrue((0..24).sumOf { 1 + motion.layers(it).size } <= 100)
    }

    @Test fun travellingCellsCannotCheckAnotherItemEvenWhenBoundLate() {
        for (todos in listOf(true, false)) {
            assertSame(WidgetTap.Settle, widgetTap("settle", todos, null, null, null, null))
            assertSame(WidgetTap.Settle, widgetTap("settle", todos, "neighbour", true, "active", today.toString()))
            assertSame(WidgetTap.Home, widgetTap("home", todos, null, null, null, null))
        }
    }

    @Test fun bothWidgetsMoveOneRowAcrossItsNeighboursAndReverseOnUndo() {
        val ids = listOf("a", "c", "d", "b", "e")
        val data = RoutineData(ids.map { routine.copy(id = it) }, ids.map { task.copy(id = it) }, emptySet())
        for (todos in listOf(false, true)) {
            val rows = data.widgetRows(todos, today, true)
            val key = rows[1].key
            val done = data.setWidgetChecked(todos, today, key, true)
            val after = done.widgetRows(todos, today, true)
            val down = requireNotNull(widgetSlide(rows, after, key))
            assertEquals(WidgetSlide(1, 4), down)
            assertTrue(down.layers(0).isEmpty())
            assertEquals(listOf(WidgetLayer(1, -1), WidgetLayer(4, 3)), down.layers(1))
            assertEquals(listOf(WidgetLayer(2, -1), WidgetLayer(1, -1), WidgetLayer(4, 3)), down.layers(2))
            assertEquals(listOf(WidgetLayer(3, -1), WidgetLayer(4, 3)), down.layers(4))
            val undone = done.setWidgetChecked(todos, today, key, false).widgetRows(todos, today, true)
            val up = requireNotNull(widgetSlide(after, undone, key))
            assertEquals(WidgetSlide(4, 1), up)
            assertEquals(listOf(WidgetLayer(3, 1), WidgetLayer(4, 1), WidgetLayer(1, -3)), up.layers(3))
            assertTrue(up.layers(5).isEmpty())
            assertNull(widgetSlide(rows, rows, key))
            val last = rows.last().key
            val unchangedOrder = data.setWidgetChecked(todos, today, last, true).widgetRows(todos, today, true)
            assertNull(widgetSlide(rows, unchangedOrder, last))
            assertNull(widgetSlide(emptyList(), after, key))
            assertNull(widgetSlide(rows, after, "absent"))
            assertNull(widgetSlide(rows, after.reversed(), key))
            if (!todos) assertNull(widgetSlide(rows, done.widgetRows(false, today, false), key))
        }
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
            routine.copy(id = "off", repeat = "weekly", dayMask = 1, keepFrom = "2026-12-28"),
            routine.copy(id = "paused", status = "paused"),
            routine.copy(id = "future", start = "2027-01-02"),
            routine.copy(id = "expired", end = "2026-12-31")
        ), listOf(task), setOf("r:2027-01-01", "b:2027-01-01"))
        val rows = data.widgetRows(false, today, completedLast = false)
        assertEquals(listOf("r:2027-01-01", "a:2027-01-01", "b:2027-01-01", "c:2027-01-01", "off:2026-12-28"), rows.map { it.key })
        assertEquals(WidgetRow("r:2027-01-01", "산책", true, 3, "08:30", 1, 1), rows.first())
        assertEquals(listOf(rows[1], rows[3], rows[4], rows[0], rows[2]), data.widgetRows(false, today, completedLast = true))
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
        assertEquals(reset.copy(checks = setOf(key), routines = listOf(reset.routines.single().copy(
            completedOn = mapOf("2026-12-28" to "2027-01-01")))), done)
        assertSame(done, done.setWidgetChecked(false, today, key, true))
        assertEquals(reset, done.setWidgetChecked(false, today, key, false))
    }

    @Test fun loweredGoalCannotDisplayAsCompletedWithoutACheck() {
        val row = routine.copy(goal = 2, counts = mapOf("2027-01-01" to 5))
        val data = RoutineData(listOf(row), emptyList(), emptySet())
        assertEquals(WidgetRow("r:2027-01-01", "산책", false, 3, "08:30", 1, 2),
            data.widgetRows(false, today, false).single())
    }

    @Test fun animateOnlyAcceptedWritesFromTheExactPreChangeSnapshot() {
        for (todos in listOf(true, false)) {
            val original = RoutineData(listOf(routine), listOf(task), emptySet())
            val prefs = memoryPreferences().apply { edit().putRoutineData(original).apply() }
            val key = original.widgetRows(todos, today, true).single().key
            val action = WidgetCheck("active", today.toString(), todos, key, true)
            val snapshots = mutableListOf<RoutineData>()
            fun apply(check: WidgetCheck) = check.applyTo(prefs, "active", today) { before ->
                assertEquals(prefs.readRoutineData(), before)
                snapshots.add(before)
            }
            assertNull(apply(action.copy(epoch = "old")))
            assertNull(apply(action.copy(day = today.minusDays(1).toString())))
            assertTrue(snapshots.isEmpty())
            val done = requireNotNull(apply(action))
            assertNull(apply(action))
            assertEquals(listOf(original), snapshots)
            assertNotNull(apply(action.copy(checked = false)))
            assertEquals(listOf(original, done), snapshots)
        }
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
