package com.example.myroutine

import java.time.format.DateTimeParseException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CompletionDatesTest {
    private val row = Routine("r", "읽기", 127, "monthly", "2027-01-10", "any")
    private val base = RoutineData(listOf(row), emptyList(), emptySet())
    private fun completed(day: String) = base.copy(
        routines = listOf(row.copy(completedOn = mapOf("2027-01-01" to day))),
        checks = setOf("r:2027-01-01")
    )
    private val done = completed("2027-01-15")

    @Test fun completionDatesSurvivePreferencesAndTransferWithoutUpgradingLegacyRows() {
        val prefs = memoryPreferences()
        prefs.edit().putRoutineData(done).apply()
        assertEquals(done, prefs.readRoutineData())
        val transfer = encodeData(done)
        assertEquals(3, JSONObject(transfer).getInt("schema"))
        assertEquals(done, decodeData(transfer))
        val legacy = base.copy(checks = done.checks)
        assertEquals(1, JSONObject(encodeData(legacy)).getInt("schema"))
        assertEquals(legacy, decodeData(encodeData(legacy)))
    }

    @Test fun invalidDatesAndOrphansAreRejected() {
        assertThrows(DateTimeParseException::class.java) {
            decodeData(encodeData(completed("2027-02-29")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            decodeData(encodeData(done.copy(checks = emptySet())))
        }
    }

    @Test fun completionDatesAreActivityWhenEditingAndImporting() {
        val latest = done.routines.single()
        assertEquals(latest.copy(title = "책"), resolveEdit(row, row.copy(title = "책"), latest))
        assertEquals(done, done.addNew(base.copy(routines = listOf(row.copy(id = "other")))))
    }

    @Test fun mergeKeepsOrRemovesTheActualDayTogetherWithItsCheck() {
        val edited = row.copy(title = "책")
        val local = base.copy(routines = listOf(edited))
        val merged = mergeData(base, local, done, ConflictResolution.ASK)
        assertEquals(done.copy(routines = listOf(done.routines.single().copy(title = "책"))), merged)
        assertEquals(local, mergeData(done, merged, base, ConflictResolution.ASK))
        val changed = completed("2027-01-20")
        assertThrows(SyncConflict::class.java) { mergeData(done, changed, base, ConflictResolution.ASK) }
        assertEquals(base, mergeData(done, changed, base, ConflictResolution.REMOTE))
        assertEquals(changed, mergeData(done, changed, base, ConflictResolution.LOCAL))
        val deleted = base.copy(routines = emptyList())
        assertThrows(SyncConflict::class.java) { mergeData(done, changed, deleted, ConflictResolution.ASK) }
        assertEquals(changed, mergeData(done, changed, deleted, ConflictResolution.LOCAL))
        assertEquals(deleted, mergeData(done, changed, deleted, ConflictResolution.REMOTE))
    }
}
