package com.example.myroutine

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.DayOfWeek.MONDAY
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

internal data class Routine(val id: String, val title: String, val dayMask: Int, val repeat: String = "daily", val start: String = LocalDate.now().toString(), val mode: String = "fixed", val choice: Int = 0, val color: Int = 0,
    val tag: String = "", val status: String = "active", val end: String = "", val memo: String = "",
    val time: String = "", val goal: Int = 1, val remind: Boolean = false, val quickNote: Boolean = false,
    val notes: Map<String,String> = emptyMap(), val counts: Map<String,Int> = emptyMap(),
) {
    fun occursOn(date: LocalDate): Boolean {
        val first = LocalDate.parse(start)
        if (date.isBefore(first) || status != "active" || (end.isNotEmpty() && date > LocalDate.parse(end))) return false
        return when (repeat) {
            "weekly" -> mode == "any" || dayMask and (1 shl (date.dayOfWeek.value - 1)) != 0
            "monthly" -> when (mode) { "any" -> true; "week" -> (date.dayOfMonth - 1) / 7 + 1 == choice; else -> date.dayOfMonth == (if (choice == 0) first.dayOfMonth else choice) }
            "yearly" -> mode == "any" || date.monthValue == (if (choice == 0) first.monthValue else choice)
            else -> true
        }
    }
}
internal data class Todo(
    val id: String,
    val title: String,
    val date: String,
    val memo: String = "",
    val time: String = "",
    val group: String = "",
    val dateAssigned: Boolean = false,
    val remind: Boolean = false,
) {
    val key get() = "todo:$id"

    fun effectiveDate(today: LocalDate, checked: Boolean): LocalDate {
        val scheduled = LocalDate.parse(date)
        return if (checked) scheduled else maxOf(scheduled, today)
    }
}


internal fun Routine.completionKey(date: LocalDate): String {
    val period = if (mode != "any") date else when (repeat) {
        "weekly" -> date.with(MONDAY)
        "monthly" -> date.withDayOfMonth(1)
        "yearly" -> date.withDayOfYear(1)
        else -> date
    }
    return "$id:$period"
}

internal fun Routine.remainingDays(date: LocalDate): Long {
    val end = when (repeat) {
        "weekly" -> date.with(MONDAY).plusDays(6)
        "monthly" -> date.withDayOfMonth(date.lengthOfMonth())
        else -> date.withDayOfYear(date.lengthOfYear())
    }
    return ChronoUnit.DAYS.between(date, end)
}

internal val Routine.tint: Color get() = Color(routineColors[color.coerceIn(routineColors.indices)])



internal data class RoutineData(
    val routines: List<Routine>, val todos: List<Todo>, val checks: Set<String>
) {
    fun addNew(other: RoutineData): RoutineData {
        val ids = routines.mapTo(mutableSetOf()) { it.id }
        val definitions = routines.mapTo(mutableSetOf()) { it.identity() }
        val added = other.routines.filter { ids.add(it.id) && definitions.add(it.identity()) }
        val taskIds = todos.mapTo(mutableSetOf()) { it.id }
        val tasks = todos.mapTo(mutableSetOf()) { it.copy(id="") }
        val appended = other.todos.filter { taskIds.add(it.id) && tasks.add(it.copy(id="")) }
        val addedIds = added.mapTo(hashSetOf()) { it.id }
        val addedKeys = appended.mapTo(hashSetOf()) { it.key }
        return RoutineData(routines + added, todos + appended, checks + other.checks.filter {
            it in addedKeys || it.substringBefore(':') in addedIds
        })
    }
}

private fun Routine.identity() = copy(id="", notes=emptyMap(), counts=emptyMap())

private fun Routine.json() = JSONObject().put("id",id).put("title",title).put("days",dayMask)
    .put("repeat",repeat).put("start",start).put("mode",mode).put("choice",choice).put("color",color)
    .put("tag",tag).put("status",status).put("end",end).put("memo",memo).put("time",time)
    .put("goal",goal).put("remind",remind).put("quickNote",quickNote)
    .put("notes",JSONObject(notes)).put("counts",JSONObject(counts))

private fun Todo.json() = JSONObject().put("id",id).put("title",title).put("date",date)
    .put("memo",memo).put("time",time).put("group",group).put("dateAssigned",dateAssigned).put("remind",remind)

internal fun encodeData(data: RoutineData): String = JSONObject().put("schema",1)
    .put("items",JSONArray(data.routines.map { it.json() }))
    .put("todos",JSONArray(data.todos.map { it.json() })).put("checks",JSONArray(data.checks)).toString()

private fun validDate(value: String): LocalDate =
    LocalDate.parse(value).also { require(it.year in 1..9999) }

// Older rows can omit fields. Supplied values must not be silently coerced or truncated by org.json.
private inline fun <reified T : Any> JSONObject.field(name: String, fallback: T? = null): T {
    if (!has(name) && fallback != null) return fallback
    return requireNotNull(get(name) as? T)
}

private inline fun <reified T : Any> JSONObject.byDate(name: String): Map<String, T> {
    if (!has(name)) return emptyMap()
    val values = getJSONObject(name)
    return values.keys().asSequence().associate { date ->
        validDate(date)
        date to values.field<T>(date)
    }
}

private fun JSONObject.id() = field<String>("id").also {
    require(it.isNotBlank() && ':' !in it && it != "todo" && it.length <= 256)
}
private fun JSONObject.title() = field<String>("title").also { require(it.isNotBlank()) }
private fun JSONObject.time() = field("time", "").also { if (it.isNotEmpty()) LocalTime.parse(it) }

private fun Routine.validRecurrence(): Boolean {
    if (dayMask !in 0..127) return false
    return when (repeat) {
        "daily" -> mode == "fixed" && choice == 0
        "weekly" -> choice == 0 && (mode == "any" || mode == "fixed" && dayMask != 0)
        // Version 1.3 used fixed/0 for the start day or month, and could retain a choice in any mode.
        "monthly" -> when (mode) {
            "fixed", "any" -> choice in 0..31
            "date" -> choice in 1..31
            "week" -> choice in 1..5
            else -> false
        }
        "yearly" -> when (mode) {
            "fixed", "any" -> choice in 0..12
            "month" -> choice in 1..12
            else -> false
        }
        else -> false
    }
}

private fun JSONObject.toRoutine(): Routine {
    val r = Routine(id(), title(), field("days"), field("repeat", "weekly"),
        field("start", "1970-01-01"), field("mode", "fixed"), field("choice", 0), field("color", 0),
        field("tag", ""), field("status", "active"), field("end", ""), field("memo", ""),
        time(), field("goal", 1), field("remind", false), field("quickNote", false),
        byDate("notes"), byDate("counts"))
    val start = validDate(r.start)
    if (r.end.isNotEmpty()) require(validDate(r.end) >= start)
    require(r.status in setOf("active","paused","ended") && r.goal in 1..9999 && r.validRecurrence())
    require(r.color in routineColors.indices && r.counts.values.all { it >= 0 })
    return r
}
private fun JSONObject.toTodo() = Todo(id(), title(), field<String>("date").also { validDate(it) },
    field("memo", ""), time(), field("group", ""), field("dateAssigned", false), field("remind", false))

internal fun decodeData(text: String): RoutineData {
    val input = JSONTokener(text)
    val root = JSONObject(input)
    require(input.nextClean() == '\u0000' && root.field<Int>("schema") == 1)
    val routines = root.getJSONArray("items").let { rows -> List(rows.length()) { rows.getJSONObject(it).toRoutine() } }
    val todos = root.getJSONArray("todos").let { rows -> List(rows.length()) { rows.getJSONObject(it).toTodo() } }
    val ids = routines.mapTo(hashSetOf()) { it.id }
    val keys = todos.mapTo(hashSetOf()) { it.key }
    require(ids.size == routines.size && keys.size == todos.size)
    val rows = root.getJSONArray("checks")
    val checks = mutableSetOf<String>()
    repeat(rows.length()) {
        val key = requireNotNull(rows.get(it) as? String)
        require(checks.add(key))
        if (key !in keys) {
            require(':' in key && key.substringBefore(':') in ids)
            validDate(key.substringAfter(':'))
        }
    }
    return RoutineData(routines,todos,checks)
}

internal fun Context.readRoutineData(): RoutineData = routinePreferences().readRoutineData()

internal fun SharedPreferences.readRoutineData(onLegacyRepair: ((String) -> Unit)? = null): RoutineData {
    val prefs = this
    val root = JSONObject().put("schema",1)
    listOf("items","todos","checks").forEach { name ->
        root.put(name, JSONArray(prefs.getString(name,"[]")))
    }
    // In 1.3 switching from a date to a week could retain a day number greater than 5.
    // Only repair old device records. Never normalize an invalid import or a Drive payload.
    val items = root.getJSONArray("items")
    var original: String? = null
    repeat(items.length()) { index ->
        val row = items.getJSONObject(index)
        if (!row.has("status") && row.optString("repeat") == "monthly" &&
            row.optString("mode") == "week" && row.optInt("choice") in 6..31) {
            if (original == null) original = root.toString()
            row.put("mode", "date").put("status", "paused")
        }
    }
    val decoded = decodeData(root.toString())
    original?.let { onLegacyRepair?.invoke(it) }
    return decoded
}

internal fun SharedPreferences.Editor.putRoutineData(data: RoutineData): SharedPreferences.Editor =
    this
        .putString("items",JSONArray(data.routines.map { it.json() }).toString())
        .putString("todos",JSONArray(data.todos.map { it.json() }).toString())
        .putString("checks",JSONArray(data.checks).toString())
