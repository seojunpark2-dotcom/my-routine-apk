package com.example.myroutine

internal data class RowOrder(val tasks: Boolean, val ids: List<String>, val from: String, val to: String)

internal fun RoutineData.applyOrderIfCurrent(
    move: RowOrder, current: RoutineData, expectedEpoch: String, currentEpoch: String,
    accountMatches: Boolean, expectedRevision: Long, currentRevision: Long,
    refresh: () -> Unit, save: (RoutineData) -> Unit,
): Boolean {
    val updated = reorder(move)
    if (updated === this) return true
    val accepted = applyImportIfCurrent(
        this, current, expectedEpoch, currentEpoch, accountMatches, expectedRevision, currentRevision
    ) { save(updated) }
    if (!accepted) refresh()
    return accepted
}

internal fun RowOrder.movedIds(): List<String> {
    if (from == to || ids.size < 2) return ids
    val start = ids.indexOf(from)
    val target = ids.indexOf(to)
    if (start < 0 || target < 0 || ids.toSet().size != ids.size) return ids
    if (ids.any { it.isBlank() || it.length > 256 || ':' in it || it == "todo" }) return ids
    return ids.toMutableList().apply { add(target, removeAt(start)) }
}

internal fun RoutineData.reorder(move: RowOrder): RoutineData {
    val order = move.movedIds()
    if (order === move.ids) return this
    val visible = move.ids.toHashSet()

    fun <T> project(rows: List<T>, id: (T) -> String): List<T>? {
        val byId = rows.associateBy(id)
        // The visible subsequence must still match the one captured when the drag began.
        if (byId.size != rows.size || byId.keys.filter { it in visible } != move.ids) return null
        val next = order.iterator()
        return rows.map { if (id(it) in visible) byId.getValue(next.next()) else it }
    }

    return if (move.tasks) copy(todos = project(todos, Todo::id) ?: return this)
    else copy(routines = project(routines, Routine::id) ?: return this)
}
