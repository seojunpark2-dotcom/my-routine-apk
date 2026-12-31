package com.example.myroutine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OrderSyncTest {
    private val day = "2027-01-01"
    private val a = Todo("a", "Task", day)
    private val b = a.copy(id = "b")
    private val c = a.copy(id = "c")
    private val d = a.copy(id = "d")
    private val base = RoutineData(emptyList(), listOf(a, b, c), emptySet())

    @Test fun localAppendKeepsRemoteRoutineOrderAndArchivedHistory() {
        val first = Routine("first", "Routine", 127, start = day)
        val ended = first.copy(id = "ended", status = "ended", end = day)
        val second = first.copy(id = "second")
        val added = first.copy(id = "added")
        val old = base.copy(routines = listOf(first, ended, second), checks = setOf("ended:$day"))
        val edited = ended.copy(notes = mapOf(day to "note"))
        val local = old.copy(routines = listOf(first, edited, second, added))
        val remote = old.copy(routines = listOf(second, ended, first))
        assertEquals(old.copy(routines = listOf(second, edited, first, added)),
            mergeData(old, local, remote, ConflictResolution.ASK))
    }

    @Test fun remoteAppendKeepsLocalTodoOrderAndCompletion() {
        val local = base.copy(todos = listOf(c, a, b))
        val remote = base.copy(todos = listOf(a, b, c, d), checks = setOf(d.key))
        assertEquals(remote.copy(todos = listOf(c, a, b, d)),
            mergeData(base, local, remote, ConflictResolution.ASK))
    }

    @Test fun concurrentAdditionsKeepFrontMiddleAndEndPositions() {
        val e = a.copy(id = "e")
        val old = base.copy(todos = listOf(a, b))
        val local = old.copy(todos = listOf(a, b, c))
        val remote = old.copy(todos = listOf(d, b, e, a))
        val expected = listOf(d, b, e, a, c)
        assertEquals(expected, mergeData(old, local, remote, ConflictResolution.ASK).todos)
        assertEquals(expected, mergeData(old, remote, local, ConflictResolution.ASK).todos)
    }

    @Test fun additionsInTheSameGapKeepLocalFirstAndDeduplicateSharedIds() {
        val e = a.copy(id = "e")
        val old = base.copy(todos = listOf(a, b))
        val local = old.copy(todos = listOf(a, c, e, b))
        val remote = old.copy(todos = listOf(a, e, d, b))
        assertEquals(listOf(a, c, e, d, b), mergeData(old, local, remote, ConflictResolution.ASK).todos)
    }

    @Test fun deletingOneTodoDoesNotUndoRemoteOrderOrResurrectIt() {
        val local = base.copy(todos = listOf(a, c))
        val remote = base.copy(todos = listOf(c, b, a))
        assertEquals(listOf(c, a), mergeData(base, local, remote, ConflictResolution.ASK).todos)
    }

    @Test fun differentReordersRequireAChoiceWithoutLosingIndependentEdits() {
        val edited = b.copy(memo = "note")
        val local = base.copy(todos = listOf(b, a, c, d))
        val remote = base.copy(todos = listOf(a, c, edited))
        assertThrows(SyncConflict::class.java) { mergeData(base, local, remote, ConflictResolution.ASK) }
        assertEquals(listOf(edited, a, c, d), mergeData(base, local, remote, ConflictResolution.LOCAL).todos)
        assertEquals(listOf(a, c, edited, d), mergeData(base, local, remote, ConflictResolution.REMOTE).todos)
    }

    @Test fun matchingReordersDoNotConflict() {
        val local = base.copy(todos = listOf(c, b, a, d))
        val remote = base.copy(todos = listOf(c, b, a))
        assertEquals(local, mergeData(base, local, remote, ConflictResolution.ASK))
    }
}
