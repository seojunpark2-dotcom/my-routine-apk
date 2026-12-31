package com.example.myroutine

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class FutureTodoImportTest {
    private val incoming = decodeData(
        """{"schema":1,"items":[],"todos":[
            {"id":"later","title":"점검","date":"2028-01-05","dateAssigned":true},
            {"id":"feb","title":"점검","date":"2027-02-05","dateAssigned":true}
        ],"checks":["todo:later"]}"""
    )
    private val existing = Todo("old", "점검", "2026-12-31")
    private val local = RoutineData(emptyList(), listOf(existing), setOf(existing.key))

    @Test fun sameTitleWithDifferentDatesSurvivesImportAndRoundTrip() {
        val merged = local.addNew(incoming)
        assertEquals(listOf(existing, Todo("later", "점검", "2028-01-05", dateAssigned = true),
            Todo("feb", "점검", "2027-02-05", dateAssigned = true)), merged.todos)
        assertEquals(setOf("todo:old", "todo:later"), merged.checks)
        assertEquals(LocalDate.of(2027, 2, 5), merged.todos.last().effectiveDate(LocalDate.of(2026, 12, 31), false))
        assertEquals(merged, decodeData(encodeData(merged)))
    }

    @Test fun repeatImportSkipsMatchingIdsAndDuplicateRowsWithoutRestoringAnUndoneCheck() {
        val edited = local.addNew(incoming).copy(checks = local.checks)
        assertEquals(edited, edited.addNew(incoming))
        val duplicate = incoming.todos.last().copy(id = "another")
        val repeated = incoming.copy(todos = incoming.todos + duplicate, checks = setOf(duplicate.key))
        assertEquals(edited, local.addNew(repeated))
        assertEquals(edited, edited.addNew(repeated))
    }

    @Test fun dateSummaryIgnoresUndatedAndPreviouslyImportedTasks() {
        assertEquals("", local.todos.importDateSummary())
        assertEquals("날짜 지정 2개 · 2027-02-05 ~ 2028-01-05", local.addNew(incoming).todos.importDateSummary())
        val partial = local.addNew(incoming.copy(todos = incoming.todos.take(1)))
        val candidates = partial.addNew(incoming).todos.drop(partial.todos.size)
        assertEquals("날짜 지정 1개 · 2027-02-05", candidates.importDateSummary())
    }
}
