package com.example.myroutine

import org.junit.Assert.*
import org.junit.Test

class ImportColorsTest {
    private val id = "aaaaaaaa-aaaa-5aaa-8aaa-aaaaaaaaaaaa"
    private val other = "bbbbbbbb-bbbb-5bbb-8bbb-bbbbbbbbbbbb"
    private val row = Routine(id, "기존 이름", 127, start = "2026-01-01", goal = 3, tag = "태그",
        memo = "메모", notes = mapOf("2026-01-01" to "첫날"), counts = mapOf("2026-01-02" to 2),
        additional = listOf(RepeatRule(repeat = "weekly", dayMask = 1, time = "09:00", remind = true)))
    private val local = RoutineData(listOf(row), listOf(Todo("t", "할 일", "2026-01-01")),
        setOf("$id:2026-01-01", "todo:t"))

    private fun file(items: String) = decodeData(
        """{"schema":1,"items":[$items],"todos":[{"id":"n","title":"새 할 일","date":"2026-01-01"}],"checks":["todo:n"]}"""
    )

    @Test fun previewChangesOnlyTheMatchedColorAndCannotAddAnything() {
        val incoming = file("""{"id":"$id","title":"다른 이름","days":31,"color":4},
            {"id":"$other","title":"기존 이름","days":127,"color":7}""")
        val preview = local.previewColors(incoming)
        val expected = row.copy(color = 4)
        assertEquals(listOf(expected), preview.changes)
        assertEquals(local.copy(routines = listOf(expected)), preview.result)
        assertEquals(0, local.routines.single().color)
        assertTrue(preview.result.previewColors(incoming).changes.isEmpty())
        assertSame(preview.result, preview.result.previewColors(incoming).result)
        assertEquals(2, local.addNew(incoming).routines.size)
        assertEquals(row, local.addNew(incoming).routines.first())
    }

    @Test fun omittedDefaultAndNonMatchingColorsOfferNoChanges() {
        val input = file("""{"id":"$id","title":"기존 이름","days":127},
            {"id":"$other","title":"기존 이름","days":127,"color":0},
            {"id":"legacy","title":"기존 이름","days":127,"color":3}""")
        val current = local.copy(routines = listOf(row, row.copy(id = other), row.copy(id = "legacy")))
        assertSame(current, current.previewColors(input).result)
        val similar = file("""{"id":"${id.uppercase()}","title":"기존 이름","days":127,"color":2}""")
        assertSame(local, local.previewColors(similar).result)
    }

    @Test fun matchingUsesExactIdsAndKeepsDeviceOrderEvenForIdenticalTitles() {
        val second = row.copy(id = other)
        val current = local.copy(routines = listOf(row, second))
        val incoming = file("""{"id":"$other","title":"기존 이름","days":127,"color":${routineColors.lastIndex}},
            {"id":"$id","title":"기존 이름","days":127,"color":1}""")
        val expected = listOf(row.copy(color = 1), second.copy(color = routineColors.lastIndex))
        val preview = current.previewColors(incoming)
        assertEquals(expected, preview.changes)
        assertEquals(current.copy(routines = expected), preview.result)
    }

    @Test fun editedColorsAndDeletedRowsAreSkippedWhenRefreshingAPreview() {
        val incoming = file("""{"id":"$id","title":"기존 이름","days":127,"color":5}""")
        val edited = local.copy(routines = listOf(row.copy(color = 1)))
        assertTrue(edited.previewColors(incoming).changes.isEmpty())
        val removed = RoutineData(emptyList(), emptyList(), emptySet())
        assertSame(removed, removed.previewColors(incoming).result)
    }

    @Test fun invalidColorsAreRejectedBeforePreview() {
        for (bad in listOf("-1", "10000", "null", "1.5", "\"1\"")) {
            assertThrows(IllegalArgumentException::class.java) {
                file("""{"id":"$id","title":"예시","days":127,"color":$bad}""")
            }
        }
    }

    @Test fun drivePreservesRemoteNotesAlongsideALocalColorChange() {
        val incoming = file("""{"id":"$id","title":"기존 이름","days":127,"color":2}""")
        val applied = local.previewColors(incoming).result
        val remote = row.copy(notes = row.notes + ("2026-01-02" to "추가"))
        val merged = mergeData(local, applied, local.copy(routines = listOf(remote)), ConflictResolution.ASK)
        assertEquals(local.copy(routines = listOf(remote.copy(color = 2))), decodeData(encodeData(merged)))
        assertThrows(SyncConflict::class.java) {
            mergeData(local, applied, local.copy(routines = listOf(row.copy(color = 3))), ConflictResolution.ASK)
        }
    }

    @Test fun importStopsIfAccountDataOrWidgetChangesBeforeConfirmation() {
        var saved = 0
        fun attempt(now: RoutineData = local, epoch: String = "session", same: Boolean = true, version: Long = 2) =
            applyImportIfCurrent(local, now, "session", epoch, same, 2L, version) { saved++ }

        assertFalse(attempt(epoch = "another"))
        assertFalse(attempt(same = false))
        assertFalse(attempt(version = 3))
        assertFalse(attempt(local.copy(checks = emptySet())))
        assertFalse(attempt(local.copy(routines = emptyList())))
        assertEquals(0, saved)
        assertTrue(attempt(local.copy()))
        assertEquals(1, saved)
    }
}
