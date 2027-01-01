package com.example.myroutine

import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class EditorSafetyTest {
    private val a = Routine("A","before",127)
    private val b = Routine("B","second",127)
    private val changed = a.copy(title = "after")

    @Test fun editingCannotDeleteRemoteActivityOrReviveDeletedRows() {
        val remote = a.copy(notes = mapOf("2026-12-31" to "memo"), counts = mapOf("2027-01-01" to 2))
        assertEquals(remote.copy(title = "after"), resolveEdit(a, changed, remote))
        assertNull(resolveEdit(a, changed, null))
        assertNull(resolveEdit(a, changed, remote.copy(tag = "new")))
        assertNull(resolveEdit(null, changed, a))
        assertEquals(changed, resolveEdit(null, changed, null))
    }

    @Test fun reorderMustRetainAddedRowsAndRemoteChanges() {
        val before = listOf(a, b)
        val reordered = listOf(b, a)
        assertEquals(reordered, resolveOrder(before, reordered, before))
        assertNull(resolveOrder(before, reordered, before + Routine("C","new",127)))
        assertNull(resolveOrder(before, reordered, listOf(changed,b)))
        assertNull(resolveOrder(before, reordered, listOf(b)))
    }

    @Test fun todoCompletionUsesTheSameDayAsHomeAcrossMidnight() {
        val preferences = memoryPreferences()
        preferences.writeDisplaySettings(AppSettings(dayEndMinutes = 180))
        val options = preferences.readDisplaySettings()
        val todo = Todo("2026-12-31", "read", "2026-12-30")
        val now = LocalDateTime.parse("2027-01-01T02:59")
        val day = now.routineDate(options)
        assertEquals(LocalDate.parse("2026-12-31"), day)
        assertEquals("2026-12-31", todo.completedOn(day).date)
        assertEquals("2027-01-01", todo.completedOn(now.plusMinutes(1).routineDate(options)).date)
        assertNotEquals(todo.key, "date:$day")
        val data = RoutineData(emptyList(), listOf(todo), emptySet())
        for (instant in listOf(now, now.plusMinutes(1))) {
            val today = instant.routineDate(options)
            val home = data.tasksFor(today, today).single().completedOn(today)
            val (date, tasks) = data.todoGroups(today).entries.single()
            val list = tasks.single().completedOn(date)
            assertEquals(home, list)
            val storage = memoryPreferences()
            storage.edit().putRoutineData(data.copy(todos = listOf(list), checks = setOf(list.key))).apply()
            val restored = storage.readRoutineData()
            assertEquals(today.toString(), restored.tasksFor(today, today).single().date)
            assertEquals(listOf(list), restored.todoGroups(today)[today])
            assertTrue(restored.todoGroups(today.plusDays(1)).isEmpty())
            assertEquals(1f, restored.fraction(today, today, true))
        }
    }

    @Test fun taskListKeepsTodaysChecksLastAndCarriesOnlyOpenTasksForward() {
        val today = LocalDate.parse("2027-01-01")
        val tomorrow = today.plusDays(1)
        val late = Todo("a", "읽기", "2026-12-31")
        val done = Todo("b", "읽기", "2027-01-01")
        val future = Todo("c", "예약", "2027-01-02")
        val pending = done.copy(id = "d")
        val secondDone = done.copy(id = "e")
        val pastDone = late.copy(id = "f")
        val futureDone = future.copy(id = "g")
        val data = RoutineData(emptyList(), listOf(future, done, late, secondDone, pending, pastDone, futureDone),
            setOf(done.key, secondDone.key, pastDone.key, futureDone.key))
        val groups = data.todoGroups(today)
        assertEquals(listOf(today, tomorrow), groups.keys.toList())
        assertEquals(listOf(late, pending, done, secondDone), groups[today])
        assertEquals(listOf(future), groups[tomorrow])
        assertEquals(listOf(future, late, pending, futureDone), data.todoGroups(tomorrow)[tomorrow])
        assertEquals(listOf(done, late, pending, secondDone), data.copy(checks = data.checks - done.key).todoGroups(today)[today])
    }
}
