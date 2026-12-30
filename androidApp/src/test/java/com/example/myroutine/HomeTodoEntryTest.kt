package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTodoEntryTest {
    private val today = LocalDate.of(2026, 12, 31)

    @Test fun emptyInputDoesNotCreateATask() {
        val entry = HomeTodoEntry(today)
        entry.open()
        entry.update("   \n ")
        assertNull(entry.submit(today, false))
        assertNull(entry.text)
    }

    @Test fun keyboardDoneAndEnterMayOnlyConsumeTheDraftOnce() {
        val entry = HomeTodoEntry(today)
        entry.open()
        entry.update("  우편 보내기  ")
        entry.open()
        val task = requireNotNull(entry.submit(today, false))
        assertEquals("우편 보내기", task.title)
        assertEquals("2026-12-31", task.date)
        assertFalse(task.dateAssigned)
        entry.update("이전 키보드 입력")
        assertNull(entry.submit(today, false))
    }

    @Test fun keepsSelectedDateAndRespectsAutomaticAssignment() {
        for (offset in listOf(-1L, 0L, 1L)) {
            val day = today.plusDays(offset)
            val entry = HomeTodoEntry(day)
            entry.open()
            entry.update("장보기")
            val task = requireNotNull(entry.submit(today, false))
            assertEquals(day.toString(), task.date)
            assertEquals(day != today, task.dateAssigned)
        }
        val entry = HomeTodoEntry(today)
        entry.open()
        entry.update("읽기")
        assertTrue(requireNotNull(entry.submit(today, true)).dateAssigned)
    }

    @Test fun dismissedDraftCannotSaveAfterDateOrAccountSwitch() {
        val entry = HomeTodoEntry(today)
        entry.open()
        entry.update("작성 중")
        entry.dismiss()
        entry.update("늦은 콜백")
        assertNull(entry.submit(today, false))
        entry.open()
        assertEquals("", entry.text)
    }

    @Test fun aLateSubmitMustStillMatchItsDayAndSession() {
        val task = Todo("old", "제목", today.toString())
        assertFalse(task.belongsToEntry(today.plusDays(1), "a", "a"))
        assertFalse(task.belongsToEntry(today, "a", "b"))
        assertTrue(task.belongsToEntry(today, "b", "b"))
    }
}
