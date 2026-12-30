package com.example.myroutine

import java.time.LocalDate

// Editors can stay open across an automatic Drive refresh.
internal fun resolveEdit(original: Routine?, draft: Routine, latest: Routine?): Routine? {
    if (original == null) return draft.takeIf { latest == null }
    if (latest == null || latest.copy(notes = original.notes, counts = original.counts) != original) return null
    return draft.copy(notes = latest.notes, counts = latest.counts)
}

internal fun resolveOrder(original: List<Routine>, draft: List<Routine>, latest: List<Routine>) =
    draft.takeIf { latest == original }

internal fun Todo.completedOn(day: LocalDate) = copy(date = day.toString())

internal fun RoutineData.tasksFor(date: LocalDate, today: LocalDate) =
    todos.filter { it.effectiveDate(today, it.key in checks) == date }

internal fun RoutineData.incompleteGroups(today: LocalDate) =
    todos.filterNot { it.key in checks }.groupBy { it.effectiveDate(today, false) }.toSortedMap()
