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
        val data = RoutineData(listOf(r), emptyList(), setOf(r.completionKey(thursday)))
        assertEquals(1f,data.fraction(thursday,thursday,true))
        assertEquals(0f,data.fraction(thursday.minusDays(1),thursday,true))
    }
}
