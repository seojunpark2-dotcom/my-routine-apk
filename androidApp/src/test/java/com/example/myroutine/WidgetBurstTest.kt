package com.example.myroutine

import androidx.compose.ui.graphics.Color
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class WidgetBurstTest {
    private fun row(id: String, color: Int? = null, done: Boolean = false) =
        WidgetRow(id, id, done, color, "", if (done) 1 else 0, 1)

    @Test fun burstStaysAtOriginalCheckboxAndTakesTheRoutineColor() {
        val first = row("stretch", 5)
        val source = row("walk", 3)
        val other = row("read", 2)
        val burst = requireNotNull(widgetBurst(listOf(first, source, other),
            listOf(first, other, source.copy(checked = true)), source.key))
        assertEquals(1, burst.origin)
        assertEquals(Color(routineColors[3]), burst.colors.first())
        assertEquals(4, burst.colors.size)
        assertEquals(26, burst.pieces.size)
    }

    @Test fun rejectedDuplicateCannotReissueTheLastBurst() {
        val request = WidgetCheck("session", "2027-01-01", true, "todo:one", true)
        assertTrue(skipWidgetReplay(request, request, 101L, 100L))
        assertFalse(skipWidgetReplay(request, request, 100L, 100L))
        assertFalse(skipWidgetReplay(request, null, 101L, 100L))
        assertFalse(skipWidgetReplay(request, request.copy(checked = false), 101L, 100L))
        assertFalse(skipWidgetReplay(request, request.copy(epoch = "old"), 101L, 100L))
    }

    @Test fun completingInPlaceWorksForTasksAndForRoutinesWithSortingOff() {
        for (color in listOf(null, 2)) {
            val source = row("one", color)
            val done = source.copy(checked = true)
            val burst = requireNotNull(widgetBurst(listOf(source), listOf(done), source.key))
            assertEquals(0, burst.origin)
            assertEquals(Color(routineColors[color ?: 0]), burst.colors.first())
        }
    }

    @Test fun undoReplayAndRemovedTargetsNeverEmit() {
        val item = row("one")
        val done = item.copy(checked = true)
        assertNull(widgetBurst(listOf(done), listOf(item), item.key))
        assertNull(widgetBurst(listOf(done), listOf(done), item.key))
        assertNull(widgetBurst(listOf(item), listOf(item), item.key))
        assertNull(widgetBurst(listOf(item), emptyList(), item.key))
        assertNull(widgetBurst(emptyList(), listOf(done), item.key))
    }

    @Test fun launcherKeepsThePaperVisibleAndFadesOverTheAppDuration() {
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/anim/widget_paper.xml"))
        fun attr(tag: String, name: String) = xml.getElementsByTagName(tag).item(0)
            .attributes.getNamedItem("android:$name").nodeValue
        // Android's ScaleAnimation uses zero when either X scale is omitted.
        for (name in listOf("fromXScale", "toXScale")) assertEquals(1f, attr("scale", name).toFloat(), 0f)
        assertEquals(completionBurstMillis, attr("alpha", "duration").toInt())
        assertEquals(0f, attr("alpha", "toAlpha").toFloat(), 0f)
    }
}
