package com.example.myroutine

import android.Manifest
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun Routine.selectPeriod(period: String): Routine {
    if (period == repeat) return this
    val date = LocalDate.parse(start)
    return when (period) {
        "monthly" -> copy(repeat = period, mode = "date", choice = date.dayOfMonth)
        "yearly" -> copy(repeat = period, mode = "month", choice = date.monthValue)
        else -> copy(repeat = period, mode = "fixed", choice = 0)
    }
}

internal fun Routine.hasValidSchedule(): Boolean =
    (end.isEmpty() || end >= start) && (repeat != "weekly" || mode == "any" || dayMask != 0)

private val periods = linkedMapOf("daily" to "매일", "weekly" to "매주", "monthly" to "매월", "yearly" to "매년")

@Composable
private fun EditorHeader(draft: Routine, creating: Boolean, valid: Boolean, close: () -> Unit, save: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        val tint = ink
        IconButton(close) {
            Canvas(Modifier.size(22.dp).semantics { contentDescription = "뒤로" }) {
                val tip = Offset(size.width * .16f, center.y)
                val width = 1.8.dp.toPx()
                drawLine(tint, tip, Offset(size.width * .83f, center.y), width, StrokeCap.Round)
                drawLine(tint, tip, Offset(center.x, size.height * .17f), width, StrokeCap.Round)
                drawLine(tint, tip, Offset(center.x, size.height * .83f), width, StrokeCap.Round)
            }
        }
        Spacer(Modifier.weight(1f))
        Button(save, enabled = valid, colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = card),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            Text(if (creating) "루틴 추가" else "루틴 수정", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
    Text(
        "${periods[draft.repeat].orEmpty()} ${draft.title.ifBlank { "새 루틴" }}",
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
        color = Color(routineColors[draft.color.coerceIn(routineColors.indices)]),
        fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun EditorSection(title: String) {
    Text(title, Modifier.padding(top = 22.dp, bottom = 12.dp), color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun EditorSwitch(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f).clickable { change(!checked) }.padding(vertical = 10.dp), color = ink, fontSize = 15.sp)
        Switch(checked, change, modifier = Modifier.semantics { contentDescription = label }, colors = SwitchDefaults.colors(
            checkedTrackColor = accent, checkedThumbColor = card, uncheckedTrackColor = card,
            uncheckedThumbColor = muted, uncheckedBorderColor = muted
        ), thumbContent = {
            Text(if (checked) "✓" else "×", color = if (checked) accent else card, fontSize = 14.sp, lineHeight = 16.sp)
        })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorColors(index: Int, select: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val color = Color(routineColors[index.coerceIn(routineColors.indices)])
    val shine = Color.White.copy(alpha = .55f)
    Box(Modifier.size(44.dp).clip(CircleShape).background(color).border(4.dp, line, CircleShape)
        .background(Brush.linearGradient(0f to shine, .32f to shine, .33f to shine.copy(alpha = .3f),
            .5f to shine.copy(alpha = .3f), .51f to Color.Transparent, 1f to Color.Transparent))
        .semantics { contentDescription = "루틴 색상 변경" }.clickable(role = Role.Button) { open = true })
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = card) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("루틴 색상", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            routineColors.indices.chunked(6).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { i ->
                        val swatch = Color(routineColors[i])
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(5.dp).clip(CircleShape).background(swatch)
                            .semantics { contentDescription = "색상 ${i + 1}" }
                            .selectable(index == i, role = Role.RadioButton) { select(i); open = false },
                            contentAlignment = Alignment.Center) {
                            if (index == i) Text("✓", color = if (swatch.luminance() > .4f) Color.Black else Color.White, fontSize = 22.sp)
                        }
                    }
                    repeat(6 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun EditorChip(label: String, selected: Boolean, click: () -> Unit) {
    Box(Modifier.heightIn(min = 42.dp).padding(vertical = 3.dp).clip(CircleShape)
        .background(if (selected) accent else card)
        .border(1.dp, if (selected) accent else muted.copy(alpha = .6f), CircleShape)
        .selectable(selected, role = Role.RadioButton, onClick = click)
        .widthIn(min = 36.dp).padding(horizontal = 12.dp, vertical = 7.dp), contentAlignment = Alignment.Center) {
        Text(label, fontSize = 12.sp, lineHeight = 19.sp, color = if (selected) card else muted, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RepeatControl(draft: Routine, target: Int, onTarget: (Int) -> Unit, update: (Routine) -> Unit) {
    val start = LocalDate.parse(draft.start)
    Column(Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(Modifier.heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("반복 주기", Modifier.weight(1f), color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(periods[draft.repeat].orEmpty(), color = accent, fontSize = 15.sp)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("주기", Modifier.padding(end = 20.dp), color = ink, fontSize = 14.sp)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                periods.forEach { (period, label) ->
                    val chosen = draft.repeat == period
                    EditorChip(if (chosen) label else label.takeLast(1), chosen) { update(draft.selectPeriod(period)) }
                }
            }
        }
        val modes = when (draft.repeat) {
            "weekly" -> listOf("any" to "주중 아무때나", "fixed" to "요일 선택")
            "monthly" -> listOf("any" to "월중 아무때나", "date" to "날짜 선택", "week" to "주 선택")
            "yearly" -> listOf("any" to "연중 아무때나", "month" to "월 선택")
            else -> emptyList()
        }
        if (modes.isNotEmpty()) {
            val active = when {
                draft.mode != "fixed" -> draft.mode
                draft.repeat == "monthly" -> "date"
                draft.repeat == "yearly" -> "month"
                else -> "fixed"
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("↳ ${modes.first().second.substringBefore(' ')}", Modifier.padding(end = 8.dp), color = muted, fontSize = 13.sp)
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    modes.forEach { (mode, label) ->
                        EditorChip(label, active == mode) {
                            if (mode != active) {
                                val choice = when (mode) {
                                    "week" -> (start.dayOfMonth - 1) / 7 + 1
                                    "date" -> start.dayOfMonth
                                    "month" -> start.monthValue
                                    else -> 0
                                }
                                update(draft.copy(mode = mode, choice = choice))
                            }
                        }
                    }
                }
            }
            if (active == "any") {
                var editCount by remember { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editCount = true },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("주기 내 진행 횟수", Modifier.weight(1f), color = ink, fontSize = 14.sp)
                    Text("${target}회  ›", color = muted, fontSize = 15.sp)
                }
                if (editCount) {
                    var count by rememberSaveable { mutableStateOf(target.toString()) }
                    val value = count.toIntOrNull() ?: 0
                    AlertDialog(
                        onDismissRequest = { editCount = false },
                        title = { Text("주기 내 진행 횟수") },
                        text = {
                            OutlinedTextField(count, { text -> if (text.length <= 4 && text.all { it in '0'..'9' }) count = text },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true, suffix = { Text("회") }, isError = value !in 1..9999)
                        },
                        confirmButton = {
                            TextButton({ onTarget(value); editCount = false }, enabled = value in 1..9999) { Text("확인") }
                        },
                        dismissButton = { TextButton({ editCount = false }) { Text("취소") } }
                    )
                }
            } else if (active == "fixed") {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("평일만" to 31, "주말만" to 96, "매일" to 127).forEach { (label, mask) ->
                        EditorChip(label, draft.dayMask == mask) { update(draft.copy(dayMask = mask)) }
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    days.forEachIndexed { i, label ->
                        val bit = 1 shl i
                        EditorChip(label, draft.dayMask and bit != 0) { update(draft.copy(dayMask = draft.dayMask xor bit)) }
                    }
                }
                if (draft.dayMask == 0) Text("요일을 하나 이상 선택하세요.", color = accent, fontSize = 13.sp)
            } else if (active in listOf("date", "week", "month")) {
                val count = when (active) { "week" -> 5; "month" -> 12; else -> 31 }
                val chosen = draft.choice.takeIf { it > 0 } ?: if (active == "month") start.monthValue else start.dayOfMonth
                val unit = when (active) { "week" -> "주"; "month" -> "월"; else -> "일" }
                (1..count).chunked(6).forEach { values ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        values.forEach { number ->
                            Box(Modifier.weight(1f).height(44.dp).padding(vertical = 4.dp).clip(CircleShape)
                                .background(if (number == chosen) accent else line)
                                .selectable(number == chosen, role = Role.RadioButton) { update(draft.copy(mode = active, choice = number)) },
                                contentAlignment = Alignment.Center) {
                                Text("$number$unit", color = if (number == chosen) card else ink, fontSize = 12.sp)
                            }
                        }
                        repeat(6 - values.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorDate(modifier: Modifier, label: String, value: String, click: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(9.dp)).border(1.dp, muted.copy(alpha = .6f), RoundedCornerShape(9.dp))
        .clickable(role = Role.Button, onClick = click).semantics { contentDescription = label }
        .heightIn(min = 52.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(value.ifBlank { "루틴 종료일 (선택)" }, Modifier.weight(1f), color = if (value.isBlank()) muted else ink, fontSize = 14.sp)
        val stroke = muted
        Canvas(Modifier.size(18.dp)) {
            val width = 1.5.dp.toPx()
            drawRect(stroke, Offset(0f, size.height * .15f), size.copy(height = size.height * .85f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width))
            drawLine(stroke, Offset(0f, size.height * .4f), Offset(size.width, size.height * .4f), width)
            listOf(.24f, .76f).forEach { x -> drawLine(stroke, Offset(size.width * x, 0f), Offset(size.width * x, size.height * .25f), width) }
        }
    }
}

@Composable
private fun EditorClock(draft: Routine, update: (Routine) -> Unit) {
    val context = LocalContext.current
    val format24 = remember { context.readSettings().use24Hour }
    val time = runCatching { LocalTime.parse(draft.time) }.getOrNull()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) update(draft.copy(remind = true))
        else Toast.makeText(context, "내정보의 알림 설정에서 권한을 허용해 주세요.", Toast.LENGTH_SHORT).show()
    }
    fun pickTime() {
        val start = time ?: LocalTime.now()
        TimePickerDialog(context, { _, hour, minute ->
            update(draft.copy(time = LocalTime.of(hour, minute).format(DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT))))
        }, start.hour, start.minute, format24).show()
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("시간 지정", Modifier.weight(1f).clickable { pickTime() }.padding(vertical = 10.dp), color = ink, fontSize = 15.sp)
        if (time != null) {
            val value = time.format(DateTimeFormatter.ofPattern(if (format24) "HH:mm" else "a h:mm", Locale.KOREAN))
            TextButton({ pickTime() }) { Text(value, color = accent) }
        }
        Switch(time != null, { if (it) pickTime() else update(draft.copy(time = "", remind = false)) },
            modifier = Modifier.semantics { contentDescription = "시간 지정" })
    }
    if (time != null) EditorSwitch("알림 설정", draft.remind) { enabled ->
        if (enabled && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else update(draft.copy(remind = enabled))
    }
}

@Composable
internal fun RoutineEditor(
    item: Routine,
    creating: Boolean,
    tags: List<String>,
    onSave: (Routine) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(item.id) { mutableStateOf(item) }
    var goal by rememberSaveable(item.id) { mutableStateOf(item.goal.toString()) }
    var useGoal by rememberSaveable(item.id) { mutableStateOf(item.goal > 1) }
    var dateField by remember { mutableStateOf("") }
    var addTag by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val target = if (useGoal) goal.toIntOrNull() ?: 0 else 1
    val edited = draft.copy(goal = target)
    val valid = draft.title.isNotBlank() && target in 1..9999 && draft.hasValidSchedule()
    val close = {
        if (edited != item) discard = true else visible.targetState = false
    }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState) {
            if (saving) onSave(edited.copy(title = if (draft.title == item.title) item.title else draft.title.trim()))
            else onDismiss()
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AnimatedVisibility(
            visibleState = visible,
            enter = slideInHorizontally(tween(245)) { it },
            exit = slideOutHorizontally(tween(190)) { it }
        ) {
            Column(Modifier.fillMaxSize().background(card).windowInsetsPadding(WindowInsets.safeDrawing)) {
                EditorHeader(draft, creating, valid && !saving, close) {
                    saving = true
                    visible.targetState = false
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Row {
                            Text("루틴", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(" *", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextField(
                                value = draft.title,
                                onValueChange = { if (it.length <= maxOf(item.title.length, 120)) draft = draft.copy(title = it) },
                                modifier = Modifier.weight(1f).semantics { contentDescription = "루틴 이름" },
                                singleLine = true,
                                placeholder = { Text("책 읽기, 5km 러닝 등", color = muted) },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                colors = TextFieldDefaults.colors(focusedContainerColor = card, unfocusedContainerColor = card,
                                    focusedTextColor = ink, unfocusedTextColor = ink, unfocusedIndicatorColor = muted),
                                trailingIcon = {
                                    if (draft.title.isNotEmpty()) IconButton(
                                        { draft = draft.copy(title = "") },
                                        Modifier.semantics { contentDescription = "루틴 이름 지우기" }
                                    ) { Text("×", color = muted, fontSize = 22.sp) }
                                }
                            )
                            Spacer(Modifier.width(10.dp))
                            EditorColors(draft.color) { draft = draft.copy(color = it) }
                        }
                        EditorSwitch("목표치 설정", useGoal) {
                            useGoal = it
                            if (it && goal == "1") goal = "2"
                        }
                        AnimatedVisibility(useGoal) {
                            OutlinedTextField(
                                value = goal,
                                onValueChange = { value -> if (value.length <= 4 && value.all { it in '0'..'9' }) goal = value },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(if (draft.mode == "any") "주기 내 진행 횟수" else "목표 횟수") },
                                suffix = { Text("회") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                                isError = target !in 1..9999
                            )
                        }
                    }
                    HorizontalDivider(thickness = 4.dp, color = line)
                    RepeatControl(draft, target, { goal = it.toString(); useGoal = it > 1 }) { draft = it }
                    HorizontalDivider(thickness = 4.dp, color = line)
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        EditorSwitch("빠른 기록", draft.quickNote) { draft = draft.copy(quickNote = it) }
                    }
                    HorizontalDivider(thickness = 4.dp, color = line)
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        EditorSection("태그")
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf("") + tags + draft.tag).distinct().forEach { name ->
                                EditorChip(name.ifBlank { "태그 없음" }, name == draft.tag) { draft = draft.copy(tag = name) }
                            }
                        }
                        TextButton({ addTag = true }) { Text("＋ 추가", color = accent) }
                        EditorSection("기간 설정")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EditorDate(Modifier.weight(1f), "시작일", draft.start) { dateField = "start" }
                            Text("–", Modifier.padding(horizontal = 8.dp), color = ink)
                            EditorDate(Modifier.weight(1f), "종료일", draft.end) { dateField = "end" }
                        }
                        if (draft.end.isNotEmpty()) {
                            TextButton({ draft = draft.copy(end = "") }) { Text("종료일 해제", color = accent) }
                            if (draft.end < draft.start) Text("종료일이 시작일보다 빨라요.", color = accent, fontSize = 14.sp)
                        }
                        Spacer(Modifier.height(14.dp))
                        EditorClock(draft) { draft = it }
                        EditorSection("메모")
                        OutlinedTextField(
                            value = draft.memo,
                            onValueChange = { if (it.length <= maxOf(item.memo.length, 2000)) draft = draft.copy(memo = it) },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "루틴 메모" },
                            minLines = 3,
                            maxLines = 8,
                            placeholder = { Text("루틴에 대한 메모를 추가해 보세요.", color = muted) },
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(Modifier.height(26.dp))
                    }
                }
            }
        }
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("변경 사항을 버릴까요?") },
        text = { Text("저장하지 않은 내용은 사라져요.") },
        confirmButton = { TextButton({ discard = false; visible.targetState = false }) { Text("버리기") } },
        dismissButton = { TextButton({ discard = false }) { Text("계속 편집") } }
    )
    if (dateField.isNotEmpty()) {
        val start = LocalDate.parse(draft.start)
        val ending = dateField == "end"
        val initial = if (!ending || draft.end.isBlank()) start else maxOf(start, LocalDate.parse(draft.end))
        TodoCalendarDialog(
            initial = initial,
            earliest = if (ending) start else null,
            onDismiss = { dateField = "" },
            onConfirm = {
                draft = if (ending) draft.copy(end = it.toString()) else draft.copy(start = it.toString())
                dateField = ""
            }
        )
    }
    if (addTag) {
        var name by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { addTag = false },
            title = { Text("태그 추가") },
            text = { OutlinedTextField(name, { if (it.length <= 100) name = it }, label = { Text("태그 이름") }, singleLine = true) },
            confirmButton = { TextButton({ draft = draft.copy(tag = name.trim()); addTag = false }, enabled = name.isNotBlank()) { Text("확인") } },
            dismissButton = { TextButton({ addTag = false }) { Text("취소") } }
        )
    }
}
