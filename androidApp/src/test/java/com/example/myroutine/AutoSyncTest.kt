package com.example.myroutine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AutoSyncTest {
    @Test fun partialAndCompletedCountsAreOneDecisionForAPeriod() {
        val day = "2026-12-31"
        val daily = Routine("r", "물", 127, start = day, goal = 3)
        val weekly = daily.copy(repeat = "weekly", mode = "any")
        for ((routine, key) in listOf(daily to "r:2026-12-31", weekly to "r:2026-12-28")) {
            fun partial(n: Int) = RoutineData(listOf(routine.copy(counts = mapOf(day to n))), emptyList(), emptySet())
            val complete = RoutineData(listOf(routine), emptyList(), setOf(key))
            val base = partial(1)
            val local = partial(2)
            assertThrows(SyncConflict::class.java) { mergeData(base, local, complete, ConflictResolution.ASK) }
            assertEquals(local, mergeData(base, local, complete, ConflictResolution.LOCAL))
            assertEquals(complete, mergeData(base, local, complete, ConflictResolution.REMOTE))
            assertEquals(local, mergeData(base, complete, local, ConflictResolution.REMOTE))
            assertEquals(complete, mergeData(base, complete, local, ConflictResolution.LOCAL))
            assertEquals(complete, mergeData(base, base, complete, ConflictResolution.ASK))
        }
    }

    @Test fun independentDailyNotesAndCountsSurviveAlongsideMetadataEdits() {
        val routine = Routine("r", "약", 127, goal = 3)
        val base = RoutineData(listOf(routine), emptyList(), emptySet())
        val day1 = "2026-12-30"
        val day2 = "2026-12-31"
        val a = routine.copy(title = "비타민", notes = mapOf(day1 to "아침"), counts = mapOf(day1 to 1))
        val b = routine.copy(notes = mapOf(day2 to "점심"), counts = mapOf(day2 to 2))
        val merged = mergeData(base, base.copy(routines = listOf(a)), base.copy(routines = listOf(b)), ConflictResolution.ASK)
        assertEquals(listOf(a.copy(notes = mapOf(day1 to "아침", day2 to "점심"),
            counts = mapOf(day1 to 1, day2 to 2))), merged.routines)
    }

    @Test fun keepingAnEditedRowOverDeletionAlsoPreservesItsExistingChecks() {
        val task = Todo("a", "운동", "2026-12-31")
        val base = RoutineData(emptyList(), listOf(task), setOf(task.key))
        val local = base.copy(todos = listOf(task.copy(title = "산책")))
        val remote = base.copy(todos = emptyList(), checks = emptySet())
        assertEquals(local, mergeData(base, local, remote, ConflictResolution.LOCAL))
        assertEquals(local, mergeData(base, remote, local, ConflictResolution.REMOTE))
    }

    @Test fun guestAndAccountsHaveIndependentStorageAndMismatchesFailClosed() {
        val alice = accountFile("alice", null)
        val bob = accountFile("bob", null)
        assertEquals("routines", guestFile)
        assertEquals(3, setOf(guestFile, alice, bob).size)
        assertEquals(alice, accountFile("alice", alice))
        assertThrows(IllegalArgumentException::class.java) { accountFile("bob", alice) }
        assertThrows(IllegalArgumentException::class.java) { accountFile("../invalid", null) }
    }

    @Test fun guestItemsAreNotCopiedWithoutExplicitConsent() {
        val guest = RoutineData(emptyList(), listOf(Todo("a", "운동", "2026-12-31")), emptySet())
        val target = RoutineData(emptyList(), listOf(Todo("b", "물", "2026-12-31")), emptySet())
        assertEquals(target, initialSyncData(target, guest, false))
        assertEquals(target.todos + guest.todos, initialSyncData(target, guest, true).todos)
    }

    @Test fun loginOrCancellationAloneDoesNotStartAutomaticSync() {
        assertEquals(false, autoSyncDue(false, true, true))
        assertEquals(false, autoSyncDue(false, false, true))
    }

    @Test fun aSuccessfulMergeDoesNotTriggerAnotherUpload() {
        assertEquals(false, autoSyncDue(true, false, false))
        assertEquals(true, autoSyncDue(true, true, false))
        assertEquals(true, autoSyncDue(true, false, true))
    }

    @Test fun deletingAnItemDoesNotLoseCompletionAddedByAnotherDevice() {
        val task = Todo("a", "운동", "2026-12-31")
        val base = RoutineData(emptyList(), listOf(task), emptySet())
        val local = base.copy(todos = emptyList())
        val remote = base.copy(checks = setOf(task.key))
        assertThrows(SyncConflict::class.java) { mergeData(base, local, remote, ConflictResolution.ASK) }
        assertEquals(local, mergeData(base, local, remote, ConflictResolution.LOCAL))
        assertEquals(remote, mergeData(base, local, remote, ConflictResolution.REMOTE))
    }
}
