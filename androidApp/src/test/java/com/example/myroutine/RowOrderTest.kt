package com.example.myroutine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RowOrderTest {
    private val day = "2026-12-31"
    private val ids = listOf("a", "b", "c")
    private val rows = listOf("a", "hidden", "b", "done", "c")
    private val data = RoutineData(
        rows.map { Routine(it, "루틴", 127, start = day, notes = mapOf(day to it)) },
        rows.map { Todo(it, "할 일", day, memo = it) },
        setOf("done:$day", "todo:done")
    )

    @Test fun draggingDownInsertsAtTheTargetAndKeepsFilteredRoutineSlotsFixed() {
        val move = RowOrder(false, ids, "a", "c")
        val (a, hidden, b, done, c) = data.routines
        assertEquals(listOf("b", "c", "a"), move.movedIds())
        assertEquals(data.copy(routines = listOf(b, hidden, c, done, a)), data.reorder(move))
        assertEquals(rows, data.routines.map { it.id })
        assertEquals(listOf("a", "b", "c"), ids)
    }

    @Test fun draggingUpUsesRawTodoIdsAndLeavesMatchingRoutineIdsAlone() {
        val move = RowOrder(true, ids, "c", "a")
        val (a, hidden, b, done, c) = data.todos
        assertEquals(listOf("c", "a", "b"), move.movedIds())
        assertEquals(data.copy(todos = listOf(c, hidden, a, done, b)), data.reorder(move))
        assertEquals(rows, data.todos.map { it.id })
    }

    @Test fun aShortMoveLeavesBothEndsOfTheSectionInPlace() {
        val move = RowOrder(false, listOf("a", "b", "c", "d", "e"), "b", "d")
        assertEquals(listOf("a", "c", "d", "b", "e"), move.movedIds())
    }

    @Test fun invalidDragsDoNotCreateNewPreviewOrData() {
        val move = RowOrder(true, ids, "a", "b")
        for (bad in listOf(
            move.copy(ids = emptyList()), move.copy(from = "b"),
            move.copy(from = "hidden"), move.copy(to = "done"),
            move.copy(ids = listOf("a", "b", "b")),
            move.copy(ids = listOf("a", " ", "b")),
            move.copy(ids = listOf("a", "todo", "b")),
            move.copy(ids = listOf("a", "x".repeat(257), "b")),
            RowOrder(true, listOf("todo:a", "todo:b"), "todo:a", "todo:b")
        )) {
            assertSame(bad.ids, bad.movedIds())
            assertSame(data, data.reorder(bad))
        }
    }

    @Test fun staleScopeAndDuplicateStorageIdsCannotOverwriteRows() {
        val move = RowOrder(false, ids, "a", "c")
        val missing = data.copy(routines = data.routines.filterNot { it.id == "b" })
        val changed = data.copy(routines = data.routines.reversed())
        val duplicate = data.copy(routines = data.routines + data.routines.first().copy(title = "다른 루틴"))
        for (current in listOf(missing, changed, duplicate)) {
            assertSame(current, current.reorder(move))
        }
        val applied = data.reorder(move.copy(tasks = true))
        assertSame(applied, applied.reorder(move.copy(tasks = true)))
    }

    @Test fun aWidgetChangeDuringTheDragRefreshesOnceWithoutSaving() {
        var refreshed = 0
        val accepted = data.applyOrderIfCurrent(RowOrder(true, ids, "a", "c"),
            data, "session", "session", true, 7L, 8L,
            { refreshed++ }, { error("Stale widget data was saved") })
        assertEquals(false, accepted)
        assertEquals(1, refreshed)
    }

    @Test fun currentDragSavesOnceAndDroppingInPlaceDoesNotWrite() {
        val saved = mutableListOf<RoutineData>()
        fun drop(to: String) = data.applyOrderIfCurrent(RowOrder(false, ids, "a", to),
            data.copy(), "session", "session", true, 7L, 7L,
            { error("Unnecessary refresh") }, { saved.add(it) })
        assertEquals(true, drop("a"))
        assertEquals(0, saved.size)
        assertEquals(true, drop("c"))
        val (a, hidden, b, done, c) = data.routines
        assertEquals(listOf(data.copy(routines = listOf(b, hidden, c, done, a))), saved)
    }

    @Test fun accountSessionOrDataChangesRequireARefresh() {
        fun reject(current: RoutineData = data, epoch: String = "session", accountMatches: Boolean = true) {
            var refreshed = 0
            val accepted = data.applyOrderIfCurrent(RowOrder(false, ids, "c", "a"),
                current, "session", epoch, accountMatches, 7L, 7L,
                { refreshed++ }, { error("Stale drag was saved") })
            assertEquals(false, accepted)
            assertEquals(1, refreshed)
        }
        reject(accountMatches = false)
        reject(epoch = "new session")
        reject(current = data.copy(checks = data.checks + "todo:a"))
    }
}
