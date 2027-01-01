package com.example.myroutine

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs

// Keep the lifted card outside LazyColumn so the original row can scroll out of composition.
private class TaskDrag(
    val date: LocalDate, val rows: List<Todo>, val from: Int,
    item: LazyListItemInfo, private val list: LazyListState, range: IntRange,
) {
    private val startIndex = item.index - from
    private val first = startIndex + range.first
    private val last = startIndex + range.last
    private val initial = item.offset + item.size / 2f
    private val half = item.size / 2f
    var dy by mutableFloatStateOf(0f)
    val distance = item.size + list.layoutInfo.mainAxisItemSpacing
    val target by derivedStateOf {
        val nearest = list.layoutInfo.visibleItemsInfo.minByOrNull {
            abs(it.offset + it.size / 2f - initial - dy)
        }
        ((nearest?.index ?: item.index) - startIndex).coerceIn(range)
    }

    fun top(): Float {
        val info = list.layoutInfo
        val start = info.visibleItemsInfo.find { it.index == first }?.offset ?: info.viewportStartOffset
        val end = info.visibleItemsInfo.find { it.index == last }?.let { it.offset + it.size } ?: info.viewportEndOffset
        return (initial + dy - half).coerceIn(start.toFloat(), maxOf(start.toFloat(), end - 2 * half)) +
            info.beforeContentPadding
    }

    fun scrollSpeed(edge: Float): Float {
        if (abs(dy) < edge / 6) return 0f
        val info = list.layoutInfo
        val visible = info.visibleItemsInfo
        if (visible.isEmpty()) return 0f
        val center = initial + dy
        val above = center - info.viewportStartOffset - edge
        val below = center - info.viewportEndOffset + edge
        return when {
            above < 0 && visible.first().index >= first -> above.coerceAtLeast(-edge)
            below > 0 && visible.last().index <= last -> below.coerceAtMost(edge)
            else -> 0f
        }
    }
}

@Composable
internal fun LazyTaskList(
    groups: Map<LocalDate, List<Todo>>, data: RoutineData, reorder: (RowOrder) -> Unit,
    header: LazyListScope.() -> Unit, dayHeader: @Composable (LocalDate) -> Unit,
    card: @Composable (LocalDate, Todo) -> Unit,
) {
    val list = rememberLazyListState()
    val haptic = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    var drag by remember { mutableStateOf<TaskDrag?>(null) }
    fun move(rows: List<Todo>, range: IntRange, from: Int, to: Int): Boolean {
        if (from == to || to !in range) return false
        reorder(RowOrder(true, rows.slice(range).map { it.id }, rows[from].id, rows[to].id))
        return true
    }
    LaunchedEffect(drag) {
        val active = drag ?: return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (drag === active) {
            val now = withFrameNanos { it }
            val speed = active.scrollSpeed(edge)
            if (speed != 0f) list.scrollBy(speed * 12 * ((now - previous) / 1e9f).coerceAtMost(.05f))
            previous = now
        }
    }
    val gestures = Modifier.pointerInput(data, groups) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val inset = 16.dp.toPx()
            if (down.position.x !in inset..(size.width - inset)) return@awaitEachGesture
            val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            val info = list.layoutInfo
            val y = hold.position.y - info.beforeContentPadding
            val item = info.visibleItemsInfo.find { y >= it.offset && y < it.offset + it.size }
                ?: return@awaitEachGesture
            val (date, rows) = groups.entries.find { group -> group.value.any { it.key == item.key } }
                ?: return@awaitEachGesture
            val from = rows.indexOfFirst { it.key == item.key }
            val range = orderRange(rows.size, rows.count { it.key !in data.checks }, from)
            val active = TaskDrag(date, rows, from, item, list, range)
            if (range.first != range.last) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                drag = active
            }
            try {
                trackOrder(hold.id, { active.dy += it.y }) { move(rows, range, from, active.target) }
            } finally {
                drag = null
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize().then(gestures), state = list,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            header()
            groups.forEach { (date, rows) ->
                item(key = "date:$date") { dayHeader(date) }
                val split = rows.count { it.key !in data.checks }
                itemsIndexed(rows, key = { _, todo -> todo.key }) { index, todo ->
                    val range = orderRange(rows.size, split, index)
                    val active = drag?.takeIf { it.date == date }
                    val motion = if (active == null) Modifier else {
                        val next = projectedSlot(index, active.from, active.target)
                        val shift = animateFloatAsState((next - index) * active.distance.toFloat(),
                            tween(145), label = "task order")
                        Modifier.graphicsLayer {
                            if (active.from == index) alpha = 0f else translationY = shift.value
                        }
                    }
                    Box(motion.semantics {
                        customActions = buildList {
                            if (index > range.first) add(CustomAccessibilityAction("앞으로 이동") { move(rows, range, index, index - 1) })
                            if (index < range.last) add(CustomAccessibilityAction("뒤로 이동") { move(rows, range, index, index + 1) })
                        }
                    }) { card(date, todo) }
                }
            }
        }
        drag?.let { active ->
            Box(Modifier.padding(horizontal = 16.dp).clearAndSetSemantics {}.graphicsLayer {
                translationY = active.top()
                shadowElevation = 8.dp.toPx()
                shape = RoundedCornerShape(24.dp)
            }) { card(active.date, active.rows[active.from]) }
        }
    }
}
