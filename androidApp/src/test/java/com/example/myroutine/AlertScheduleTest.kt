package com.example.myroutine

import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AlertScheduleTest {
    private val now = LocalDateTime.parse("2026-12-31T08:00")
    private val item = Routine("1", "일정", 127, start = "2026-12-30", time = "10:00", remind = true)
    private val todo = Todo("2", "작업", "2026-12-31", time = "09:00", remind = true)
    private val options = AppSettings()

    @Test fun earliestAlertSkipsCompletedTasks() {
        val data = RoutineData(listOf(item), listOf(todo), emptySet())
        assertEquals(now.plusHours(1), nextAlertTime(now, options, data))
        val checked = data.copy(checks = setOf(todo.key))
        assertEquals(now.plusHours(2), nextAlertTime(now, options, checked))
        assertEquals(listOf("일정"), alertTitles(now.plusHours(2), options, checked))
        assertEquals(emptyList<String>(), alertTitles(now.plusHours(1), options, checked))
    }

    @Test fun disabledAlertsCancelTheAlarm() {
        val data = RoutineData(listOf(item.copy(remind = false)), emptyList(), emptySet())
        assertNull(nextAlertTime(now, options, data))
        val daily = options.copy(dailyAlert = true, alertMinutes = 7 * 60)
        assertEquals(now.plusDays(1).minusHours(1), nextAlertTime(now, daily, data))
    }

    @Test fun dayEndMovesEarlyReminderToTheNextCalendarDay() {
        val late = options.copy(dayEndMinutes = 180)
        val data = RoutineData(emptyList(), listOf(todo.copy(time = "01:30")), emptySet())
        val due = LocalDateTime.parse("2027-01-01T01:30")
        assertEquals(due, nextAlertTime(now, late, data))
        assertEquals(listOf("작업"), alertTitles(due, late, data))
    }
}
