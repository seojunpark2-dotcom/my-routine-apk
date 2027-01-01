package com.example.myroutine

import java.time.LocalDate

internal class SyncConflict : Exception()
internal enum class ConflictResolution { ASK, LOCAL, REMOTE }

// Only IDs present on all three sides can show a change in relative order.
private fun mergedOrder(
    before: Set<String>, here: Set<String>, there: Set<String>, resolution: ConflictResolution
): List<String> {
    val shared = before intersect here intersect there
    val original = shared.toList()
    val local = here.filter { it in shared }
    val remote = there.filter { it in shared }
    val order = when {
        local == original -> remote
        remote == original || local == remote -> local
        resolution == ConflictResolution.LOCAL -> local
        resolution == ConflictResolution.REMOTE -> remote
        else -> throw SyncConflict()
    }
    // Preserve each gap between shared rows. Local additions come first in a tie.
    val additions = mutableMapOf<Int, MutableList<String>>()
    val seen = hashSetOf<String>()
    for (side in listOf(here, there)) {
        var slot = 0
        for (id in side) {
            if (id in shared) slot++
            else if (seen.add(id)) additions.getOrPut(slot) { mutableListOf() }.add(id)
        }
    }
    return buildList {
        order.forEachIndexed { slot, id ->
            addAll(additions[slot].orEmpty())
            add(id)
        }
        addAll(additions[order.size].orEmpty())
    }
}

internal fun <T : Any> mergeRows(
    base: List<T>, local: List<T>, remote: List<T>,
    resolution: ConflictResolution = ConflictResolution.ASK,
    localChanges: Set<String> = emptySet(), remoteChanges: Set<String> = emptySet(),
    ordered: Boolean = false,
    key: (T) -> String
): List<T> {
    fun index(items: List<T>) = items.associateBy(key).also { require(it.size == items.size) }
    val before = index(base)
    val here = index(local)
    val there = index(remote)
    val ids = when {
        ordered -> mergedOrder(before.keys, here.keys, there.keys, resolution)
        before.keys.toList() == here.keys.toList() -> there.keys + here.keys
        else -> here.keys + there.keys
    }
    return ids.mapNotNull { id ->
        when {
            here[id] == there[id] -> here[id]
            before[id] == here[id] && (id in there || id !in localChanges) -> there[id]
            before[id] == there[id] && (id in here || id !in remoteChanges) -> here[id]
            resolution == ConflictResolution.LOCAL -> here[id]
            resolution == ConflictResolution.REMOTE -> there[id]
            else -> throw SyncConflict()
        }
    }
}

internal fun mergeChecks(base: Set<String>, local: Set<String>, remote: Set<String>): Set<String> =
    (local intersect remote) + (local - base) + (remote - base)

// A flexible weekly/monthly/yearly routine can store a count by day but a check by period.
private data class Progress(val key: String, val completed: Boolean, val counts: Map<String, Int>, val completedOn: String?)

private fun progress(row: Routine?, checks: List<String>?): List<Progress> {
    if (row == null) return emptyList()
    val done = checks.orEmpty().toSet()
    val groups = row.counts.entries.groupBy { row.completionKey(LocalDate.parse(it.key)) }
    return (groups.keys + done).map { key ->
        Progress(key, key in done, groups[key].orEmpty().associate { it.key to it.value },
            row.completedOn[key.substringAfter(':')])
    }
}

internal fun mergeData(
    base: RoutineData?, local: RoutineData, remote: RoutineData, resolution: ConflictResolution
): RoutineData {
    val before = base?.checks.orEmpty()
    val existing = base?.routines.orEmpty().associateBy { it.id }
    val left = local.routines.associateBy { it.id }
    val right = remote.routines.associateBy { it.id }
    val previousChecks = before.groupBy { it.substringBefore(':') }
    val localChecks = local.checks.groupBy { it.substringBefore(':') }
    val remoteChecks = remote.checks.groupBy { it.substringBefore(':') }
    val checks = linkedSetOf<String>()
    fun changedChecks(data: RoutineData) = (data.checks - before) + (before - data.checks)
    fun changedTodos(data: RoutineData) = changedChecks(data).filter { it.startsWith("todo:") }
        .mapTo(hashSetOf()) { it.removePrefix("todo:") }
    fun changedRoutines(data: RoutineData): Set<String> {
        val ids = changedChecks(data).filterNot { it.startsWith("todo:") }
            .mapTo(hashSetOf()) { it.substringBefore(':') }
        for (item in data.routines) {
            val old = existing[item.id] ?: continue
            if (old.notes != item.notes || old.counts != item.counts || old.completedOn != item.completedOn) ids.add(item.id)
        }
        return ids
    }

    // A note or count from yesterday need not conflict with today's edit on another phone.
    fun metadata(rows: List<Routine>) = rows.map { it.copy(notes = emptyMap(), counts = emptyMap(), completedOn = emptyMap()) }
    fun <V> mergeDays(old: Map<String, V>, a: Map<String, V>, b: Map<String, V>) =
        mergeRows(old.entries.toList(), a.entries.toList(), b.entries.toList(), resolution) { it.key }
            .associate { it.key to it.value }
    val routines = mergeRows(metadata(base?.routines.orEmpty()), metadata(local.routines), metadata(remote.routines),
        resolution, changedRoutines(local), changedRoutines(remote), ordered = true) { it.id }.map { item ->
        val old = existing[item.id]
        val a = left[item.id]
        val b = right[item.id]
        if (a == null || b == null) {
            checks.addAll((if (a == null) remoteChecks else localChecks)[item.id].orEmpty())
            return@map requireNotNull(a ?: b)
        }
        val periods = mergeRows(progress(old, previousChecks[item.id]), progress(a, localChecks[item.id]),
            progress(b, remoteChecks[item.id]), resolution) { it.key }
        val counts = mutableMapOf<String, Int>()
        val completedOn = mutableMapOf<String, String>()
        periods.forEach {
            counts.putAll(it.counts)
            if (it.completed) {
                checks.add(it.key)
                if (it.completedOn != null) completedOn[it.key.substringAfter(':')] = it.completedOn
            }
        }
        item.copy(
            notes = mergeDays(old?.notes.orEmpty(), a.notes, b.notes),
            counts = counts,
            completedOn = completedOn
        )
    }

    val todos = mergeRows(base?.todos.orEmpty(), local.todos, remote.todos,
        resolution, changedTodos(local), changedTodos(remote), ordered = true) { it.id }
    val todoKeys = todos.mapTo(hashSetOf()) { it.key }
    val commonTodos = local.todos.map { it.key }.intersect(remote.todos.map { it.key }.toSet())
    // If a deletion loses to an edit, restore all checks belonging to the surviving item.
    val a = localChecks["todo"].orEmpty().toSet()
    val b = remoteChecks["todo"].orEmpty().toSet()
    val sharedChecks = mergeChecks(previousChecks["todo"].orEmpty().toSet(), a, b)
    (a + b).filterTo(checks) {
        it in todoKeys && (it !in commonTodos || it in sharedChecks)
    }
    return RoutineData(routines, todos, checks)
}
