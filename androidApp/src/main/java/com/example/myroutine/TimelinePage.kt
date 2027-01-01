package com.example.myroutine

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

internal val timelineLabels = linkedMapOf("active" to "진행 중", "upcoming" to "진행예정", "paused" to "휴식 중", "ended" to "종료됨")

@Composable
internal fun timelineToday(): LocalDate {
    val settings = LocalSettings.current
    var today by remember(settings.dayEndMinutes) { mutableStateOf(LocalDateTime.now().routineDate(settings)) }
    LifecycleResumeEffect(settings.dayEndMinutes) {
        today = LocalDateTime.now().routineDate(settings)
        onPauseOrDispose { }
    }
    LaunchedEffect(settings.dayEndMinutes) {
        while (true) {
            val now = LocalDateTime.now()
            today = now.routineDate(settings)
            delay(60_000L - now.second * 1000L)
        }
    }
    return today
}

internal fun Routine.frequencyLabel(): String = when {
    additional.isNotEmpty() -> (listOf(rule()) + additional).joinToString(" · ") { withRule(it).scheduleLabel() }
    schedule != null || interval != Interval() -> scheduleLabel()
    else -> legacyFrequencyLabel()
}

private fun Routine.legacyFrequencyLabel(): String = when (repeat) {
    "weekly" -> when {
        mode == "any" -> "매주"
        dayMask == 31 -> "평일"
        dayMask == 96 -> "주말"
        dayMask == 127 -> "매일"
        Integer.bitCount(dayMask) == 1 -> days[Integer.numberOfTrailingZeros(dayMask).coerceAtMost(6)] + "요일"
        else -> days.filterIndexed { i, _ -> dayMask and (1 shl i) != 0 }.joinToString(", ") + "요일"
    }
    "monthly" -> when (mode) {
        "any" -> "매월"
        "week" -> "매월 ${choice}주"
        else -> "매월 ${choice.takeIf { it > 0 } ?: LocalDate.parse(start).dayOfMonth}일"
    }
    "yearly" -> if (mode == "any") "매년" else "매년 ${choice.takeIf { it > 0 } ?: LocalDate.parse(start).monthValue}월"
    else -> "매일"
}

// One mark per recorded key. Flexible weekly/monthly keys represent a period, not every day in it.
internal fun Routine.recordedDates(checks: Set<String>, actualDay: Boolean = true): Set<LocalDate> {
    val first = LocalDate.parse(start)
    return checks.asSequence().filter { it.startsWith("$id:") }.mapNotNull {
        val period = it.substringAfterLast(':')
        val day = if (actualDay) completedOn[period] ?: period else period
        runCatching { LocalDate.parse(day) }.getOrNull()
    }.map { if (it < first && completionKey(first) == "$id:$it") first else it }.toSet()
}

internal fun timelineHeatLevels(
    routines: List<Routine>,
    records: Map<String, Set<LocalDate>>,
    today: LocalDate,
): Map<LocalDate, Float> {
    val window = today.minusWeeks(22)..today
    val marks = routines.asSequence().flatMap { records[it.id].orEmpty() }.filter { it in window }
    return marks.groupingBy { it }.eachCount().mapValues { (day, count) ->
        // A recorded check still counts after a pause or a change of schedule.
        val due = routines.count { day in records[it.id].orEmpty() || it.timelineKey(day) != null }
        count.toFloat() / due
    }
}

private val timelineDark @Composable get() = card.luminance() < .5f
private val timelineSecondary @Composable get() = if (timelineDark) Color(0xFFA0A2A7) else muted
private val timelineEmpty @Composable get() = if (timelineDark) Color(0xFF2C3034) else line
private val timelineOff @Composable get() = if (timelineDark) Color(0xFF212428) else line.copy(alpha = .22f)

private fun Modifier.timelineCard(surface: Color) = clip(RoundedCornerShape(15.dp)).background(surface).drawBehind {
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .07f), Color.Transparent), endY = 1.25.dp.toPx()))
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun TimelinePage(
    routines: List<Routine>,
    checks: Set<String>,
    onChange: (Routine) -> Unit,
    onEdit: (Routine?) -> Unit,
    onDelete: (Routine) -> Unit,
    onToggle: (String, LocalDate) -> Unit,
    onTags: () -> Unit,
) {
    val today = timelineToday()
    val weekStart = LocalSettings.current.weekStart
    val month = remember(today, weekStart) { timelineMonth(YearMonth.from(today), weekStart) }
    var period by rememberSaveable { mutableStateOf("1M") }
    var byTag by rememberSaveable { mutableStateOf(true) }
    val yearly = period == "1Y"
    val week = remember(today, weekStart) {
        val first = today.minusDays(((today.dayOfWeek.value - weekStart + 7) % 7).toLong())
        listOf(List(7) { first.plusDays(it.toLong()) })
    }
    var status by rememberSaveable { mutableStateOf("active") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val snapshot = routines.toList()
    val states = remember(snapshot, today) { snapshot.groupBy { timelineStatus(it.start, it.end, it.status, today) } }
    val records = remember(snapshot, checks) { snapshot.associate { it.id to it.recordedDates(checks) } }
    val levels = remember(snapshot, records, today) { timelineHeatLevels(snapshot, records, today) }
    val groups = states[status].orEmpty().groupBy { if (byTag) it.tag else "전체 루틴" }
    val collapsed = remember { mutableStateListOf<String>() }
    val titleColor = ink
    val surface = card
    val highlight = if (timelineDark) Color(0xFFFEFEFE) else ink
    val panel = if (timelineDark) Color(0xFF121517) else card.copy(alpha = .27f)
    val list = rememberLazyListState()
    val pinned by remember { derivedStateOf { list.firstVisibleItemIndex > 0 } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 96.dp)) {
            item {
                Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("타임라인", Modifier.weight(1f), color = ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.sp, lineHeight = 28.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TimelineIcons(period, byTag, { period = it }, { byTag = it })
                }
            }
            stickyHeader {
                Row(Modifier.fillMaxWidth().background(if (pinned) card else paper)
                    .padding(start = 14.dp, end = 18.dp).heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        timelineLabels.forEach { (key, label) ->
                            val active = key == status
                            val shape = RoundedCornerShape(50)
                            Box(Modifier.clip(shape).background(if (active) highlight else card)
                                    .then(if (pinned && !active) Modifier.border(.5.dp, line, shape) else Modifier)
                                    .semantics { selected = active }
                                    .clickable(role = Role.Tab) { status = key }.heightIn(min = 30.dp).padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center) {
                                Text("$label ${states[key].orEmpty().size}", color = if (active) card else timelineSecondary,
                                    fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp, lineHeight = 18.sp,
                                    maxLines = 1)
                            }
                        }
                    }
                    if (!pinned) Text("태그 관리", Modifier.clickable(role = Role.Button, onClick = onTags)
                        .padding(start = 6.dp, top = 10.dp, bottom = 10.dp), color = muted, fontSize = 12.sp,
                        fontWeight = FontWeight.Medium, letterSpacing = 0.sp, lineHeight = 18.sp)
                }
            }
            item {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 2.5.dp, bottom = 4.dp)
                    .timelineCard(surface).padding(horizontal = 12.dp, vertical = 12.5.dp)) {
                    TimelineHeatmap(today, levels, accent)
                }
            }
            if (groups.isEmpty()) item {
                Text(if (status == "active") "루틴을 추가해 기록을 시작하세요" else "${timelineLabels[status]} 루틴이 없어요",
                    Modifier.fillMaxWidth().padding(24.dp), color = muted, textAlign = TextAlign.Center, fontSize = 15.sp)
            }
            groups.forEach { (tag, group) ->
                val expanded = tag !in collapsed
                item(key = "tag:$tag") {
                    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "태그 접기")
                    val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp).background(panel, shape)
                        .clip(shape).clickable { if (expanded) collapsed.add(tag) else collapsed.remove(tag) }
                        .padding(start = 16.dp, top = 26.dp, end = 24.dp, bottom = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Text(tag.ifBlank { "태그 없음" }, Modifier.weight(1f, fill = false), color = ink,
                                fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp, lineHeight = 24.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(group.size.toString(), Modifier.padding(start = 6.dp),
                                color = if (timelineDark) Color(0xFF676C74) else muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Chevron(titleColor, Modifier.rotate(angle))
                    }
                }
                if (expanded) {
                    items(group.chunked(if (yearly) 1 else 2), key = { "card:${it.first().id}" }) { row ->
                        Row(Modifier.fillMaxWidth().background(panel).padding(horizontal = 16.dp).padding(bottom = if (yearly) 12.dp else 8.dp)
                            .animateContentSize(tween(220)), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { item ->
                                val mark = item.tint
                                Column(Modifier.weight(1f).timelineCard(surface)
                                    .drawBehind {
                                        drawRoundRect(mark, Offset(-3.dp.toPx(), 15.dp.toPx()), Size(6.dp.toPx(), 34.dp.toPx()), CornerRadius(3.dp.toPx()))
                                    }.clickable(role = Role.Button) { selectedId = item.id }.padding(12.dp)) {
                                    Text(item.frequencyLabel(), color = timelineSecondary, fontSize = 12.sp, lineHeight = 16.sp,
                                        letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.title, color = ink, fontSize = 16.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
                                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(9.dp))
                                    val dates = records[item.id].orEmpty()
                                    if (yearly) TimelineHeatmap(today, dates.associateWith { 1 }, mark, item)
                                    else MonthlyMarks(if (period == "1W") week else month, today, item, dates)
                                }
                            }
                            if (!yearly && row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Surface(onClick = { onEdit(null) }, modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 16.dp)
            .size(52.dp).semantics { contentDescription = "루틴 추가" }, color = highlight, shape = RoundedCornerShape(21.dp), shadowElevation = 4.dp) {
            val tint = card
            Canvas(Modifier.padding(15.5.dp)) {
                drawLine(tint, Offset(0f, center.y), Offset(size.width, center.y), 3.dp.toPx(), StrokeCap.Round)
                drawLine(tint, Offset(center.x, 0f), Offset(center.x, size.height), 3.dp.toPx(), StrokeCap.Round)
            }
        }
    }
    routines.firstOrNull { it.id == selectedId }?.let { routine ->
        RoutineDetail(routine, checks, onChange, onEdit, onDelete, onToggle, onDismiss = { selectedId = null })
    }
}

@Composable
private fun TimelineIcons(period: String, byTag: Boolean, onPeriod: (String) -> Unit, onGroup: (Boolean) -> Unit) {
    val color = ink
    val next = when (period) { "1M" -> "1Y"; "1Y" -> "1W"; else -> "1M" }
    Box(Modifier.size(43.dp).clickable(role = Role.Button) { onPeriod(next) }
        .semantics { contentDescription = when (next) { "1Y" -> "연간 보기"; "1W" -> "주간 보기"; else -> "월간 보기" } },
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(20.dp).border(1.8.dp, color, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                drawLine(color, Offset(0f, 5.dp.toPx()), Offset(size.width, 5.dp.toPx()), 1.7.dp.toPx())
                listOf(5.dp, 15.dp).forEach {
                    drawLine(color, Offset(it.toPx(), -1.dp.toPx()), Offset(it.toPx(), 2.dp.toPx()), 1.7.dp.toPx(), StrokeCap.Round)
                }
            }
            AnimatedContent(period, label = "기록 단위") { label ->
                Text(label, Modifier.padding(top = 4.dp), color = color, fontSize = 9.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
    var open by remember { mutableStateOf(false) }
    Box {
        Canvas(Modifier.size(43.dp).clickable(role = Role.Button) { open = true }
            .semantics { contentDescription = "루틴 그룹" }.padding(11.dp)) {
            val stroke = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
            val triangle = androidx.compose.ui.graphics.Path().apply {
                moveTo(center.x, 1.dp.toPx())
                lineTo(size.width * .74f, size.height * .43f)
                lineTo(size.width * .26f, size.height * .43f)
                close()
            }
            drawPath(triangle, color, style = stroke)
            drawRoundRect(color, Offset(1.dp.toPx(), size.height * .58f), Size(size.width * .36f, size.height * .36f),
                CornerRadius(2.dp.toPx()), style = stroke)
            drawCircle(color, size.width * .18f, Offset(size.width * .78f, size.height * .76f), style = stroke)
        }
        DropdownMenu(open, { open = false }, Modifier.width(248.dp), containerColor = card) {
            listOf(true, false).forEach { tagged ->
                if (!tagged) HorizontalDivider(color = line)
                DropdownMenuItem(text = {
                    Row(Modifier.padding(vertical = 8.dp)) {
                        Text(if (tagged == byTag) "✓" else "", Modifier.width(22.dp), color = ink)
                        Column {
                            Text(if (tagged) "그룹: 태그" else "그룹: 통합", color = ink, fontSize = 14.sp)
                            Text(if (tagged) "☀️아침, 💪운동, ✨청소 등 태그별로 루틴을 모아보세요."
                                else "모든 루틴을 분리 없이 한눈에 모아볼 수 있습니다.",
                                color = ink.copy(.65f), fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                }, onClick = { onGroup(tagged); open = false })
            }
        }
    }
}

@Composable
private fun MonthlyMarks(rows: List<List<LocalDate?>>, today: LocalDate, item: Routine, dates: Set<LocalDate>) {
    val cells = remember(rows, item) { rows.map { week -> week.map { day -> day != null && item.occursOn(day) } } }
    val mark = item.tint
    val empty = timelineEmpty
    val off = timelineOff
    val digit = if (timelineDark) card else ink
    val label = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    } }
    val doneDates = remember(rows, dates) { rows.flatten().filterNotNull().filter { it in dates } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = 3.dp
        val height = ((maxWidth + gap) / 7.5f * rows.size - gap).coerceAtLeast(1.dp)
        Canvas(Modifier.fillMaxWidth().height(height).semantics {
            contentDescription = if (doneDates.isEmpty()) "완료 기록 없음"
                else doneDates.joinToString(prefix = "완료한 날 ") { "${it.monthValue}월 ${it.dayOfMonth}일" }
        }) {
            val w = (size.width + gap.toPx()) / 7
            val h = (size.height + gap.toPx()) / rows.size
            val cell = Size(w - gap.toPx(), h - gap.toPx())
            val radius = CornerRadius(3.5.dp.toPx())
            val stroke = Stroke(1.2.dp.toPx())
            label.textSize = minOf(10.sp.toPx(), h * .52f)
            label.color = digit.toArgb()
            val baseline = (cell.height - label.ascent() - label.descent()) / 2
            rows.forEachIndexed { y, row -> row.forEachIndexed { x, date ->
                if (date != null) {
                    val position = Offset(x * w, y * h)
                    val fill = if (date in dates) mark else if (cells[y][x]) empty else off
                    drawRoundRect(fill, position, cell, radius)
                    if (date == today && cells[y][x]) {
                        val inset = stroke.width / 2
                        drawRoundRect(mark, position + Offset(inset, inset),
                            Size(cell.width - stroke.width, cell.height - stroke.width), radius, style = stroke)
                    }
                    val value = if (rows.size == 1) days[date.dayOfWeek.value - 1] else date.dayOfMonth.toString()
                    drawContext.canvas.nativeCanvas.drawText(value, position.x + cell.width / 2, position.y + baseline, label)
                }
            } }
        }
    }
}

@Composable
internal fun TimelineHeatmap(today: LocalDate, counts: Map<LocalDate, Number>, tint: Color, routine: Routine? = null, visibleWeeks: Int = 27) {
    val weekStart = LocalSettings.current.weekStart
    val history = routine != null
    val weeks = remember(today, history, weekStart) { timelineWeeks(today, weekStart, if (history) 53 else 22) }
    val empty = timelineEmpty
    val off = timelineOff
    val textColor = ink
    val label = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val enabled = remember(weeks, routine) { weeks.map { week -> week.map { date -> date != null && routine?.occursOn(date) != false } } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = if (history) 2.4.dp else 2.6.dp
        val step = (maxWidth + gap) / if (history) visibleWeeks else 22
        val top = if (history) 12.dp else 0.dp
        val scroll = if (history) Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true) else Modifier
        Canvas(scroll.width(step * weeks.size - gap).height(top + step * 7 - gap).semantics {
            contentDescription = if (history) "지난 1년간의 완료 기록" else "최근 22주 루틴 완료 기록"
        }) {
            val unit = step.toPx()
            val cell = Size(unit - gap.toPx(), unit - gap.toPx())
            val radius = CornerRadius(cell.width * .20f)
            label.textSize = minOf(unit * .61f, 10.sp.toPx())
            label.color = textColor.toArgb()
            weeks.forEachIndexed { x, week ->
                if (history) {
                    val first = week.firstOrNull { it?.dayOfMonth == 1 }
                    if (first != null) drawContext.canvas.nativeCanvas.drawText(first.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH),
                        x * unit, top.toPx() - 3.dp.toPx(), label)
                }
                week.forEachIndexed { y, date ->
                    if (date != null) {
                        val level = counts[date]?.toFloat() ?: 0f
                        val fill = when {
                            level > 0 -> if (history) tint else tint.copy(alpha = level).compositeOver(empty)
                            enabled[x][y] -> empty
                            else -> off
                        }
                        val at = Offset(x * unit, top.toPx() + y * unit)
                        drawRoundRect(fill, at, cell, radius)
                        if (date == today && enabled[x][y]) drawRoundRect(tint, at, cell, radius, style = Stroke(1.dp.toPx()))
                    }
                }
            }
        }
    }
}
