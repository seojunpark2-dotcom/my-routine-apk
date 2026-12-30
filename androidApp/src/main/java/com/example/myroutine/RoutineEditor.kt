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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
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
    return copy(repeat = period, mode = if (period == "daily") "fixed" else "any",
        choice = 0, schedule = null, interval = Interval())
}

internal fun Routine.hasValidSchedule(): Boolean =
    (end.isEmpty() || end >= start) && validRecurrence() &&
        (listOf(rule()) + additional).all { it.reachesDate(LocalDate.parse(start)) }

// A repeating sequence of Gregorian months always repeats after at most 400 years.
private fun RepeatRule.reachesDate(first: LocalDate): Boolean {
    val dates = schedule?.dates ?: when {
        repeat != "monthly" || mode == "any" -> return true
        mode == "week" -> setOf(1 + (choice - 1) * 7)
        else -> setOf(choice.takeIf { it != 0 } ?: first.dayOfMonth)
    }
    if (dates.isEmpty() || 32 in dates) return true
    val earliest = dates.min()
    if (earliest <= 28) return true
    val yearStep = if (repeat == "yearly") interval.every else 0
    if (yearStep > 0) {
        val months = requireNotNull(schedule).months
        return (0 until 400).any { i ->
            val year = first.year + i * yearStep
            year <= 9999 && months.any { java.time.YearMonth.of(year, it).lengthOfMonth() >= earliest }
        }
    }
    val month = java.time.YearMonth.from(first)
    return (0 until 4800).any { i ->
        val candidate = month.plusMonths(i * interval.every.toLong())
        candidate.year <= 9999 && candidate.lengthOfMonth() >= earliest
    }
}

internal fun needsDiscardPrompt(creating: Boolean, original: Routine, edited: Routine) =
    !creating && original != edited

// A new fixed rule must not take the key of an already recorded flexible period.
internal fun Routine.shiftsRecordedPeriod(original: Routine, checks: Set<String>): Boolean {
    if (additional.isEmpty() && original.additional.isEmpty()) return false
    if (rule() == original.rule() && additional == original.additional && original.start == start) return false
    val first = LocalDate.parse(original.start)
    val periods = checks.asSequence().filter { it.startsWith("$id:") }.map { it.substringAfter(':') } +
        original.counts.keys.asSequence()
    return periods.any { key ->
        val date = maxOf(first, LocalDate.parse(key))
        val flexible = original.forDate(date).mode == "any"
        original.completionKey(date) == "$id:$key" &&
            (flexible != (forDate(date).mode == "any") || flexible && completionKey(date) != "$id:$key")
    }
}

private val periods = linkedMapOf("daily" to "매일", "weekly" to "매주", "monthly" to "매달", "yearly" to "매년")

@Composable
private fun EditorHeader(draft: Routine, creating: Boolean, valid: Boolean, close: () -> Unit, save: () -> Unit) {
    val label = if (creating) "루틴 추가" else "루틴 수정"
    Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
        if (draft.title.isBlank()) Text(label, color = ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        val tint = ink
        IconButton(close, Modifier.align(Alignment.CenterStart)) {
            Canvas(Modifier.size(22.dp).semantics { contentDescription = "뒤로" }) {
                val tip = Offset(size.width * .16f, center.y)
                val width = 1.8.dp.toPx()
                drawLine(tint, tip, Offset(size.width * .83f, center.y), width, StrokeCap.Round)
                drawLine(tint, tip, Offset(center.x, size.height * .17f), width, StrokeCap.Round)
                drawLine(tint, tip, Offset(center.x, size.height * .83f), width, StrokeCap.Round)
            }
        }
        if (draft.title.isNotBlank()) Button(save, Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
            enabled = valid, colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = card),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            Text(label, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
    if (draft.title.isNotBlank()) Text(
        "${draft.scheduleLabel()} ${draft.title}",
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 15.dp),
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
        EditorToggle(label, checked, change)
    }
}

@Composable
private fun EditorToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Switch(checked, change, modifier = Modifier.semantics { contentDescription = label }, colors = SwitchDefaults.colors(
        checkedTrackColor = accent, checkedThumbColor = card, uncheckedTrackColor = card,
        uncheckedThumbColor = muted, uncheckedBorderColor = muted
    ), thumbContent = {
        Text(if (checked) "✓" else "×", color = if (checked) accent else card, fontSize = 14.sp, lineHeight = 16.sp)
    })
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

private enum class Pick(val label: String, val size: Int, val columns: Int) {
    MONTH("월 선택", 12, 4), DATE("날짜 선택", 32, 7), WEEK("주 선택", 5, 2), DAY("요일 선택", 7, 7);

    fun labelAt(n: Int) = when (this) {
        MONTH -> "${n}월"
        DATE -> if (n == 32) "말일" else n.toString()
        WEEK -> listOf("첫번째 주", "두번째 주", "세번째 주", "네번째 주", "마지막 주")[n - 1]
        DAY -> days[n - 1]
    }

    fun values(s: Schedule): Set<Int> = when (this) {
        MONTH -> s.months
        DATE -> s.dates
        WEEK -> s.weeks
        DAY -> (1..7).filterTo(mutableSetOf()) { s.weekdays and (1 shl (it - 1)) != 0 }
    }

    fun apply(s: Schedule, values: Set<Int>) = when (this) {
        MONTH -> s.copy(months = values)
        DATE -> Schedule(months = s.months, dates = values)
        WEEK -> s.copy(weeks = values, dates = emptySet())
        DAY -> s.copy(weekdays = values.sumOf { 1 shl (it - 1) })
    }

    fun summary(s: Schedule): String {
        val chosen = values(s).sorted()
        if (chosen.isEmpty()) return label
        return when (this) {
            MONTH -> chosen.joinToString() + "월"
            WEEK -> chosen.joinToString { labelAt(it).removeSuffix(" 주") } + if (s.weekdays == 0) " 주" else ""
            else -> chosen.joinToString { labelAt(it) }
        }
    }
}

@Composable
private fun PickCell(label: String, checked: Boolean, modifier: Modifier, round: Boolean, click: () -> Unit) {
    val shape = if (round) CircleShape else RoundedCornerShape(10.dp)
    Box(modifier.clip(shape).background(if (checked) accent else card)
        .border(1.dp, if (checked) accent else muted.copy(.75f), shape)
        .toggleable(checked, role = Role.Checkbox, onValueChange = { click() }), contentAlignment = Alignment.Center) {
        Text(label, color = if (checked) card else muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceSheet(pick: Pick, schedule: Schedule, dismiss: () -> Unit, confirm: (Schedule) -> Unit) {
    var selected by remember(pick) { mutableStateOf(pick.values(schedule)) }
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = card,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { Box(Modifier.padding(top = 9.dp, bottom = 12.dp).size(64.dp, 4.dp).background(muted.copy(.35f), CircleShape)) }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text(pick.label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(26.dp))
            (1..pick.size).chunked(pick.columns).forEach { values ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    values.forEach { n ->
                        PickCell(pick.labelAt(n), n in selected, Modifier.weight(1f).height(46.dp), true) {
                            selected = if (n in selected) selected - n else selected + n
                        }
                    }
                    repeat(pick.columns - values.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(if (pick.columns == 7) 9.dp else 14.dp))
            }
            if (pick == Pick.DAY) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("평일만" to (1..5).toSet(), "주말만" to setOf(6, 7)).forEach { (label, mask) ->
                        PickCell(label, selected == mask, Modifier.weight(1f).height(46.dp), false) { selected = mask }
                    }
                }
            }
            Spacer(Modifier.height(38.dp))
            Button({ if (selected.isEmpty()) dismiss() else confirm(pick.apply(schedule, selected)) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = card)) {
                Text("확인", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OptionLine(label: String, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (label.isNotBlank()) Text(label, Modifier.padding(end = 6.dp),
            color = if (label.startsWith("↳")) muted else ink, fontSize = 14.sp)
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountSheet(goal: Int, close: () -> Unit, save: (Int) -> Unit) {
    val focus = remember { FocusRequester() }
    var text by remember { mutableStateOf(if (goal == 1) "" else goal.toString()) }
    val value = text.toIntOrNull() ?: 0
    ModalBottomSheet(onDismissRequest = close, containerColor = card,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding().verticalScroll(rememberScrollState())) {
            Text("주기 내 진행 횟수", color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().height(158.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                BasicTextField(text, { if (it.length <= 4 && it.all { c -> c in '0'..'9' }) text = it },
                    Modifier.width(56.dp).focusRequester(focus).semantics { contentDescription = "진행 횟수" },
                    singleLine = true, textStyle = TextStyle(color = ink, fontSize = 20.sp, textAlign = TextAlign.Center),
                    cursorBrush = SolidColor(ink), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (value > 0) save(value) }),
                    decorationBox = { field -> Column { field(); HorizontalDivider(color = ink) } })
                Text("일 이상", color = ink, fontSize = 19.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton({ save(1) }, Modifier.weight(1f).height(52.dp)) { Text("1회 (기본)", color = muted, fontSize = 17.sp) }
                Button({ save(value) }, Modifier.weight(1f).height(52.dp), enabled = value > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = ink, contentColor = card)) {
                    Text("확인", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(24.dp))
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
    }
}

@Composable
private fun RuleControls(draft: Routine, update: (Routine) -> Unit) {
    var picker by remember { mutableStateOf<Pick?>(null) }
    var editCount by remember { mutableStateOf(false) }
    var custom by remember { mutableStateOf(false) }
    val schedule = draft.currentSchedule()
    val month = schedule.months.isNotEmpty()
    val week = schedule.weeks.isNotEmpty()
    val date = schedule.dates.isNotEmpty()
    val day = schedule.weekdays != 0
    fun applyChoice(s: Schedule) = update(draft.withSchedule(s))
    OptionLine("주기") {
        periods.forEach { (period, label) ->
            val chosen = draft.repeat == period
            EditorChip(if (chosen) label else if (period == "monthly") "월" else label.takeLast(1), chosen) {
                update(draft.selectPeriod(period))
            }
        }
        val tint = if (draft.interval != Interval()) accent else muted
        Box(Modifier.size(36.dp).clip(CircleShape).border(1.dp, tint.copy(.65f), CircleShape)
            .semantics { contentDescription = "반복 주기 맞춤 설정" }.clickable { custom = true }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(16.dp)) {
                val width = 1.5.dp.toPx()
                drawRect(tint, Offset(0f, size.height * .14f), size.copy(height = size.height * .8f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width))
                drawLine(tint, Offset(0f, size.height * .4f), Offset(size.width, size.height * .4f), width)
                drawLine(tint, Offset(center.x, size.height), Offset(size.width * 1.12f, center.y), width * 2)
            }
        }
    }
    if (draft.repeat == "daily" && draft.interval == Interval()) OptionLine("") {
        listOf("평일만" to 31, "주말만" to 96).forEach { (label, mask) ->
            EditorChip(label, false) { update(draft.selectPeriod("weekly").withSchedule(Schedule(weekdays = mask))) }
        }
    }
    if (!draft.interval.grouped && draft.repeat == "yearly") OptionLine("↳ 연중") {
        EditorChip("연중 아무때나", !month && picker != Pick.MONTH) { applyChoice(Schedule()) }
        EditorChip(Pick.MONTH.summary(schedule), month || picker == Pick.MONTH) { picker = Pick.MONTH }
    }
    if (!draft.interval.grouped && (draft.repeat == "monthly" || month)) OptionLine("↳ 월중") {
        EditorChip("월중 아무때나", !week && !date && picker !in listOf(Pick.DATE, Pick.WEEK)) {
            applyChoice(Schedule(months = schedule.months))
        }
        EditorChip(Pick.DATE.summary(schedule), picker == Pick.DATE || date && picker != Pick.WEEK) { picker = Pick.DATE }
        EditorChip(Pick.WEEK.summary(schedule), picker == Pick.WEEK || week && picker != Pick.DATE) { picker = Pick.WEEK }
    }
    if (!draft.interval.grouped && (draft.repeat == "weekly" || week)) OptionLine("↳ 주중") {
        EditorChip("주중 아무때나", !day && picker != Pick.DAY) { applyChoice(schedule.copy(weekdays = 0)) }
        EditorChip(Pick.DAY.summary(schedule), day || picker == Pick.DAY) { picker = Pick.DAY }
    }
    if (draft.goal > 0 && !draft.copy(end = "", additional = emptyList()).hasValidSchedule()) Text("반복 간격과 날짜를 확인하세요. 선택한 달에 해당 날짜가 없어요.", color = accent, fontSize = 13.sp)
    if (draft.mode == "any") {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editCount = true },
            verticalAlignment = Alignment.CenterVertically) {
            Text("주기 내 진행 횟수", Modifier.weight(1f), color = ink, fontSize = 14.sp)
            Text("${draft.goal}회  ›", color = muted, fontSize = 15.sp)
        }
    }
    if (draft.mode != "any" || draft.time.isNotEmpty() || draft.remind) EditorClock(draft, update)
    if (editCount) CountSheet(draft.goal, { editCount = false }) {
        update(draft.copy(goal = it))
        editCount = false
    }
    picker?.let { pick -> ChoiceSheet(pick, schedule, { picker = null }) { applyChoice(it); picker = null } }
    if (custom) IntervalSheet(draft, { custom = false }) { update(it); custom = false }
}

internal fun Routine.withRules(rules: List<RepeatRule>): Routine =
    withRule(rules.first()).copy(additional = rules.drop(1))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RepeatControl(draft: Routine, update: (Routine) -> Unit) {
    val rules = listOf(draft.rule()) + draft.additional
    var selected by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("반복 주기", Modifier.weight(1f), color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            if (rules.size == 1) Text(draft.scheduleLabel(), Modifier.widthIn(max = 260.dp), color = accent, fontSize = 15.sp)
            else Text("반복 주기를 삭제하려면 스와이프하세요", color = muted, fontSize = 11.sp)
        }
        rules.forEachIndexed { index, rule ->
            val row = draft.withRule(rule)
            if (rules.size > 1) {
                key(index, rule, rules.size) {
                    val swipe = rememberSwipeToDismissBoxState()
                    LaunchedEffect(swipe.currentValue) {
                        if (swipe.currentValue != SwipeToDismissBoxValue.Settled) {
                            selected = (if (selected >= index) selected - 1 else selected).coerceAtLeast(0)
                            update(draft.withRules(rules.filterIndexed { i, _ -> i != index }))
                        }
                    }
                    SwipeToDismissBox(swipe, backgroundContent = {
                        Box(Modifier.fillMaxSize().background(accent), contentAlignment = Alignment.Center) { Text("삭제", color = card) }
                    }) {
                        Row(Modifier.fillMaxWidth().background(card).clickable { selected = if (selected == index) -1 else index }
                            .heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.scheduleLabel(), Modifier.weight(1f), color = accent, fontSize = 14.sp)
                            Text(if (index == selected) "⌃" else "⌄", color = ink)
                        }
                    }
                }
            }
            if (index == selected || rules.size == 1) key(index) {
                RuleControls(row) { changed ->
                    update(draft.withRules(rules.toMutableList().apply { set(index, changed.rule()) }))
                }
            }
            if (index < rules.lastIndex) HorizontalDivider(color = line)
        }
    }
    if (draft.additional.size < MAX_ADDITIONAL_RULES) {
        HorizontalDivider(color = line)
        Box(Modifier.fillMaxWidth().clickable {
            selected = rules.size
            update(draft.copy(additional = draft.additional + RepeatRule()))
        }.height(52.dp), contentAlignment = Alignment.Center) {
            Text("＋ 반복 주기 추가", fontSize = 15.sp, color = accent, fontWeight = FontWeight.SemiBold)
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
        EditorToggle("시간 지정", time != null) { if (it) pickTime() else update(draft.copy(time = "", remind = false)) }
    }
    if (time == null && !draft.remind) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { pickTime() }, verticalAlignment = Alignment.CenterVertically) {
            Text("알림 설정", Modifier.weight(1f), color = ink, fontSize = 15.sp)
            Text("없음  ›", color = muted, fontSize = 15.sp)
        }
    } else EditorSwitch("알림 설정", draft.remind) { enabled ->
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
    checks: Set<String>,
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
    val conflict = !creating && edited.shiftsRecordedPeriod(item, checks)
    val valid = draft.title.isNotBlank() && target in 1..9999 && edited.hasValidSchedule() && !conflict
    val close = {
        if (needsDiscardPrompt(creating, item, edited)) discard = true else visible.targetState = false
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
                if (conflict) Text("이 주기는 기존 완료 기록과 겹칩니다. 다른 요일이나 별도 루틴을 선택하세요.",
                    Modifier.padding(horizontal = 16.dp), color = accent, fontSize = 13.sp)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 11.dp)) {
                        Row {
                            Text("루틴", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(" *", color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val style = TextStyle(color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                            BasicTextField(
                                value = draft.title,
                                onValueChange = { if (it.length <= maxOf(item.title.length, 120)) draft = draft.copy(title = it) },
                                modifier = Modifier.weight(1f).semantics { contentDescription = "루틴 이름" },
                                singleLine = true, textStyle = style, cursorBrush = SolidColor(ink),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                decorationBox = { field ->
                                    Column {
                                        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.weight(1f)) {
                                                if (draft.title.isEmpty()) Text("책 읽기, 5km 러닝 등", style = style, color = muted)
                                                field()
                                            }
                                            if (draft.title.isNotEmpty()) IconButton(
                                                { draft = draft.copy(title = "") },
                                                Modifier.semantics { contentDescription = "루틴 이름 지우기" }
                                            ) { Text("×", color = muted, fontSize = 22.sp) }
                                        }
                                        HorizontalDivider(color = if (draft.title.isEmpty()) line else ink)
                                    }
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
                    RepeatControl(edited) {
                        if (it.goal != target) {
                            goal = it.goal.toString()
                            useGoal = it.goal > 1
                        }
                        draft = it
                    }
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
                        if (!creating && item.memo.isNotBlank()) {
                            EditorSection("메모")
                            OutlinedTextField(
                                value = draft.memo,
                                onValueChange = { if (it.length <= maxOf(item.memo.length, 2000)) draft = draft.copy(memo = it) },
                                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "루틴 메모" },
                                minLines = 3, maxLines = 8, shape = RoundedCornerShape(12.dp)
                            )
                        }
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
