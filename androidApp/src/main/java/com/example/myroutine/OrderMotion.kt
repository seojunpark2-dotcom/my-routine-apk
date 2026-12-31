package com.example.myroutine

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect

internal const val completionSlideMillis = 250
internal val completionEasing = CubicBezierEasing(.42f, 0f, .58f, 1f)

// Only change the presentation. Unchecking restores the user's manual order.
internal fun <T> List<T>.homeOrder(completedLast: Boolean, done: (T) -> Boolean) =
    if (completedLast) sortedBy { done(it) } else this

internal fun slideStart(previous: Offset, next: Offset, inFlight: Offset): Offset =
    previous + inFlight - next

internal class OrderGesture(private val dragBy: (Offset) -> Unit, private val drop: () -> Unit) {
    private var finished = false

    fun accept(delta: Offset, pressed: Boolean, cancelled: Boolean): Boolean {
        if (finished) return false
        finished = cancelled || !pressed
        if (!cancelled) {
            dragBy(delta)
            if (!pressed) drop()
        }
        return !finished
    }
}

internal fun orderSource(
    slots: List<Rect>, down: Offset, tasks: Boolean, moreWidth: Float, slidingAtDown: Boolean = false,
): Int = if (slidingAtDown) -1 else slots.indexOfFirst { down in it && (!tasks || down.x <= it.right - moreWidth) }

internal fun orderRange(size: Int, split: Int, from: Int) =
    if (from < split) 0 until split else split until size

// Pick a row first so an empty last cell still points to the last item in that row.
internal fun orderTarget(slots: List<Rect>, range: IntRange, center: Offset): Int {
    val row = range.minBy { kotlin.math.abs(slots[it].center.y - center.y) }
    return range.filter { slots[it].top == slots[row].top }
        .minBy { kotlin.math.abs(slots[it].center.x - center.x) }
}

internal fun projectedSlot(index: Int, from: Int, to: Int) = when {
    index == from -> to
    index in (from + 1)..to -> index - 1
    index in to until from -> index + 1
    else -> index
}
