package com.example.myroutine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex

@Composable
internal fun Organize(
    tagsMode: Boolean,
    tags: List<String>,
    rows: List<Routine>,
    onDismiss: () -> Unit,
    cancelWidget: (() -> Unit)?,
    onSave: (List<String>, List<Routine>, List<Routine>) -> Unit,
) {
    val originalRows = remember { rows.toList() }
    val originalTags = remember { (tags + rows.map { it.tag }).filter { it.isNotBlank() }.distinct() }
    val orderedTags = remember { originalTags.toMutableStateList() }
    val routines = remember { rows.toMutableStateList() }
    val order = if (tagsMode) orderedTags.toList() else routines.map { it.id }
    val changed = orderedTags.toList() != originalTags || routines.toList() != originalRows
    var editing by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var leaving by remember { mutableStateOf(false) }
    val back = { if (changed) leaving = true else onDismiss() }
    val save = { onSave(orderedTags.toList(), originalRows, routines.toList()) }
    val state = rememberLazyListState()
    var dragging by remember { mutableStateOf<String?>(null) }
    var pointer by remember { mutableFloatStateOf(0f) }
    var anchor by remember { mutableFloatStateOf(0f) }
    val edge = with(LocalDensity.current) { 44.dp.toPx() }
    val maxScroll = with(LocalDensity.current) { 10.dp.toPx() }

    fun indexOf(key: String) = if (tagsMode) orderedTags.indexOf(key) else routines.indexOfFirst { it.id == key }
    fun move(from: Int, to: Int): Boolean {
        if (from == to || from !in order.indices || to !in order.indices) return false
        if (from == state.firstVisibleItemIndex || to == state.firstVisibleItemIndex) {
            state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
        }
        if (tagsMode) orderedTags.add(to, orderedTags.removeAt(from))
        else routines.add(to, routines.removeAt(from))
        return true
    }
    fun retag(old: String, replacement: String) {
        val index = orderedTags.indexOf(old)
        if (index == -1) return
        if (replacement.isEmpty()) orderedTags.removeAt(index) else orderedTags[index] = replacement
        for (i in routines.indices) {
            val routine = routines[i]
            if (routine.tag == old) routines[i] = routine.copy(tag = replacement)
        }
    }
    fun moveUnderPointer() {
        val key = dragging ?: return
        val visible = state.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == key } ?: return
        val center = pointer - anchor + current.size / 2f
        val target = visible.firstOrNull { it.index in order.indices && center >= it.offset && center < it.offset + it.size }
        if (target != null) move(indexOf(key), target.index)
    }
    LaunchedEffect(dragging) {
        while (dragging != null) {
            withFrameNanos { }
            val bottom = state.layoutInfo.viewportEndOffset
            val delta = when {
                pointer < edge -> (pointer - edge) / edge
                pointer > bottom - edge -> (pointer - bottom + edge) / edge
                else -> 0f
            }
            if (delta != 0f) state.scrollBy(maxScroll * delta.coerceIn(-1f, 1f))
            moveUnderPointer()
        }
    }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(paper).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Box(Modifier.fillMaxWidth().background(card).heightIn(min = 54.dp), contentAlignment = Alignment.Center) {
                IconButton(back, Modifier.align(Alignment.CenterStart).padding(start = 4.dp).semantics { contentDescription = "뒤로" }) {
                    Text("←", color = ink, fontSize = 24.sp)
                }
                Text(if (tagsMode) "태그 관리" else "루틴 정렬", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                if (changed) TextButton(save, Modifier.align(Alignment.CenterEnd).padding(end = 8.dp)) { Text("완료", color = accent) }
            }
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp)
                    .pointerInput(order.size) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { touch ->
                                val hit = state.layoutInfo.visibleItemsInfo.firstOrNull {
                                    it.index in order.indices && touch.y >= it.offset && touch.y < it.offset + it.size
                                }
                                if (hit != null) {
                                    pointer = touch.y
                                    anchor = touch.y - hit.offset
                                    dragging = hit.key as String
                                }
                            },
                            onDragCancel = { dragging = null },
                            onDragEnd = { dragging = null },
                            onDrag = { change, _ ->
                                if (dragging != null) {
                                    change.consume()
                                    pointer = change.position.y
                                }
                            }
                        )
                    },
                state = state,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(order, key = { _, key -> key }) { index, key ->
                    val held = dragging == key
                    val label = if (tagsMode) key else routines[index].title
                    val count = if (tagsMode) routines.count { it.tag == key }.toString() else ""
                    val color = if (tagsMode) routines.firstOrNull { it.tag == key }?.tint ?: accent else routines[index].tint
                    val modifier = if (held) Modifier.zIndex(1f).graphicsLayer {
                        val item = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
                        translationY = if (item == null) 0f else pointer - anchor - item.offset
                        scaleX = 1.02f
                        scaleY = 1.04f
                    } else Modifier.animateItem()
                    OrganizeRow(label, count, color, modifier.semantics {
                        customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction("위로 이동") { move(index, index - 1) })
                            if (index < order.lastIndex) add(CustomAccessibilityAction("아래로 이동") { move(index, index + 1) })
                        }
                    }) { editing = key }
                }
                if (tagsMode) item {
                    Text("＋ 태그 추가", Modifier.fillMaxWidth().clip(CircleShape).background(card)
                        .clickable(role = Role.Button) { editing = "" }.padding(horizontal = 16.dp, vertical = 13.dp),
                        color = muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
                        Text(if (order.isEmpty() && !tagsMode) "순서를 바꿀 루틴이 없어요."
                            else "💡 ${if (tagsMode) "태그" else "루틴"}를 길게 눌러 순서를 바꿔 보세요.",
                            color = muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
    editing?.let { key ->
        val adding = key.isEmpty()
        val index = indexOf(key)
        var name by remember(key) { mutableStateOf(key) }
        val trimmed = name.trim()
        val duplicate = orderedTags.any { it != key && it.trim().equals(trimmed, ignoreCase = true) }
        val valid = trimmed.isNotEmpty() && !duplicate
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (!tagsMode) routines[index].title else if (adding) "태그 추가" else "태그 수정") },
            text = {
                Column {
                    if (tagsMode) OutlinedTextField(
                        name, { if (it.length <= maxOf(100, key.length)) name = it }, singleLine = true,
                        label = { Text("태그 이름") }, isError = duplicate,
                        supportingText = { if (duplicate) Text("이미 있는 태그예요.") }
                    )
                    if (!adding) {
                        Row {
                            TextButton({ move(index, index - 1); editing = null }, enabled = name == key && index > 0) { Text("↑ 위로 이동") }
                            TextButton({ move(index, index + 1); editing = null }, enabled = name == key && index < order.lastIndex) { Text("↓ 아래로 이동") }
                        }
                        if (tagsMode) TextButton({ deleting = key; editing = null }) { Text("태그 삭제", color = accent) }
                    }
                }
            },
            confirmButton = {
                if (tagsMode) TextButton({
                    if (adding) orderedTags.add(trimmed) else retag(key, trimmed)
                    editing = null
                }, enabled = valid) { Text("확인") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("취소") } }
        )
    }
    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("‘${name}’ 태그를 삭제할까요?") },
            text = { Text("이 태그를 쓰는 루틴은 태그 없이 그대로 남아요.") },
            confirmButton = { TextButton({ retag(name, ""); deleting = null }) { Text("삭제", color = accent) } },
            dismissButton = { TextButton({ deleting = null }) { Text("취소") } }
        )
    }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("변경 사항을 저장할까요?") },
        confirmButton = { TextButton(save) { Text("저장") } },
        dismissButton = { TextButton(onDismiss) { Text("저장 안 함") } }
    )
    ReturnFromWidget(cancelWidget, changed || editing != null, onDismiss)
}

@Composable
private fun OrganizeRow(label: String, count: String, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val handle = muted
    Row(modifier.fillMaxWidth().clip(CircleShape).background(card).clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(12.dp, 18.dp)) {
            for (x in listOf(.25f, .75f)) for (y in listOf(.2f, .5f, .8f)) {
                drawCircle(handle, 1.35.dp.toPx(), Offset(size.width * x, size.height * y))
            }
        }
        Spacer(Modifier.width(12.dp))
        Row(Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f, fill = false), color = ink, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
            if (count.isNotEmpty()) Text(count, Modifier.padding(start = 6.dp), color = muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Canvas(Modifier.size(10.dp, 15.dp)) {
            val tip = Offset(size.width * .85f, center.y)
            drawLine(color, Offset(1f, 1f), tip, 2.dp.toPx(), StrokeCap.Round)
            drawLine(color, tip, Offset(1f, size.height - 1f), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}
