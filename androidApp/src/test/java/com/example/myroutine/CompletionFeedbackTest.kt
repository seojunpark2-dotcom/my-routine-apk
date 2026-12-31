package com.example.myroutine

import org.junit.Assert.*
import org.junit.Test

class CompletionFeedbackTest {
    @Test fun newRoutinesUseTheLeastUsedOfFiveCheckColors() {
        assertEquals(setOf(1,2,3,4,5), defaultColorChoices(emptyList()).toSet())
        assertEquals(listOf(3), defaultColorChoices(listOf(0,1,2,4,5,6,22)))
        assertEquals(listOf(1,4,5), defaultColorChoices(listOf(1,2,2,3,3,4,5)))
        assertEquals(listOf(0xFF2AB1E7,0xFF38A896,0xFFF7B600,0xFFEC8FB8,0xFF8E7BD5), routineColors.slice(1..5))
    }

    @Test fun undoDropsOnlyTheMatchingBurstAndNoOldCheckIsReplayed() {
        val effects = CompletionFeedback()
        val center = androidx.compose.ui.geometry.Offset(75f,224f)
        val color = androidx.compose.ui.graphics.Color.Blue
        assertTrue(effects.active.isEmpty())
        effects.record("a", center, color, true)
        effects.record("b", center, color, true)
        effects.record("a", center, color, false)
        assertEquals("b", effects.active.single().key)
        assertEquals(center, effects.active.single().origin)
        effects.record("b", center, color, true)
        assertEquals(1, effects.active.size)
        effects.record("b", center, color, false)
        assertTrue(effects.active.isEmpty())
    }

    @Test fun dueTodayMovesIntoTheDailySectionAndKeepsItsWidgetBadge() {
        val d = java.time.LocalDate.of(2026,12,31)
        val r = Routine("test","월간",127,repeat="monthly",mode="any",start="2026-12-01")
        assertEquals("D-1", r.homeDeadline(d.minusDays(1)))
        assertEquals("", r.homeDeadline(d))
        assertEquals("D-Day", r.deadline(d))
    }

    @Test fun paperPiecesStartTogetherSpreadOutAndFall() {
        val piece = PaperPiece(100f, -90f, 1f, 0f, 2f, false)
        assertEquals(0f, piece.x(0f), .001f)
        assertEquals(0f, piece.y(0f), .001f)
        assertTrue(piece.x(.25f) > 50f)
        assertTrue(piece.y(.25f) < 0f)
        assertTrue(piece.y(1f) > piece.y(.5f))
    }

    @Test fun latestCheckOwnsTheOriginAndShadeAndSkipsMissingAnchors() {
        val feedback = CompletionFeedback()
        val point = androidx.compose.ui.geometry.Offset(31f, 48f)
        val tint = androidx.compose.ui.graphics.Color(0xFF38A896)
        feedback.record("first", androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.graphics.Color.Red, true)
        feedback.record("first", point, tint, true)
        assertEquals(tint, feedback.active.single().tint)
        assertEquals(point, feedback.active.single().origin)
        feedback.record("second", androidx.compose.ui.geometry.Offset.Unspecified, tint, true)
        assertEquals("first", feedback.active.single().key)
    }
}
