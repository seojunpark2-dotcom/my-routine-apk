package com.example.myroutine

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.time.LocalDate
import java.time.LocalTime

internal data class Routine(val id: String, val title: String, val dayMask: Int, val repeat: String = "daily", val start: String = LocalDate.now().toString(), val mode: String = "fixed", val choice: Int = 0, val color: Int = 0,
    val tag: String = "", val status: String = "active", val end: String = "", val memo: String = "",
    val time: String = "", val goal: Int = 1, val remind: Boolean = false, val quickNote: Boolean = false,
    val notes: Map<String,String> = emptyMap(), val counts: Map<String,Int> = emptyMap(),
    val schedule: Schedule? = null,
    val interval: Interval = Interval(),
    val additional: List<RepeatRule> = emptyList(),
    // Period anchor to actual completion day. An absent entry uses the anchor.
    val completedOn: Map<String, String> = emptyMap(),
    // Earliest scheduled date eligible to carry forward. Empty disables carry.
    val keepFrom: String = "",
) {
    fun occursOn(date: LocalDate): Boolean {
        val first = LocalDate.parse(start)
        if (date.isBefore(first) || status != "active" || (end.isNotEmpty() && date > LocalDate.parse(end))) return false
        return rule().matches(first, date) || additional.any { it.matches(first, date) }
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

private fun Routine.identity() = copy(id="", notes=emptyMap(), counts=emptyMap(), completedOn=emptyMap())

internal fun RoutineData.withoutExpiredTodos(today: LocalDate): RoutineData {
    val expired = todos.asSequence().filter { it.key in checks && LocalDate.parse(it.date) < today }
        .map { it.key }.toSet()
    if (expired.isEmpty()) return this
    return copy(todos = todos.filterNot { it.key in expired }, checks = checks - expired)
}

internal fun RoutineData.setRoutineChecked(key: String, day: LocalDate, checked: Boolean): RoutineData {
    if ((key in checks) == checked) return this
    val id = key.substringBefore(':')
    val period = key.substringAfter(':')
    val row = routines.firstOrNull { it.id == id } ?: return this
    val dates = if (checked && period != day.toString()) row.completedOn + (period to day.toString())
        else row.completedOn - period
    val updated = row.copy(completedOn = dates, counts = if (checked) row.counts - period else row.counts)
    return copy(routines = routines.map { if (it === row) updated else it },
        checks = if (checked) checks + key else checks - key)
}

private fun RepeatRule.json() = JSONObject().put("days",dayMask)
    .put("repeat",repeat).put("mode",mode).put("choice",choice)
    .put("time",time).put("goal",goal).put("remind",remind)
    .apply {
        if (interval != Interval()) put("interval", JSONObject()
            .put("every", interval.every).put("rest", interval.rest).put("grouped", interval.grouped))
        schedule?.let { value ->
            put("schedule", JSONObject()
                .put("months", JSONArray(value.months.sorted()))
                .put("dates", JSONArray(value.dates.sorted()))
                .put("weeks", JSONArray(value.weeks.sorted()))
                .put("weekdays", value.weekdays))
        }
    }

private fun Routine.json() = rule().json().put("id",id).put("title",title)
    .put("start",start).put("color",color).put("tag",tag).put("status",status).put("end",end)
    .put("memo",memo).put("quickNote",quickNote).put("notes",JSONObject(notes)).put("counts",JSONObject(counts))
    .apply { if (additional.isNotEmpty()) put("additional", JSONArray(additional.map { it.json() })) }
    .apply { if (completedOn.isNotEmpty()) put("completedOn", JSONObject(completedOn)) }
    .apply { if (keepFrom.isNotEmpty()) put("keepFrom", keepFrom) }

private fun Todo.json() = JSONObject().put("id",id).put("title",title).put("date",date)
    .put("memo",memo).put("time",time).put("group",group).put("dateAssigned",dateAssigned).put("remind",remind)

// Older clients must not rewrite Drive records after silently discarding newer fields.
internal fun encodeData(data: RoutineData): String = JSONObject()
    .put("schema", when {
        data.routines.any { it.keepFrom.isNotEmpty() } -> 4
        data.routines.any { it.completedOn.isNotEmpty() } -> 3
        data.routines.any { it.schedule != null || it.interval != Interval() || it.additional.isNotEmpty() } -> 2
        else -> 1
    })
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

private fun JSONObject.readSchedule(): Schedule? {
    if (!has("schedule")) return null
    val row = field<JSONObject>("schedule")
    fun numbers(name: String): Set<Int> {
        val array = row.field<JSONArray>(name)
        val values = mutableSetOf<Int>()
        repeat(array.length()) { require(values.add(requireNotNull(array.get(it) as? Int))) }
        return values
    }
    return Schedule(numbers("months"), numbers("dates"), numbers("weeks"), row.field("weekdays"))
}

internal fun Routine.validRecurrence(): Boolean =
    additional.size <= MAX_ADDITIONAL_RULES && rule().valid() && additional.all { it.valid() }

private fun RepeatRule.valid(): Boolean {
    if (dayMask !in 0..127 || goal !in 1..9999 || interval.every !in 1..9999 || interval.rest !in 0..9999) return false
    if (interval.grouped && (mode != "any" || interval.every < 2 || interval.rest != 0 || schedule != null)) return false
    if (schedule != null) return schedule.validFor(repeat) && mode == schedule.mode && choice == 0
    return when (repeat) {
        "daily" -> choice == 0 && (mode == "fixed" || mode == "any" && interval.grouped)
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

private fun JSONObject.readRule(): RepeatRule {
    val interval = if (has("interval")) field<JSONObject>("interval").let {
        Interval(it.field("every"), it.field("rest"), it.field("grouped"))
    } else Interval()
    return RepeatRule(field("repeat", "weekly"), field("mode", "fixed"), field("choice", 0), field("days"),
        readSchedule(), interval, time(), field("remind", false), field("goal", 1))
}

private fun JSONObject.toRoutine(): Routine {
    val extra = if (has("additional")) field<JSONArray>("additional").let { array ->
        require(array.length() <= MAX_ADDITIONAL_RULES)
        List(array.length()) { index ->
            val row = requireNotNull(array.get(index) as? JSONObject)
            require(!row.has("additional"))
            row.readRule()
        }
    } else emptyList()
    val rule = readRule()
    val r = Routine(id(), title(), rule.dayMask, rule.repeat, field("start", "1970-01-01"),
        rule.mode, rule.choice, field("color", 0), field("tag", ""), field("status", "active"),
        field("end", ""), field("memo", ""), rule.time, rule.goal, rule.remind, field("quickNote", false),
        byDate("notes"), byDate("counts"), rule.schedule, rule.interval, extra, byDate("completedOn"),
        field("keepFrom", ""))
    if (r.keepFrom.isNotEmpty()) validDate(r.keepFrom)
    r.completedOn.values.forEach { validDate(it) }
    val start = validDate(r.start)
    if (r.end.isNotEmpty()) require(validDate(r.end) >= start)
    require(r.status in setOf("active","paused","ended") && r.validRecurrence())
    require(r.color in routineColors.indices && r.counts.values.all { it >= 0 })
    return r
}
private fun JSONObject.toTodo() = Todo(id(), title(), field<String>("date").also { validDate(it) },
    field("memo", ""), time(), field("group", ""), field("dateAssigned", false), field("remind", false))

internal fun decodeData(text: String): RoutineData {
    val input = JSONTokener(text)
    val root = JSONObject(input)
    require(input.nextClean() == '\u0000' && root.field<Int>("schema") in 1..4)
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
    for (routine in routines) {
        require(routine.completedOn.keys.all { "${routine.id}:$it" in checks })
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
