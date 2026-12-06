package com.example.myroutine

import android.app.TimePickerDialog
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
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

private val sheetBackground = Color(0xFF1D2124)
private val sheetText = Color(0xFFECECEE)
private val secondaryText = Color(0xFFA1A5AC)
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
    val scheduled = LocalDate.parse(todo.date)
    val hasAssignedDate = todo.dateAssigned || scheduled > today
    val showTime = {
        val time = runCatching { LocalTime.parse(todo.time) }.getOrDefault(LocalTime.now())
        TimePickerDialog(context, { _, hour, minute ->
            onChange(todo.copy(time = LocalTime.of(hour, minute).format(clockFormat)))
        }, time.hour, time.minute, true).show()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = sheetBackground,
        contentColor = sheetText,
        shape = RoundedCornerShape(topStart = 23.dp, topEnd = 23.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(width = 64.dp, height = 4.dp, color = sheetBorder) },
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("오늘의 할 일", Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                TextButton(onClick = { onMove(today.plusDays(1)) }) {
                    Text("내일로 미루기 →", color = orange, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
                    if (todo.time.isNotEmpty()) Text(todo.time, color = orange, modifier = Modifier.padding(end = 8.dp))
                    Switch(checked = todo.time.isNotEmpty(), onCheckedChange = {
                        if (it) showTime() else onChange(todo.copy(time = ""))
                    }, colors = detailSwitchColors())
                }
                DetailRow("알림 설정") { Text("없음", color = secondaryText) }
                DetailRow("그룹", onClick = { group = todo.group; editGroup = true }) {
                    Text("${todo.group.ifBlank { "없음" }}  ›", color = secondaryText)
                }
                TextButton(onClick = onDelete, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp)) {
                    Text("할 일 삭제하기", color = orange, fontSize = 15.sp, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline)
                }
            }
        }
    }

    if (selectDate) TodoCalendarDialog(
        initial = maxOf(scheduled, today),
        today = today,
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
private fun TodoCalendarDialog(initial: LocalDate, today: LocalDate, onDismiss: () -> Unit, onConfirm: (LocalDate) -> Unit) {
    var selected by remember { mutableStateOf(initial) }
    var month by remember { mutableStateOf(YearMonth.from(initial)) }
    val startMonth = YearMonth.from(today)
    val offset = month.atDay(1).dayOfWeek.value - 1
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(15.dp), color = sheetBackground, contentColor = sheetText) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("날짜 지정", Modifier.padding(start = 22.dp, top = 19.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text("${selected.monthValue}월 ${selected.dayOfMonth}일 (${weekdays[selected.dayOfWeek.value - 1]})",
                    Modifier.padding(start = 22.dp, top = 21.dp, bottom = 15.dp), fontSize = 29.sp, fontWeight = FontWeight.Medium)
                HorizontalDivider(color = sheetBorder.copy(alpha = .55f))
                Column(Modifier.padding(horizontal = 13.dp)) {
                    Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { month = month.minusMonths(1) }, enabled = month > startMonth, modifier = Modifier.width(44.dp), contentPadding = PaddingValues(0.dp)) {
                            Text("‹", fontSize = 26.sp, color = if (month > startMonth) sheetText else sheetBorder)
                        }
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text("${month.year}년 ${month.monthValue}월", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { month = month.plusMonths(1) }, modifier = Modifier.width(44.dp), contentPadding = PaddingValues(0.dp)) {
                            Text("›", fontSize = 26.sp, color = sheetText)
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        weekdays.forEach { label ->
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
                                        val active = date >= today
                                        val chosen = date == selected
                                        Box(Modifier.fillMaxSize().padding(1.dp).clip(CircleShape)
                                            .background(if (chosen) orange else Color.Transparent)
                                            .selectable(chosen, enabled = active, role = Role.RadioButton) { selected = date },
                                            contentAlignment = Alignment.Center) {
                                            Text(day.toString(), color = when {
                                                chosen -> sheetBackground
                                                active -> sheetText
                                                else -> sheetBorder
                                            }, fontSize = 14.sp)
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
