package com.example.myroutine

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.time.format.DateTimeParseException
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineDecodeTest {
    private val legacy = mutableMapOf(
        "items" to """[{"id":"r","title":"책 읽기","days":31}]""",
        "todos" to """[{"id":"t","title":"도서관","date":"2026-01-05"}]""",
        "checks" to """["r:2026-01-05","todo:t"]""",
    )

    // Exercise the actual SharedPreferences reader with stored strings, without an Android device.
    private val preferences = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader, arrayOf(SharedPreferences::class.java),
    ) { _, method, args ->
        check(method.name == "getString")
        legacy[args[0]] ?: args[1]
    } as SharedPreferences

    private fun transfer(
        items: String = "",
        todos: String = "",
        checks: String = "",
    ) = """{"schema":1,"items":[$items],"todos":[$todos],"checks":[$checks]}"""

    @Test fun legacyPreferencesRetainOlderDefaultsAndCompletions() {
        val loaded = preferences.readRoutineData()
        assertEquals(Routine("r", "책 읽기", 31, "weekly", "1970-01-01"), loaded.routines.single())
        assertEquals(Todo("t", "도서관", "2026-01-05"), loaded.todos.single())
        assertEquals(setOf("r:2026-01-05", "todo:t"), loaded.checks)
        assertEquals(loaded, decodeData(encodeData(loaded)))
    }

    @Test fun legacyDayLeftInWeekPickerCanOnlyBeRepairedLocally() {
        val old = row("monthly", "week", 20).replace("\"a\"", "\"r\"")
        legacy["items"] = "[$old]"
        val loaded = preferences.readRoutineData()
        val repaired = loaded.routines.single()
        assertEquals("date", repaired.mode)
        assertEquals(20, repaired.choice)
        assertEquals("paused", repaired.status)
        assertEquals("[$old]", legacy["items"])
        assertEquals(loaded, decodeData(encodeData(loaded)))
        assertThrows(IllegalArgumentException::class.java) { decodeData(transfer(old)) }
    }

    @Test fun phoneHarnessFileRoundTripsAndOnlyAddsOnce() {
        val data = decodeData(transfer(
            items = """{"id":"new","title":"연습","days":127,"repeat":"monthly","mode":"date",
                "choice":1,"status":"paused","tag":"외국어","start":"2026-02-01","end":"2026-05-31"}""",
            todos = """{"id":"2027-01-01","title":"반납","date":"2027-01-01"}""",
            checks = """"todo:2027-01-01"""",
        ))
        assertEquals("외국어", data.routines.single().tag)
        assertEquals("paused", data.routines.single().status)
        assertEquals("2027-01-01", data.todos.single().id)
        assertEquals(setOf("todo:2027-01-01"), data.checks)
        val merged = preferences.readRoutineData().addNew(data)
        assertEquals(2, merged.routines.size)
        assertEquals(2, merged.todos.size)
        assertEquals(merged, decodeData(encodeData(merged)).addNew(data))
    }

    @Test fun invalidTransfersNeverApplyPartialResults() {
        val old = preferences.readRoutineData()
        var current = old
        val row = """{"id":"r","title":"정리","days":127}"""
        val todo = """{"id":"t","title":"반납","date":"2027-01-01"}"""
        listOf(
            transfer(items = "$row,$row"),
            transfer(todos = "$todo,$todo"),
            transfer(items = row, checks = """"missing:2026-02-01""""),
            transfer(todos = todo, checks = """"todo:missing""""),
            transfer(items = row.replace("\"r\"", "\"2027-01-01\""), checks = """"2027-01-01""""),
            transfer(items = row, checks = """"r:2026-01-01","r:2026-01-01""""),
            transfer().replace("\"schema\":1", "\"schema\":1.5"),
            transfer(items = row.replace("127", "\"127\"")),
            transfer(todos = todo.dropLast(1) + ""","remind":"true"}"""),
            transfer() + "{}",
        ).forEach { input ->
            assertThrows(IllegalArgumentException::class.java) { current = old.addNew(decodeData(input)) }
        }
        assertThrows(DateTimeParseException::class.java) {
            current = old.addNew(decodeData(transfer(items = row, todos = todo.replace("2027-01-01", "2027-02-29"))))
        }
        assertThrows(JSONException::class.java) { current = old.addNew(decodeData("{")) }
        assertEquals(old, current)
    }

    @Test fun dailyNotesAndPartialCountsAreTypedAndPreserved() {
        val item = """{"id":"r","title":"연습","days":127,"repeat":"daily","goal":3,
            "notes":{"2026-02-01":"오후"},"counts":{"2026-02-01":2}}"""
        val decoded = decodeData(transfer(item))
        assertEquals(mapOf("2026-02-01" to 2), decoded.routines.single().counts)
        assertEquals(mapOf("2026-02-01" to "오후"), decoded.routines.single().notes)
        assertEquals(decoded, decodeData(encodeData(decoded)))
        assertThrows(IllegalArgumentException::class.java) {
            decodeData(transfer(item.replace(":2}", ":-2}")))
        }
        assertThrows(IllegalArgumentException::class.java) {
            decodeData(transfer(item.replace(":2}", ":2.5}")))
        }
    }

    private fun row(repeat: String, mode: String, choice: Int, days: Int = 127) =
        """{"id":"a","title":"읽기","days":$days,"repeat":"$repeat","start":"2026-12-31","mode":"$mode","choice":$choice}"""

    @Test fun invalidSchedulesAreRejectedAtTheFileBoundary() {
        listOf(
            row("weekly", "fixed", 0, 0),
            row("weekly", "fixed", 0, 128),
            row("weekly", "month", 1),
            row("daily", "week", 1),
            row("monthly", "week", 0),
            row("monthly", "week", 6),
            row("monthly", "week", 5).replace("\"choice\":5", "\"choice\":5.5"),
            row("monthly", "date", 0),
            row("monthly", "date", 32),
            row("monthly", "month", 2),
            row("yearly", "month", 0),
            row("yearly", "month", 13),
            row("yearly", "fixed", 13),
            row("yearly", "week", 1),
        ).forEach { json ->
            assertThrows(json, IllegalArgumentException::class.java) { decodeData(transfer(json)) }
        }
    }

    @Test fun validSchedulesAndLegacyFallbacksStillOccur() {
        val date = LocalDate.of(2026, 12, 31)
        listOf(
            row("daily", "fixed", 0),
            row("weekly", "fixed", 0, 8),
            row("weekly", "any", 0, 0),
            row("monthly", "fixed", 0),
            row("monthly", "any", 31),
            row("monthly", "week", 5),
            row("monthly", "date", 31),
            row("yearly", "fixed", 0),
            row("yearly", "any", 0),
            row("yearly", "month", 12),
        ).forEach { json ->
            val data = decodeData(transfer(json))
            assertTrue(json, data.routines.single().occursOn(date))
            assertEquals(data, decodeData(encodeData(data)))
        }
    }
}
