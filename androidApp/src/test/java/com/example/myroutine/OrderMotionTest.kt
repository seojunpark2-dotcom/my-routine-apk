package com.example.myroutine

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderMotionTest {
    private val slots = (0..4).map { i ->
        Rect(Offset(i % 2 * 110f, i / 2 * 60f), androidx.compose.ui.geometry.Size(100f, 50f))
    }

    @Test fun completingAndUndoingPreservesTheManualOrderWithinEachGroup() {
        val manual = listOf("c", "a", "d", "b")
        val checked = mutableSetOf("a", "b")
        val before = manual.homeOrder(true, checked::contains)
        assertEquals(listOf("c", "d", "a", "b"), before)
        checked.add("c")
        assertEquals(listOf("d", "c", "a", "b"), manual.homeOrder(true, checked::contains))
        assertEquals(manual, manual.homeOrder(false, checked::contains))
        checked.remove("c")
        assertEquals(before, manual.homeOrder(true, checked::contains))
        assertEquals(listOf("c", "a", "d", "b"), manual)
    }

    @Test fun reversingDuringASlideStartsAtThePositionCurrentlyOnScreen() {
        val first = Offset(10f, 20f)
        val last = Offset(110f, 220f)
        assertEquals(Offset(-100f, -200f), slideStart(first, last, Offset.Zero))
        assertEquals(Offset(30f, 60f), slideStart(last, first, Offset(-70f, -140f)))
    }

    @Test fun completionAcceleratesAndSlowsDownSymmetrically() {
        assertEquals(250, completionSlideMillis)
        assertEquals(.5f, completionEasing.transform(.5f), .02f)
        assertEquals(.13f, completionEasing.transform(.25f), .03f)
        assertEquals(.87f, completionEasing.transform(.75f), .03f)
    }

    @Test fun routineOverflowCanStartADragInEitherColumn() {
        assertEquals(0, orderSource(slots, Offset(80f, 20f), tasks = false, moreWidth = 40f))
        assertEquals(1, orderSource(slots, Offset(190f, 20f), tasks = false, moreWidth = 40f))
        assertEquals(-1, orderSource(slots, Offset(105f, 20f), tasks = false, moreWidth = 40f))
    }

    @Test fun taskOverflowRemainsReservedForDetailsAndTitlesStillDrag() {
        assertEquals(-1, orderSource(slots, Offset(80f, 20f), tasks = true, moreWidth = 40f))
        for (tasks in listOf(true, false)) {
            assertEquals(0, orderSource(slots, Offset(30f, 20f), tasks, 40f))
        }
    }

    @Test fun aHoldThatBeganBetweenSlotsCannotPickTheNextOccupant() {
        for (tasks in listOf(false, true)) {
            assertEquals(-1, orderSource(slots, Offset(30f, 20f), tasks, 40f, slidingAtDown = true))
            assertEquals(0, orderSource(slots, Offset(30f, 20f), tasks, 40f, slidingAtDown = false))
        }
    }

    @Test fun gridHasNoBlankTargetAndRespectsCompletionBoundary() {
        assertEquals(1, orderTarget(slots, 0..4, Offset(152f, 25f)))
        assertEquals(4, orderTarget(slots, 0..4, Offset(154f, 144f)))
        assertEquals(2, orderTarget(slots, 0..2, Offset(59f, 149f)))
        assertEquals(3, orderTarget(slots, 3..4, Offset(50f, 0f)))
    }

    @Test fun completedLastOnlyAllowsMovesInsideTheOriginalPartition() {
        assertEquals(0..1, orderRange(5, 2, 1))
        assertEquals(2..4, orderRange(5, 2, 2))
        assertEquals(0..4, orderRange(5, 0, 3))
        assertEquals(0..4, orderRange(5, 5, 0))
    }

    @Test fun onlyDisplacedNeighborsFillTheGap() {
        assertEquals(listOf(0,3,1,2,4), (0..4).map { projectedSlot(it, 1, 3) })
        assertEquals(listOf(1,2,3,4,0), (0..4).map { projectedSlot(it, 4, 0) })
        assertEquals(listOf(0,1,2), (0..2).map { projectedSlot(it, 0, 0) })
    }

    @Test fun tallerLeftTileInOneRowCanMoveOverTheShorterTile() {
        val cells = listOf(Rect(0f, 0f, 100f, 80f), Rect(110f, 0f, 210f, 50f))
        val drag = RowDrag(cells, 0..1, 0, cells[0].center, grid = true)
        assertEquals(Offset.Zero, drag.translation())
        drag.delta = Offset(130f, 18f)
        assertEquals(Offset(110f, 0f), drag.translation())
        assertEquals(1, drag.target)
    }

    @Test fun cancellingOverAnotherSlotDoesNotCommitAndReleaseCommitsOnlyOnce() {
        val ids = listOf("first", "second")
        val commits = mutableListOf<RowOrder>()
        for (cancelled in listOf(true, false)) {
            val drag = RowDrag(slots.take(2), 0..1, 0, slots[0].center, grid = true)
            val gesture = OrderGesture({ drag.delta += it }) {
                commits.add(RowOrder(true, ids, ids[drag.from], ids[drag.target]))
            }
            gesture.accept(Offset(110f, 0f), pressed = true, cancelled = false)
            assertEquals(1, drag.target)
            assertEquals(0, commits.size)
            gesture.accept(Offset.Zero, pressed = false, cancelled = cancelled)
            gesture.accept(Offset.Zero, pressed = false, cancelled = false)
            assertEquals(if (cancelled) 0 else 1, commits.size)
        }
        assertEquals(RowOrder(true, ids, "first", "second"), commits.single())
    }
}
