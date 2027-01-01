package com.example.myroutine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SyncMergeTest {
    private data class Entry(val id: String, val name: String)
    private val a = Entry("1", "물 마시기")
    private val b = Entry("2", "운동")
    private val edited = a.copy(name = "아침에 물 마시기")
    private fun merge(base: List<Entry>, local: List<Entry>, remote: List<Entry>) =
        mergeRows(base, local, remote) { it.id }

    @Test fun firstConnectionKeepsUnrelatedEntriesAndDeduplicatesEqualOnes() {
        assertEquals(listOf(a, b), merge(emptyList(), listOf(a), listOf(a, b)))
    }

    @Test fun changesFromBothDevicesSurvive() {
        val other = b.copy(name = "산책")
        assertEquals(listOf(edited, other), merge(listOf(a, b), listOf(edited, b), listOf(a, other)))
    }

    @Test fun anUnchangedDeviceKeepsTheOrderFromTheOtherDevice() {
        val third = Entry("3", "책 읽기")
        assertEquals(listOf(a, b, third), merge(listOf(a, third), listOf(a, third), listOf(a, b, third)))
        assertEquals(listOf(b, a), merge(listOf(a, b), listOf(a, b), listOf(b, a)))
    }

    @Test fun completingAnItemOnOnePhoneConflictsWithDeletingItOnAnother() {
        assertThrows(SyncConflict::class.java) {
            mergeRows(listOf(a), listOf(a), emptyList(), localChanges = setOf(a.id)) { it.id }
        }
        assertThrows(SyncConflict::class.java) {
            mergeRows(listOf(a), emptyList(), listOf(a), remoteChanges = setOf(a.id)) { it.id }
        }
    }

    @Test fun deletingOnEitherDeviceDoesNotResurrectAnUnchangedItem() {
        assertEquals(emptyList<Entry>(), merge(listOf(a, b), listOf(a), listOf(b)))
    }

    @Test fun overlappingEditsAndDeleteVsEditNeverSilentlyOverwrite() {
        assertThrows(SyncConflict::class.java) {
            merge(listOf(a), listOf(edited), listOf(a.copy(name = "물")))
        }
        assertThrows(SyncConflict::class.java) { merge(listOf(a), emptyList(), listOf(edited)) }
    }

    @Test fun duplicateIdsDoNotSilentlyOverwrite() {
        assertThrows(IllegalArgumentException::class.java) {
            merge(emptyList(), emptyList(), listOf(a, edited))
        }
    }

    @Test fun choosingAConflictWinnerKeepsIndependentChanges() {
        val third = Entry("3", "책 읽기")
        val remote = listOf(a.copy(name = "물"), third)
        assertEquals(listOf(edited, b, third),
            mergeRows(listOf(a), listOf(edited, b), remote, ConflictResolution.LOCAL) { it.id })
        assertEquals(listOf(b, edited),
            mergeRows(listOf(a), listOf(b), listOf(edited), ConflictResolution.REMOTE) { it.id })
    }

    @Test fun togglingCarryMergesWithCompletionOnTheOtherDevice() {
        val row = Routine("r", "운동", 32, "weekly", "2026-01-01")
        val off = RoutineData(listOf(row), emptyList(), emptySet())
        val on = off.copy(routines = listOf(row.copy(keepFrom = "2027-01-01")))
        val checks = setOf("r:2027-01-02")
        assertEquals(on.copy(checks = checks),
            mergeData(off, on, off.copy(checks = checks), ConflictResolution.ASK))
        assertEquals(off.copy(checks = checks),
            mergeData(on, on.copy(checks = checks), off, ConflictResolution.ASK))
    }

    @Test fun checkingAndUncheckingOnDifferentDevicesAreBothKept() {
        val water = "1:2026-12-31"
        val todo = "todo:2"
        assertEquals(setOf(todo), mergeChecks(setOf(water), emptySet(), setOf(water, todo)))
        assertEquals(setOf(todo), mergeChecks(setOf(water), setOf(water, todo), emptySet()))
    }
}
