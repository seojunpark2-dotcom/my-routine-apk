package com.example.myroutine

private val routineUuid = Regex("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}", RegexOption.IGNORE_CASE)

internal data class ColorPreview(val changes: List<Routine>, val result: RoutineData)

internal fun RoutineData.previewColors(incoming: RoutineData): ColorPreview {
    // decodeData gives missing colors index 0. Only an explicit non-default color can replace it.
    val colors = incoming.routines.associate { it.id to it.color }
    val changes = mutableListOf<Routine>()
    val updated = routines.map { current ->
        val color = colors[current.id] ?: return@map current
        if (current.color != 0 || color !in 1..routineColors.lastIndex || !routineUuid.matches(current.id)) {
            return@map current
        }
        current.copy(color = color).also { changes.add(it) }
    }
    return ColorPreview(changes, if (changes.isEmpty()) this else copy(routines = updated))
}

internal fun applyImportIfCurrent(
    expected: RoutineData, current: RoutineData, previewEpoch: String, currentEpoch: String,
    accountMatches: Boolean, previewRevision: Long, currentRevision: Long,
    save: () -> Unit,
): Boolean {
    if (!accountMatches || previewEpoch != currentEpoch || previewRevision != currentRevision || expected != current) {
        return false
    }
    save()
    return true
}
