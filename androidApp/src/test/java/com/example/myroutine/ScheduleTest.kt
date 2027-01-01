package com.example.myroutine

import java.time.LocalDate
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ScheduleTest {
    private val monthly = Routine("r", "읽기", 127, "monthly", "2023-01-01")
    private val yearly = monthly.copy(repeat = "yearly")
    private fun date(value: String) = LocalDate.parse(value)
    private fun data(row: Routine) = RoutineData(listOf(row), emptyList(), emptySet())

    @Test fun multipleDatesIncludeRealMonthEndsButNeverMoveAnAbsent31st() {
        val r = monthly.withSchedule(Schedule(dates = setOf(32, 15, 1)))
        assertEquals("매달 1, 15, 말일", r.scheduleLabel())
        assertEquals(r.scheduleLabel(), r.frequencyLabel())
        assertEquals("fixed", r.mode)
        for (day in listOf("2023-02-28", "2024-02-29", "2024-04-30", "2024-05-01", "2024-05-15")) {
            assertTrue(r.occursOn(date(day)))
            assertEquals("r:$day", r.completionKey(date(day)))
        }
        assertFalse(r.occursOn(date("2024-02-28")))
        assertFalse(r.occursOn(date("2022-12-31")))
        assertFalse(r.copy(status = "paused").occursOn(date("2024-05-01")))
        assertFalse(r.copy(end = "2024-04-30").occursOn(date("2024-05-01")))
        assertFalse(monthly.withSchedule(Schedule(dates = setOf(31))).occursOn(date("2024-04-30")))
    }

    @Test fun selectedMonthsHaveIndependentGoalsAndDeadlines() {
        val r = yearly.withSchedule(Schedule(months = setOf(5, 1)))
        assertEquals("매년 1, 5월", r.scheduleLabel())
        assertEquals("any", r.mode)
        assertTrue(r.occursOn(date("2027-01-31")))
        assertFalse(r.occursOn(date("2027-04-30")))
        assertEquals("r:2027-05-01", r.completionKey(date("2027-05-26")))
        assertEquals(5L, r.remainingDays(date("2027-05-26")))
        val exact = r.withSchedule(r.currentSchedule().copy(dates = setOf(8, 9)))
        assertTrue(exact.occursOn(date("2027-05-08")))
        assertFalse(exact.occursOn(date("2027-02-08")))
        assertEquals("r:2027-05-09", exact.completionKey(date("2027-05-09")))
    }

    @Test fun selectedWeeksUseOneKeyEachAndLastWeekEndsWithTheMonth() {
        val r = yearly.withSchedule(Schedule(months = setOf(1, 5), weeks = setOf(1, 5)))
        assertEquals("매년 1, 5월 첫번째, 마지막 주", r.scheduleLabel())
        assertEquals("any", r.mode)
        assertTrue(r.occursOn(date("2027-05-07")))
        assertFalse(r.occursOn(date("2027-05-08")))
        assertFalse(r.occursOn(date("2027-06-01")))
        assertEquals("r:2027-05-01", r.completionKey(date("2027-05-06")))
        assertEquals(1L, r.remainingDays(date("2027-05-06")))
        assertEquals("r:2027-05-25", r.completionKey(date("2027-05-31")))
        assertEquals(6L, r.remainingDays(date("2027-05-25")))
        val both = monthly.withSchedule(Schedule(weeks = setOf(4, 5)))
        assertEquals(0L, both.remainingDays(date("2027-05-24")))
        assertEquals("r:2027-05-25", both.completionKey(date("2027-05-26")))
        assertEquals("r:2027-02-22", both.completionKey(date("2027-02-28")))
    }

    @Test fun lastWeekdayCanBeItsFourthOrFifthOccurrence() {
        val r = yearly.withSchedule(Schedule(months = setOf(1, 5), weeks = setOf(1, 5), weekdays = 5))
        assertEquals("매년 1, 5월 첫번째, 마지막 월, 수요일", r.scheduleLabel())
        assertEquals("fixed", r.mode)
        for (day in listOf("2027-05-03", "2027-05-05", "2027-05-26", "2027-05-31")) {
            assertTrue(r.occursOn(date(day)))
            assertEquals("r:$day", r.completionKey(date(day)))
        }
        for (day in listOf("2027-05-04", "2027-05-19", "2027-05-24", "2027-06-02")) {
            assertFalse(r.occursOn(date(day)))
        }
    }

    @Test fun legacyPeriodsRetainTheirOriginalSemanticsAndWireFormat() {
        val old = yearly.copy(start = "2024-05-17", mode = "month", choice = 5)
        assertEquals(Schedule(months = setOf(5)), old.currentSchedule())
        assertEquals("r:2027-05-13", old.completionKey(date("2027-05-13")))
        assertEquals(Schedule(dates = setOf(1)), monthly.currentSchedule())
        val oldWeek = monthly.copy(mode = "week", choice = 5)
        assertEquals(Schedule(weeks = setOf(5)), oldWeek.currentSchedule())
        assertFalse(oldWeek.occursOn(date("2027-02-28")))
        assertTrue(oldWeek.occursOn(date("2027-03-29")))
        val encoded = encodeData(data(oldWeek))
        assertEquals(1, JSONObject(encoded).getInt("schema"))
        assertEquals(data(oldWeek), decodeData(encoded))
        val weekly = monthly.copy(repeat = "weekly").withSchedule(Schedule(weekdays = 5))
        assertNull(weekly.schedule)
        assertEquals(5, weekly.dayMask)
        assertEquals("매주 월, 수", weekly.scheduleLabel())
        assertEquals("매주", weekly.withSchedule(Schedule()).scheduleLabel())
        assertEquals("매일", weekly.copy(repeat = "daily").scheduleLabel())
    }

    @Test fun carryDefaultsOffAndOnlyEnabledRowsNeedTheNewFormat() {
        val legacy = encodeData(data(monthly))
        assertFalse(JSONObject(legacy).getJSONArray("items").getJSONObject(0).has("keepFrom"))
        assertEquals("", decodeData(legacy).routines.single().keepFrom)
        val enabled = monthly.copy(keepFrom = "2027-01-01")
        val mixed = RoutineData(listOf(enabled, yearly.copy(id = "y")), emptyList(), emptySet())
        val encoded = encodeData(mixed)
        assertEquals(4, JSONObject(encoded).getInt("schema"))
        assertEquals(mixed, decodeData(encoded))
        val prefs = memoryPreferences()
        prefs.edit().putRoutineData(mixed).apply()
        assertEquals(mixed, prefs.readRoutineData())
        prefs.edit().putRoutineData(data(enabled.copy(keepFrom = ""))).apply()
        assertEquals(data(monthly), prefs.readRoutineData())
    }

    @Test fun malformedCarryStartIsRejected() {
        val root = JSONObject(encodeData(data(monthly.copy(keepFrom = "2027-01-01"))))
        val item = root.getJSONArray("items").getJSONObject(0)
        item.put("keepFrom", "2027-02-29")
        assertThrows(java.time.format.DateTimeParseException::class.java) { decodeData(root.toString()) }
        item.put("keepFrom", true)
        assertThrows(IllegalArgumentException::class.java) { decodeData(root.toString()) }
    }

    @Test fun customScheduleSurvivesStorageImportAndDriveMergeWithIndependentNotes() {
        val old = monthly.copy(mode = "any")
        val custom = old.withSchedule(Schedule(weeks = setOf(1, 5), weekdays = 4))
        val local = data(custom)
        val prefs = memoryPreferences()
        prefs.edit().putRoutineData(local).putString("syncBase", encodeData(data(old))).apply()
        assertEquals(local, prefs.readRoutineData())
        assertEquals(local, local.addNew(decodeData(encodeData(local))))
        var remote = encodeData(data(old.copy(notes = mapOf("2027-05-01" to "메모"))))
        val drive = DriveStore({ request ->
            when {
                request.path.startsWith("drive/v2/files?") -> """{"items":[{"id":"file","etag":"etag"}]}"""
                request.method == "PUT" -> { remote = requireNotNull(request.body); "{}" }
                request.path == "drive/v3/files/file?alt=media" -> remote
                else -> error(request.path)
            }
        }, {})
        val expected = data(custom.copy(notes = mapOf("2027-05-01" to "메모")))
        assertEquals(expected, drive.sync(prefs, local, local, ConflictResolution.ASK))
        assertEquals(2, JSONObject(remote).getInt("schema"))
        assertEquals(expected, decodeData(remote))
        assertNull(custom.withSchedule(Schedule()).schedule)
    }

    @Test fun impossibleOrMalformedCustomSchedulesCannotEnterStorage() {
        for (bad in listOf(
            Schedule(months = setOf(1)), Schedule(dates = setOf(33)), Schedule(weeks = setOf(0)),
            Schedule(weeks = setOf(1), dates = setOf(5)), Schedule(weekdays = 1),
            Schedule(weeks = setOf(1), weekdays = 128)
        )) {
            assertFalse(monthly.withSchedule(bad).validRecurrence())
        }
        assertFalse(yearly.withSchedule(Schedule(months = setOf(2), dates = setOf(31))).validRecurrence())
        assertTrue(yearly.withSchedule(Schedule(months = setOf(2), dates = setOf(29))).validRecurrence())
        val encoded = encodeData(data(monthly.withSchedule(Schedule(dates = setOf(1, 15)))))
        for (bad in listOf("[1,1]", "[0]", "[1.5]", """["1"]""", "null")) {
            val root = JSONObject(encoded)
            root.getJSONArray("items").getJSONObject(0).getJSONObject("schedule")
                .put("dates", JSONObject("""{"v":$bad}""").get("v"))
            assertThrows(IllegalArgumentException::class.java) { decodeData(root.toString()) }
        }
        assertThrows(IllegalArgumentException::class.java) { decodeData(JSONObject(encoded).put("schema", 5).toString()) }
    }
}
