package com.example.myroutine

import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex

// Intercept the up event before the child checkbox, even if the finger did not move.
internal suspend fun AwaitPointerEventScope.trackOrder(
    pointer: PointerId, dragBy: (Offset) -> Unit, drop: () -> Unit,
) {
    val gesture = OrderGesture(dragBy, drop)
    do {
        val change = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
        val cancelled = change == null || change.id != pointer || change.isConsumed
        val delta = change?.positionChange() ?: Offset.Zero
        if (!cancelled) change?.consume()
    } while (gesture.accept(delta, change?.pressed == true, cancelled))
}

internal class RowDrag(
    val slots: List<Rect>, val range: IntRange, val from: Int, val down: Offset, val grid: Boolean,
) {
    var delta by mutableStateOf(Offset.Zero)
    val target by derivedStateOf { orderTarget(slots, range, slots[from].center + delta) }
    val bottom = range.maxOf { slots[it].bottom }
    private val left = range.minOf { slots[it].center.x } - slots[from].center.x
    private val right = range.maxOf { slots[it].center.x } - slots[from].center.x

    fun translation(): Offset {
        val x = if (grid) delta.x.coerceIn(left, right) else 0f
        // A two-line tile can be taller than its right neighbor on the last row.
        val maxY = if (grid) slots[range.last].top - slots[from].top else bottom - slots[from].bottom
        val y = delta.y.coerceIn(slots[range.first].top - slots[from].top, maxY)
        return Offset(x, y)
    }

    fun shift(index: Int, gap: Float): Offset {
        val next = projectedSlot(index, from, target)
        if (index == from || index == next) return Offset.Zero
        if (grid) return slots[next].topLeft - slots[index].topLeft
        return Offset(0f, (next - index) * (slots[from].height + gap))
    }
}

// A section occupies one lazy item. Its measured slots stay put while only the visual layers move.
@Composable
internal fun <T> OrderSection(
    items: List<T>, id: (T) -> String, tasks: Boolean, data: RoutineData,
    scroll: LazyListState, onMove: (RowOrder) -> Unit, split: Int = items.size,
    tiles: Boolean = false, columns: Int = 1,
    content: @Composable (Int, T) -> Unit,
) {
    if (items.isEmpty()) return
    val ids = items.map(id)
    val bounds = remember(ids, columns, tiles) { arrayOfNulls<LayoutCoordinates>(ids.size) }
    var host by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var drag by remember { mutableStateOf<RowDrag?>(null) }
    val haptic = LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gap = with(density) { (if (tiles) 8.dp else 0.dp).toPx() }
    val edge = with(density) { 52.dp.toPx() }

    fun move(from: Int, to: Int): Boolean {
        val range = orderRange(ids.size, split, from)
        if (from == to || to !in range) return false
        onMove(RowOrder(tasks, ids.slice(range), ids[from], ids[to]))
        return true
    }

    LaunchedEffect(drag) {
        val active = drag ?: return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (drag === active) {
            val now = withFrameNanos { it }
            val dt = ((now - previous) / 1e9f).coerceAtMost(.05f)
            previous = now
            val parent = host?.takeIf { it.isAttached } ?: break
            if (active.delta.getDistance() < edge / 6) continue
            val window = parent.boundsInWindow()
            val top = parent.positionInWindow().y
            val y = top + active.down.y + active.delta.y
            val above = (window.top - top - active.slots[active.range.first].top).coerceAtLeast(0f)
            val below = (top + active.bottom - window.bottom).coerceAtLeast(0f)
            val speed = when {
                y < window.top + edge -> (y - window.top - edge).coerceAtLeast(-edge)
                y > window.bottom - edge -> (y - window.bottom + edge).coerceAtMost(edge)
                else -> 0f
            }
            val step = (speed * 12 * dt).coerceIn(-above, below)
            if (step != 0f) active.delta += Offset(0f, scroll.scrollBy(step))
        }
    }

    val slides = remember { mutableIntStateOf(0) }
    val gestures = Modifier.pointerInput(data, ids, split, columns, tiles) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // The slot under the finger may belong to a different item when the hold timer ends.
            val slidingAtDown = slides.intValue > 0
            val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val parent = host?.takeIf { it.isAttached } ?: return@awaitEachGesture
            val slots = bounds.map { child ->
                if (child == null || !child.isAttached) return@awaitEachGesture
                Rect(parent.localPositionOf(child, Offset.Zero), child.size.toSize())
            }
            val from = orderSource(slots, down.position, tasks, 40.dp.toPx(), slidingAtDown)
            if (from < 0) {
                if (slidingAtDown) trackOrder(hold.id, {}, {})
                return@awaitEachGesture
            }
            val range = orderRange(ids.size, split, from)
            val active = RowDrag(slots, range, from, hold.position, columns > 1)
            if (range.first != range.last) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                drag = active
            }
            try {
                trackOrder(hold.id, { active.delta += it }) { move(from, active.target) }
            } finally {
                drag = null
            }
        }
    }

    // Keep the same parent and key when a card crosses a row boundary.
    Layout(modifier = Modifier.fillMaxWidth().onGloballyPositioned { host = it }.then(gestures), content = {
        items.indices.forEach { index ->
            key(ids[index]) {
                val active = drag
                val held = active?.from == index
                val range = orderRange(ids.size, split, index)
                val shift = key(active) {
                    animateOffsetAsState(active?.shift(index, gap) ?: Offset.Zero, tween(145), label = "order")
                }
                val shape = RoundedCornerShape(if (tiles) 14.dp else 10.dp)
                val placement = if (active == null) Modifier.slideOnReorder(slides) else Modifier
                Box(Modifier.zIndex(if (held) 1f else 0f).onGloballyPositioned { bounds[index] = it }
                    .semantics {
                        customActions = buildList {
                            if (index > range.first) add(CustomAccessibilityAction("앞으로 이동") { move(index, index - 1) })
                            if (index < range.last) add(CustomAccessibilityAction("뒤로 이동") { move(index, index + 1) })
                        }
                    }.then(placement)) {
                    Column(Modifier.fillMaxWidth().graphicsLayer {
                        val offset = if (held) active!!.translation() else shift.value
                        translationX = offset.x
                        translationY = offset.y
                        if (held) {
                            shadowElevation = 8.dp.toPx()
                            this.shape = shape
                        }
                    }.then(if (held) Modifier.background(card, shape) else Modifier)) {
                        content(index, items[index])
                    }
                }
            }
        }
    }) { cells, constraints ->
        val inset = if (tiles) 4.dp.roundToPx() else 0
        val spacing = if (columns == 2) 7.dp.roundToPx() else 0
        val available = (constraints.maxWidth - 2 * inset - spacing).coerceAtLeast(0)
        val width = available / columns
        val rows = cells.mapIndexed { index, cell ->
            val cellWidth = width + if (index % columns == 0) available % columns else 0
            cell.measure(constraints.copy(minWidth = cellWidth, maxWidth = cellWidth, minHeight = 0))
        }.chunked(columns)
        val heights = rows.map { row -> row.maxOf { it.height } + 2 * inset }
        layout(constraints.maxWidth, heights.sum().coerceIn(constraints.minHeight, constraints.maxHeight)) {
            var y = inset
            rows.forEachIndexed { index, row ->
                var x = inset
                row.forEach { cell ->
                    cell.placeRelative(x, y)
                    x += cell.width + spacing
                }
                y += heights[index]
            }
        }
    }
}
