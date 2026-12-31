package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class WidgetTapTest {
    private val date = LocalDate.of(2027, 1, 1)
    private val today = date.toString()

    @Test fun leaveCleanSheetButProtectDraftUntilTheUserDecides() {
        val calls = mutableListOf<String>()
        val cancel: () -> Unit = { calls.add("cancel widget request") }
        val dismiss: () -> Unit = { calls.add("close editor") }
        assertNull(widgetExit(null, false, dismiss))
        assertNull(widgetExit(null, true, dismiss))
        val clean = requireNotNull(widgetExit(cancel, false, dismiss))
        assertNull(clean.keepEditing)
        clean.openHome()
        assertEquals(listOf("close editor"), calls)
        calls.clear()
        val draft = requireNotNull(widgetExit(cancel, true, dismiss))
        assertTrue(calls.isEmpty())
        requireNotNull(draft.keepEditing).invoke()
        assertEquals(listOf("cancel widget request"), calls)
        calls.clear()
        requireNotNull(widgetExit(cancel, true, dismiss)).openHome()
        assertEquals(listOf("close editor"), calls)
    }

    @Test fun bodyAlwaysOpensHomeWithoutSendingACheck() {
        for (todos in listOf(true, false)) {
            assertSame(WidgetTap.Home, widgetTap("home", todos, null, null, null, null))
            assertSame(WidgetTap.Home, widgetTap("home", todos, "todo:one", true, "", today))
        }
    }

    @Test fun onlyExplicitCompleteCheckboxRequestsCanChangeData() {
        for (target in listOf(null, "", "title", "old")) {
            assertNull(widgetTap(target, false, "one:$today", true, "", today))
        }
        assertNull(widgetTap("check", true, null, true, "", today))
        assertNull(widgetTap("check", true, "", true, "", today))
        assertNull(widgetTap("check", true, "todo:one", null, "", today))
        assertNull(widgetTap("check", true, "todo:one", true, null, today))
        assertNull(widgetTap("check", true, "todo:one", true, "", null))
    }

    @Test fun bothCheckboxesSetAndClearOnlyTheRequestedRow() {
        val data = RoutineData(
            listOf(Routine("one", "산책", 127, start = today)),
            listOf(Todo("one", "전화", today)), emptySet()
        )
        val prefs = memoryPreferences().apply { edit().putRoutineData(data).apply() }
        for (todos in listOf(false, true)) {
            val key = if (todos) "todo:one" else "one:$today"
            fun click(checked: Boolean) =
                (widgetTap("check", todos, key, checked, "active", today) as WidgetCheck)
                    .applyTo(prefs, "active", date)
            assertEquals(setOf(key), click(true)?.checks)
            assertNull(click(true))
            assertEquals(data, click(false))
        }
        assertEquals(4L, prefs.getLong(WIDGET_REVISION, 0L))
    }
}
