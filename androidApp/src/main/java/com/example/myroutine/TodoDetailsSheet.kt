package com.example.myroutine

import android.app.TimePickerDialog
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val sheetBackground: Color @Composable get() = card
private val sheetText: Color @Composable get() = ink
private val secondaryText: Color @Composable get() = muted
private val sheetBorder = Color(0xFF4F545C)
private val orange = Color(0xFFEA5C40)
private val weekdays = listOf("월", "화", "수", "목", "금", "토", "일")
private val clockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TodoDetailsSheet(
    todo: Todo,
    today: LocalDate,
    onDismiss: () -> Unit,
    onChange: (Todo) -> Unit,
    onMove: (LocalDate) -> Unit,
    onDelete: () -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val context = LocalContext.current
    var selectDate by remember { mutableStateOf(false) }
    var editTitle by remember { mutableStateOf(false) }
    var editGroup by remember { mutableStateOf(false) }
    var title by remember(todo.id) { mutableStateOf(todo.title) }
    var group by remember(todo.id) { mutableStateOf(todo.group) }
    var confirmDelete by remember { mutableStateOf(false) }
    val time24 = LocalSettings.current.use24Hour
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onChange(todo.copy(remind=true))
    }
    val scheduled = LocalDate.parse(todo.date)
    val isToday = scheduled <= today
    val hasAssignedDate = todo.dateAssigned || scheduled > today
    val showTime = {
        val time = runCatching { LocalTime.parse(todo.time) }.getOrDefault(LocalTime.now())
        TimePickerDialog(context, { _, hour, minute ->
            onChange(todo.copy(time = LocalTime.of(hour, minute).format(clockFormat)))
        }, time.hour, time.minute, time24).show()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        modifier = Modifier.statusBarsPadding().fillMaxHeight(),
        containerColor = sheetBackground,
        contentColor = sheetText,
        shape = RoundedCornerShape(topStart = 23.dp, topEnd = 23.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(width = 64.dp, height = 4.dp, color = sheetBorder) },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (isToday) "오늘의 할 일" else "할 일 상세", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (isToday) {
                    TextButton(onClick = { onMove(today.plusDays(1)) }) {
                        Text("내일로 미루기 →", color = orange, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            HorizontalDivider(color = sheetBorder.copy(alpha = .55f))
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable { title = todo.title; editTitle = true },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(todo.title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    Text("✎", color = secondaryText, fontSize = 26.sp)
                }
                HorizontalDivider(color = sheetBorder)
                Spacer(Modifier.height(15.dp))
                OutlinedTextField(
                    value = todo.memo,
                    onValueChange = { onChange(todo.copy(memo = it)) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp),
                    placeholder = { Text("할 일에 대한 메모를 추가해보세요.", color = secondaryText, fontSize = 14.sp) },
                    shape = RoundedCornerShape(8.dp),
                    colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = sheetBorder, focusedBorderColor = orange),
                )
                Spacer(Modifier.height(12.dp))
                DetailRow("날짜 지정", onClick = { selectDate = true }) {
                    if (hasAssignedDate) Text("${scheduled.monthValue}월 ${scheduled.dayOfMonth}일", color = orange, modifier = Modifier.padding(end = 8.dp))
                    Switch(checked = hasAssignedDate, onCheckedChange = {
                        if (it) selectDate = true
                        else onChange(todo.copy(date = today.toString(), dateAssigned = false))
                    }, colors = detailSwitchColors())
                }
                DetailRow("시간 지정", onClick = showTime) {
                    if (todo.time.isNotEmpty()) Text(clockText(todo.time), color = orange, modifier = Modifier.padding(end = 8.dp))
                    Switch(checked = todo.time.isNotEmpty(), onCheckedChange = {
                        if (it) showTime() else onChange(todo.copy(time = "", remind = false))
                    }, colors = detailSwitchColors())
                }
                DetailRow("알림 설정", onClick = {
                    when {
                        todo.remind -> onChange(todo.copy(remind=false))
                        todo.time.isBlank() -> showTime()
                        Build.VERSION.SDK_INT >= 33 -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else -> onChange(todo.copy(remind=true))
                    }
                }) { Text(if (todo.remind) "지정 시간  ›" else "없음  ›", color = secondaryText) }
                DetailRow("그룹", onClick = { group = todo.group; editGroup = true }) {
                    Text("${todo.group.ifBlank { "없음" }}  ›", color = secondaryText)
                }
                TextButton(onClick = { confirmDelete=true }, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp)) {
                    Text("할 일 삭제하기", color = orange, fontSize = 15.sp, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
                }
            }
        }
    }

    if (confirmDelete) AlertDialog(onDismissRequest={ confirmDelete=false },
        title={ Text("할 일을 삭제할까요?") }, text={ Text(todo.title) },
        confirmButton={ TextButton(onClick=onDelete) { Text("삭제",color=orange) } },
        dismissButton={ TextButton(onClick={confirmDelete=false}) { Text("취소") } })
    if (selectDate) TodoCalendarDialog(
        initial = maxOf(scheduled, today),
        earliest = today,
        onDismiss = { selectDate = false },
        onConfirm = { date -> selectDate = false; onMove(date) },
    )
    if (editTitle || editGroup) {
        AlertDialog(
            onDismissRequest = { editTitle = false; editGroup = false },
            title = { Text(if (editTitle) "할 일 수정" else "그룹") },
            text = { OutlinedTextField(if (editTitle) title else group, { if (editTitle) title = it else group = it }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = !editTitle || title.isNotBlank(), onClick = {
                    onChange(if (editTitle) todo.copy(title = title.trim()) else todo.copy(group = group.trim()))
                    editTitle = false
                    editGroup = false
                }) { Text("저장") }
            },
            dismissButton = { TextButton(onClick = { editTitle = false; editGroup = false }) { Text("취소") } },
        )
    }
}

@Composable
private fun detailSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = sheetBackground,
    checkedTrackColor = orange,
    uncheckedThumbColor = sheetBorder,
    uncheckedTrackColor = sheetBackground,
    uncheckedBorderColor = sheetBorder,
)

@Composable
private fun DetailRow(label: String, onClick: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        trailing()
    }
}

@Composable
internal fun TodoCalendarDialog(
    initial: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
    earliest: LocalDate? = null,
    progress: (LocalDate) -> Float = { 0f },
) {
    var selected by remember { mutableStateOf(initial) }
    var month by remember { mutableStateOf(YearMonth.from(initial)) }
    var chooseMonth by remember { mutableStateOf(false) }
    val startMonth = earliest?.let { YearMonth.from(it) }
    val canGoBack = month > YearMonth.of(1,1) && (startMonth == null || month > startMonth)
    val weekStart = LocalSettings.current.weekStart
    val offset = Math.floorMod(month.atDay(1).dayOfWeek.value - weekStart, 7)
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(15.dp), color = sheetBackground, contentColor = sheetText) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("날짜 선택", Modifier.padding(start = 22.dp, top = 19.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("${selected.monthValue}월 ${selected.dayOfMonth}일 (${weekdays[selected.dayOfWeek.value - 1]})",
                    Modifier.padding(start = 22.dp, top = 21.dp, bottom = 15.dp), fontSize = 29.sp, fontWeight = FontWeight.Medium)
                HorizontalDivider(color = sheetBorder.copy(alpha = .55f))
                Column(Modifier.padding(horizontal = 13.dp)) {
                    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { month = month.minusMonths(1) }, enabled = canGoBack, modifier = Modifier.width(44.dp).semantics { contentDescription = "이전 달" }, contentPadding = PaddingValues(0.dp)) {
                            Chevron(if (canGoBack) sheetText else sheetBorder, modifier = Modifier.rotate(90f))
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            TextButton(onClick = { chooseMonth = true }) {
                                Text("${month.year}년 ${month.monthValue}월", color = sheetText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.width(4.dp))
                                Chevron(sheetText)
                            }
                            DropdownMenu(expanded = chooseMonth, onDismissRequest = { chooseMonth = false }) {
                                (1..12).forEach { number ->
                                    val target = month.withMonth(number)
                                    DropdownMenuItem(
                                        text = { Text("${number}월") },
                                        enabled = startMonth == null || target >= startMonth,
                                        onClick = { month = target; chooseMonth = false },
                                    )
                                }
                            }
                        }
                        TextButton(enabled=month < YearMonth.of(9999,12), onClick = { month = month.plusMonths(1) }, modifier = Modifier.width(44.dp).semantics { contentDescription = "다음 달" }, contentPadding = PaddingValues(0.dp)) {
                            Chevron(sheetText, modifier = Modifier.rotate(-90f))
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        (weekdays.drop(weekStart-1) + weekdays.take(weekStart-1)).forEach { label ->
                            Box(Modifier.weight(1f).height(36.dp), contentAlignment = Alignment.Center) {
                                Text(label, color = secondaryText, fontSize = 14.sp)
                            }
                        }
                    }
                    repeat(6) { row ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { column ->
                                val day = row * 7 + column - offset + 1
                                Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                                    if (day in 1..month.lengthOfMonth()) {
                                        val date = month.atDay(day)
                                        val active = earliest == null || date >= earliest
                                        val chosen = date == selected
                                        val fraction = progress(date)
                                        Box(Modifier.fillMaxSize().padding(1.dp).clip(CircleShape)
                                            .then(if (chosen) Modifier.border(1.5.dp, orange, CircleShape) else Modifier)
                                            .selectable(chosen, enabled = active, role = Role.RadioButton) { selected = date },
                                            contentAlignment = Alignment.Center) {
                                            if (fraction > 0f) Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                                                val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
                                                val inset = Offset(stroke.width / 2, stroke.width / 2)
                                                val bounds = Size(size.width - stroke.width, size.height - stroke.width)
                                                if (fraction >= 1f) drawCircle(orange, radius = bounds.minDimension / 2, style = stroke)
                                                else drawArc(orange, -90f, fraction * 360f, false, inset, bounds, style = stroke)
                                            }
                                            Text(day.toString(), color = if (active) sheetText else sheetBorder, fontSize = 14.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss) { Text("취소", color = sheetText, fontWeight = FontWeight.Bold) }
                        TextButton(onClick = { onConfirm(selected) }) { Text("확인", color = orange, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }
    }
}


@Composable
internal fun Chevron(color: Color, modifier: Modifier = Modifier, up: Boolean = false) {
    Canvas(modifier.size(16.dp)) {
        val tip = if (up) .36f else .64f
        val ends = 1f - tip
        drawPath(Path().apply {
            moveTo(size.width * .22f, size.height * ends)
            lineTo(size.width * .50f, size.height * tip)
            lineTo(size.width * .78f, size.height * ends)
        }, color, style = Stroke(2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
