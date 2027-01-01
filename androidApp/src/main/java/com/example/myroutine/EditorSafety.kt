package com.example.myroutine

import java.time.LocalDate

// Editors can stay open across an automatic Drive refresh.
internal fun resolveEdit(original: Routine?, draft: Routine, latest: Routine?): Routine? {
    if (original == null) return draft.takeIf { latest == null }
    if (latest == null || latest.copy(notes = original.notes, counts = original.counts,
            completedOn = original.completedOn) != original) return null
    return draft.copy(notes = latest.notes, counts = latest.counts, completedOn = latest.completedOn)
}

internal fun resolveOrder(original: List<Routine>, draft: List<Routine>, latest: List<Routine>) =
    draft.takeIf { latest == original }

internal fun Todo.completedOn(day: LocalDate) = copy(date = day.toString())

internal fun RoutineData.moveTodo(todo: Todo, day: LocalDate): RoutineData {
    if (todo !in todos) return this
    val moved = todo.copy(date = day.toString(), dateAssigned = true)
    return copy(todos = todos.map { if (it == todo) moved else it },
        checks = if (todo.date == moved.date) checks else checks - todo.key)
}

internal fun RoutineData.tasksFor(date: LocalDate, today: LocalDate) =
    todos.filter { it.effectiveDate(today, it.key in checks) == date }

internal fun RoutineData.todoGroups(today: LocalDate): Map<LocalDate, List<Todo>> {
    val day = today.toString()
    return todos.filter { it.key !in checks || it.date == day }
        .homeOrder(completedLast = true) { it.key in checks }
        .groupBy { it.effectiveDate(today, false) }.toSortedMap()
}
