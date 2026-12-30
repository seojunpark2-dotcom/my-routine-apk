package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class RoutineDataTest {
    private val thursday = LocalDate.of(2026,12,31)
    private val row = Routine("id","운동",127, "weekly", "2026-01-01", "any")

    @Test fun weeklyKeyCrossesYear() {
        assertEquals("id:2026-12-28", row.completionKey(thursday.plusDays(1)))
        assertEquals(3L, row.remainingDays(thursday))
    }
    @Test fun pauseAndEndAreRespected() {
        assertFalse(row.copy(status="paused").occursOn(thursday))
        assertTrue(row.copy(end="2026-12-31").occursOn(thursday))
        assertFalse(row.copy(end="2026-12-31").occursOn(thursday.plusDays(1)))
    }
    @Test fun repeatImportKeepsOriginalAndSkipsDuplicates() {
        val original = RoutineData(listOf(row),emptyList(),setOf(row.completionKey(thursday)))
        val incoming = RoutineData(listOf(row.copy(id="other")),listOf(Todo("t","장보기","2026-12-31")),setOf("todo:t"))
        val first = original.addNew(incoming)
        assertEquals(1,first.routines.size)
        assertEquals(1,first.todos.size)
        assertEquals(first, first.addNew(incoming))
        assertEquals(original.checks+"todo:t", first.checks)
    }
}
