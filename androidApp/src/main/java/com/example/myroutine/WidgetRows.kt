package com.example.myroutine

import java.time.LocalDate

internal data class WidgetRow(
    val key: String,
    val title: String,
    val checked: Boolean,
    val color: Int?,
    val time: String,
    val count: Int,
    val goal: Int,
    val deadline: String = "",
)

internal fun RoutineData.widgetRows(todos: Boolean, today: LocalDate, completedLast: Boolean): List<WidgetRow> {
    if (todos) return tasksFor(today, today).map { task ->
        val done = task.key in checks
        WidgetRow(task.key, task.title, done, null, task.time, if (done) 1 else 0, 1)
    }.homeOrder(completedLast = true) { it.checked }
    val rows = routines.mapNotNull { routine ->
        if (!routine.occursOn(today)) return@mapNotNull null
        val key = routine.completionKey(today)
        val done = key in checks
        val rule = routine.forDate(today)
        val count = if (done) rule.goal
            else (routine.counts[key.substringAfter(':')] ?: 0).coerceIn(0, rule.goal - 1)
        WidgetRow(key, routine.title, done, routine.color, rule.time, count, rule.goal, routine.deadline(today))
    }
    return rows.homeOrder(completedLast) { it.checked }
}

internal data class WidgetLayer(val index: Int, val delta: Int)

// Budget for the static cell and up to three moving layers. Don't swap adapters mid-slide.
internal fun inlineWidgetRows(count: Int) = count <= 100 / 4

internal data class WidgetSlide(val from: Int, val to: Int) {
    // Each ListView cell clips its own slice of the incoming, outgoing and travelling rows.
    // Indices refer to the final list. Draw the tapped row last, above its neighbours.
    fun layers(slot: Int): List<WidgetLayer> = buildList {
        if (slot !in minOf(from, to)..maxOf(from, to)) return@buildList
        val step = if (to > from) 1 else -1
        if (slot != to) add(WidgetLayer(slot, -step))
        if (slot != from) add(WidgetLayer(slot - step, -step))
        add(WidgetLayer(to, to - from))
    }
}

internal fun widgetSlide(previous: List<WidgetRow>, current: List<WidgetRow>, key: String): WidgetSlide? {
    if (previous.size != current.size) return null
    val from = previous.indexOfFirst { it.key == key }
    val to = current.indexOfFirst { it.key == key }
    if (from < 0 || to < 0 || from == to || previous[from].checked == current[to].checked) return null
    if (previous.indices.any { previous[it].key != current[projectedSlot(it, from, to)].key }) return null
    return WidgetSlide(from, to)
}

internal fun RoutineData.setWidgetChecked(todos: Boolean, today: LocalDate, key: String, checked: Boolean): RoutineData {
    val wasChecked = key in checks
    if (checked == wasChecked) return this
    val updated = if (todos) {
        val task = this.todos.firstOrNull { it.key == key } ?: return this
        if (task.effectiveDate(today, wasChecked) != today) return this
        if (checked && task.date != today.toString()) {
            copy(todos = this.todos.map { if (it === task) task.completedOn(today) else it })
        } else this
    } else {
        val id = key.substringBefore(':')
        val routine = routines.firstOrNull { it.id == id } ?: return this
        if (!routine.occursOn(today) || routine.completionKey(today) != key) return this
        val period = key.substringAfter(':')
        if (checked && routine.forDate(today).goal > 1 && period in routine.counts) {
            copy(routines = routines.map { if (it === routine) routine.copy(counts = routine.counts - period) else it })
        } else this
    }
    return updated.copy(checks = if (checked) checks + key else checks - key)
}
