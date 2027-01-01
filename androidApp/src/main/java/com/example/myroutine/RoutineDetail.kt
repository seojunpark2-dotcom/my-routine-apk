package com.example.myroutine

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private val tabs = listOf("정보", "진행 현황", "오늘의 기록")

@Composable
internal fun RoutineDetail(
    routine: Routine,
    checks: Set<String>,
    onChange: (Routine) -> Unit,
    onEdit: (Routine) -> Unit,
    onDelete: (Routine) -> Unit,
    onToggle: (String, LocalDate) -> Unit,
    onDismiss: () -> Unit,
    initialTab: Int = 0,
    initialDate: LocalDate? = null,
) {
    val today = timelineToday()
    val dates = remember(routine, checks) { routine.recordedDates(checks) }
    var more by rememberSaveable { mutableStateOf(false) }
    val pager = rememberPagerState(initialPage = initialTab.coerceIn(0, 2)) { tabs.size }
    val scope = rememberCoroutineScope()
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { visible.targetState = false }
    LaunchedEffect(visible.currentState, visible.isIdle) {
        if (!visible.currentState && visible.isIdle) onDismiss()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AnimatedVisibility(visibleState = visible, enter = slideInHorizontally(tween(250)) { it }, exit = slideOutHorizontally(tween(220)) { it }) {
            Column(Modifier.fillMaxSize().background(card).systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) { RoutineIcon("뒤로", ink) }
                    Text(routine.title, Modifier.weight(1f), color = ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                    IconButton(onClick = { more = true }) { RoutineIcon("더보기", ink) }
                }
                Row(Modifier.fillMaxWidth()) {
                    tabs.forEachIndexed { index, label ->
                        val selected = pager.currentPage == index
                        Box(Modifier.weight(1f).height(48.dp).clickable(role = Role.Tab) {
                            scope.launch { pager.animateScrollToPage(index) }
                        }, contentAlignment = Alignment.Center) {
                            Text(label, color = if (selected) ink else ink.copy(.6f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            if (selected) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp).height(3.dp).background(ink))
                        }
                    }
                }
                HorizontalDivider(color = line)
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth().background(paper)) { tab ->
                    when (tab) {
                        0 -> RoutineInformation(routine, today, dates, onChange,
                            { onDismiss(); onEdit(routine) }, { scope.launch { pager.animateScrollToPage(it) } })
                        1 -> RoutineProgress(routine, today, checks, dates)
                        else -> RoutineRecords(routine, today, initialDate ?: today, initialTab == 3, checks, dates, onChange, onToggle)
                    }
                }
            }
        }
        if (more) RoutineActions(routine, onChange, { onDismiss(); onEdit(it) }, { onDismiss(); onDelete(it) }, { more = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RoutineActions(
    routine: Routine,
    onChange: (Routine) -> Unit,
    onEdit: (Routine) -> Unit,
    onDelete: (Routine) -> Unit,
    onDismiss: () -> Unit,
    onDetail: ((Int) -> Unit)? = null,
) {
    val today = timelineToday()
    val state = timelineStatus(routine.start, routine.end, routine.status, today)
    val ended = state == "ended"
    var nextStatus by rememberSaveable { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = card, contentColor = ink,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        dragHandle = { Box(Modifier.padding(top = 9.dp, bottom = 12.dp).size(64.dp, 4.dp).background(muted.copy(.4f), CircleShape)) }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 30.dp)) {
            Text(routine.title, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(bottom = 16.dp))
            if (onDetail != null) {
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).background(paper, RoundedCornerShape(24.dp)).heightIn(min = 100.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    listOf("상세 보기", "진행 현황", "오늘의 기록").forEachIndexed { i, label ->
                        if (i > 0) VerticalDivider(color = line, modifier = Modifier.height(56.dp))
                        Column(Modifier.weight(1f).clickable { onDismiss(); onDetail(i) }.padding(vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            RoutineIcon(label, ink)
                            Text(label, Modifier.padding(top = 6.dp), fontSize = 15.sp, color = ink, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                RoutineAction("기록 남기기") { onDismiss(); onDetail(3) }
            }
            RoutineAction("수정하기") { onDismiss(); onEdit(routine) }
            if (state == "paused" || ended) RoutineAction("다시 시작하기") { nextStatus = "active" }
            else RoutineAction("잠시 쉬어가기") { nextStatus = "paused" }
            if (!ended) RoutineAction("루틴 끝내기") { nextStatus = "ended" }
            RoutineAction("삭제하기", Color(0xFFF44239)) { onDismiss(); onDelete(routine) }
        }
    }
    nextStatus?.let { status ->
        val prompt = when (status) {
            "active" -> "루틴을 다시 시작할까요?"
            "paused" -> "루틴을 잠시 쉬어갈까요?"
            else -> "루틴을 끝낼까요?"
        }
        AlertDialog(onDismissRequest = { nextStatus = null }, containerColor = card,
            title = { Text(prompt, color = ink) }, text = { Text("이전 완료 기록과 메모는 그대로 남아요.", color = ink) },
            confirmButton = { TextButton(onClick = {
                val end = when {
                    status == "ended" -> maxOf(today.toString(), routine.start)
                    ended -> ""
                    else -> routine.end
                }
                onDismiss()
                onChange(routine.copy(status = status, end = end))
            }) { Text("확인") } },
            dismissButton = { TextButton(onClick = { nextStatus = null }) { Text("취소") } })
    }
}

@Composable
private fun RoutineAction(label: String, color: Color = ink, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically) {
        RoutineIcon(label, color)
        Text(label, Modifier.padding(start = 10.dp), color = color, fontSize = 17.sp)
    }
}

@Composable
private fun RoutineIcon(label: String, color: Color) {
    Canvas(Modifier.size(22.dp).semantics { contentDescription = label }) {
        val u = size.width / 24f
        val stroke = Stroke(2f * u, cap = StrokeCap.Round)
        fun path(vararg p: Int) {
            val line = Path()
            line.moveTo(p[0] * u, p[1] * u)
            for (i in 2 until p.size step 2) line.lineTo(p[i] * u, p[i + 1] * u)
            drawPath(line, color, style = stroke)
        }
        fun rect(x: Int, y: Int, w: Int, h: Int) {
            drawRoundRect(color, Offset(x*u,y*u), Size(w*u,h*u), CornerRadius(2*u), style = stroke)
        }
        when (label) {
            "뒤로" -> { path(12,5,5,12,12,19); path(5,12,20,12) }
            "더보기" -> listOf(5f, 12f, 19f).forEach { drawCircle(color, 2.2f*u, Offset(12*u, it*u)) }
            "상세 보기" -> {
                path(18,10,18,7,13,2,4,2,4,21,11,21)
                drawCircle(color, 4*u, Offset(15*u,15*u), style = stroke)
                path(18,18,22,22)
            }
            "진행 현황" -> { rect(3,3,18,18); path(8,16,8,12); path(12,16,12,7); path(16,16,16,10) }
            "수정하기" -> { path(3,21,4,16,17,3,20,3,21,6,8,20,3,21); path(14,6,18,10) }
            "잠시 쉬어가기" -> { rect(2,8,15,13); path(17,9,22,9,22,15,17,15); for (i in 6..14 step 4) path(i,3,i,5) }
            "루틴 끝내기" -> { path(8,2,16,2,22,8,22,16,16,22,8,22,2,16,2,8,8,2); path(9,9,15,15); path(9,15,15,9) }
            "다시 시작하기" -> path(6,3,20,12,6,21,6,3)
            "삭제하기" -> { rect(5,5,14,16); path(3,5,21,5); path(10,2,14,2); path(10,9,10,17); path(14,9,14,17) }
            else -> { rect(4,3,16,18); path(9,3,9,21); path(4,17,20,17) }
        }
    }
}

@Composable
private fun RoutineInformation(
    routine: Routine,
    today: LocalDate,
    dates: Set<LocalDate>,
    onChange: (Routine) -> Unit,
    onEdit: () -> Unit,
    onTab: (Int) -> Unit,
) {
    val status = timelineLabels[timelineStatus(routine.start, routine.end, routine.status, today)].orEmpty()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(Modifier.fillMaxWidth().background(card).padding(horizontal = 16.dp, vertical = 24.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Text(status, Modifier.background(routine.tint, RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 3.dp),
                        color = Color(0xFF161819), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text(routine.title, Modifier.padding(top = 8.dp, bottom = 20.dp), fontSize = 19.sp, color = routine.tint, fontWeight = FontWeight.SemiBold)
                }
                Box(Modifier.size(36.dp).clip(CircleShape).background(ink).clickable(role = Role.Button, onClick = onEdit), contentAlignment = Alignment.Center) {
                    RoutineIcon("수정하기", card)
                }
            }
            val period = routine.start.replace('-', '.') + "~" + routine.end.ifBlank { status }.replace('-', '.')
            listOf("반복 주기 및 시간" to listOf(routine.frequencyLabel(), routine.time).filter { it.isNotBlank() }.joinToString(" · "),
                "진행 기간" to period, "태그" to routine.tag.ifBlank { "태그 없음" }).forEach { (label, value) ->
                val tag = label == "태그"
                Row(Modifier.fillMaxWidth().heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f), color = ink.copy(.8f), fontSize = 14.sp)
                    Text(value, if (tag) Modifier.border(1.dp, routine.tint, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp) else Modifier,
                        color = if (tag) routine.tint else ink, fontSize = if (tag) 12.sp else 15.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Text("메모", Modifier.padding(top = 13.dp, bottom = 7.dp), color = ink.copy(.8f), fontSize = 14.sp)
            OutlinedTextField(routine.memo, { onChange(routine.copy(memo = it.take(5000))) },
                Modifier.fillMaxWidth().heightIn(min = 78.dp), minLines = 2, shape = RoundedCornerShape(8.dp),
                placeholder = { Text("이 루틴에 대해 자유롭게 남겨보세요!", fontSize = 14.sp, color = muted) })
        }
        listOf(1, 2).forEach { page ->
            Column(Modifier.fillMaxWidth().background(card).padding(horizontal = 16.dp, vertical = 18.dp)) {
                Row(Modifier.fillMaxWidth().clickable { onTab(page) }.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tabs[page], Modifier.weight(1f), color = ink, fontWeight = FontWeight.SemiBold)
                    Text("전체보기", color = muted, fontSize = 14.sp)
                    Chevron(muted, Modifier.rotate(-90f))
                }
                if (page == 1) TimelineHeatmap(today, dates.associateWith { 1 }, routine.tint, routine, 23)
                else Text(routine.notes[today.toString()].orEmpty().ifBlank { "오늘의 기록을 남겨보세요." },
                    Modifier.fillMaxWidth().clickable { onTab(2) }.padding(vertical = 10.dp), color = muted, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

internal fun Routine.completedUnits(checks: Set<String>, start: LocalDate, until: LocalDate) =
    recordedDates(checks, actualDay = false).filter { it in start..until }.sumOf { forDate(it).goal.toLong() }

@Composable
private fun RoutineProgress(routine: Routine, today: LocalDate, checks: Set<String>, dates: Set<LocalDate>) {
    val start = LocalDate.parse(routine.start)
    val until = minOf(today, routine.end.takeIf { it.isNotBlank() }?.let(LocalDate::parse) ?: today)
    val stats by produceState<TimelineStats?>(null, routine, today, checks) {
        value = withContext(Dispatchers.Default) {
            val schedule = routine.copy(status = "active")
            timelineStats(start, until, checks, routine.completionKey(today)) { date ->
                schedule.timelineKey(date)
            }
        }
    }
    val result = stats ?: return
    val tint = routine.tint
    val daysElapsed = ChronoUnit.DAYS.between(start, until) + 1
    val ratio = if (result.total == 0) 0f else result.done.toFloat() / result.total
    val shape = RoundedCornerShape(9.dp)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(routine.title, color = ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
        Text(if (start > today) "시작까지 ${ChronoUnit.DAYS.between(today, start)}일 남았어요." else "시작한 지 ${daysElapsed.coerceAtLeast(0)}일 됐어요!",
            color = tint, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.weight(2f).background(card, shape).padding(14.dp)) {
                listOf("현재" to result.current, "최장" to result.longest).forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text("$label\n연속 성공", color = ink, fontSize = 14.sp)
                        Text("${value}회", Modifier.padding(top = 20.dp), color = tint, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Column(Modifier.weight(1f).background(card, shape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("최근 진행일", color = ink, fontSize = 13.sp)
                Text(dates.filter { it <= today }.maxOrNull()?.toString() ?: "–", color = muted, fontSize = 12.sp)
                HorizontalDivider(color = line)
                Text("최근 실패일", color = ink, fontSize = 13.sp)
                Text(result.lastMiss?.toString() ?: "–", color = muted, fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth().background(card, shape).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("전체 누적 달성 횟수", color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(24.dp))
                Text("${result.done}회 달성", color = tint, fontSize = 14.sp)
                Text("${result.total - result.done}회 미달성", color = muted, fontSize = 14.sp)
            }
            Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                val track = line
                Canvas(Modifier.fillMaxSize().padding(7.dp)) {
                    val stroke = Stroke(12.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(track, 150f, 240f, false, style = stroke)
                    if (ratio > 0f) drawArc(tint, 150f, 240f * ratio, false, style = stroke)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(ratio * 100).toInt()}%", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = tint)
                    Text("${result.done}/${result.total}", color = muted, fontSize = 12.sp)
                }
            }
        }
        if (routine.goal > 1 || routine.additional.any { it.goal > 1 }) {
            val marked = if (routine.additional.isEmpty()) result.done.toLong() * routine.goal
                else routine.completedUnits(checks, start, until)
            val units = marked + routine.counts.filterKeys {
                val date = runCatching { LocalDate.parse(it) }.getOrNull()
                date != null && (date in start..until || date < start && routine.completionKey(start) == "${routine.id}:$date") &&
                    "${routine.id}:$date" !in checks
            }.values.sumOf { it.toLong() }
            Row(Modifier.fillMaxWidth().background(card, shape).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("지금까지 총", Modifier.weight(1f), color = ink)
                Text("${units}회", fontSize = 26.sp, color = tint)
            }
        }
        Text("루틴 달성 흐름", color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.fillMaxWidth().background(card, shape).padding(12.dp)) {
            TimelineHeatmap(today, dates.associateWith { 1 }, tint, routine, 22)
        }
    }
}

@Composable
private fun RoutineRecords(
    routine: Routine,
    today: LocalDate,
    initial: LocalDate,
    openNote: Boolean,
    checks: Set<String>,
    dates: Set<LocalDate>,
    onChange: (Routine) -> Unit,
    onToggle: (String, LocalDate) -> Unit,
) {
    val weekStart = LocalSettings.current.weekStart
    var diary by rememberSaveable { mutableStateOf(false) }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(initial)) }
    var picker by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf(initial.takeIf { openNote }) }
    val rows = remember(month, weekStart) { timelineMonth(month, weekStart) }
    val tint = routine.tint
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("짧은 기록", "다이어리").forEachIndexed { i, label ->
                val active = diary == (i == 1)
                Text(label, Modifier.clip(RoundedCornerShape(8.dp)).background(if (active) ink else card)
                    .clickable(role = Role.Tab) { diary = i == 1 }.padding(horizontal = 16.dp, vertical = 7.dp),
                    color = if (active) paper else muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(Modifier.fillMaxWidth().background(card, RoundedCornerShape(8.dp))) {
            Row(Modifier.fillMaxWidth().height(68.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val previous = month > YearMonth.of(1, 1)
                val next = month < maxOf(YearMonth.from(today), YearMonth.from(initial))
                IconButton({ month = month.minusMonths(1) }, Modifier.semantics { contentDescription = "이전 달" }, enabled = previous) {
                    Chevron(if (previous) ink else muted, Modifier.rotate(90f))
                }
                Row(Modifier.clickable { picker = true }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${month.year}년 ${month.monthValue}월", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                    Chevron(ink, Modifier.padding(start = 6.dp))
                }
                IconButton({ month = month.plusMonths(1) }, Modifier.semantics { contentDescription = "다음 달" }, enabled = next) {
                    Chevron(if (next) ink else muted, Modifier.rotate(-90f))
                }
            }
            if (diary) {
                val entries = routine.notes.toSortedMap(reverseOrder()).filterKeys { it.startsWith("$month-") }
                TextButton({ selected = today }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("오늘 기록 남기기", color = tint) }
                if (entries.isEmpty()) Text("이 달에 남긴 기록이 없어요.", Modifier.padding(16.dp), color = muted)
                entries.forEach { (date, text) ->
                    HorizontalDivider(color = line)
                    Column(Modifier.fillMaxWidth().clickable { selected = LocalDate.parse(date) }.padding(16.dp)) {
                        Text(date.replace('-', '.'), color = tint, fontSize = 14.sp)
                        Text(text, Modifier.padding(top = 8.dp), color = ink)
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(7) { i ->
                        Text(days[(weekStart - 1 + i) % 7], Modifier.weight(1f), textAlign = TextAlign.Center, color = ink.copy(.65f), fontSize = 14.sp)
                    }
                }
                rows.forEach { week ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        week.forEach { date ->
                            if (date == null) Spacer(Modifier.weight(1f))
                            else {
                                val fill = when {
                                    date in dates -> tint
                                    date <= today && routine.occursOn(date) -> muted.copy(.5f)
                                    else -> Color.Transparent
                                }
                                val outline = if (date == today) Modifier.border(1.5.dp, tint, CircleShape) else Modifier
                                Box(Modifier.weight(1f).height(64.dp).clickable(enabled = date <= today, role = Role.Button) { selected = date },
                                    contentAlignment = Alignment.Center) {
                                    Box(Modifier.size(44.dp).then(outline).padding(3.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
                                        Text(date.dayOfMonth.toString(), color = if (date in dates) Color(0xFF161819) else ink, fontSize = 13.sp)
                                    }
                                    if (routine.notes.containsKey(date.toString())) Box(Modifier.align(Alignment.BottomCenter)
                                        .padding(bottom = 2.dp).size(5.dp).background(tint, CircleShape))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height((24 + (6 - rows.size) * 64).dp))
            }
        }
    }
    if (picker) TodoCalendarDialog(month.atDay(1), { picker = false }, {
        month = minOf(YearMonth.from(it), maxOf(YearMonth.from(today), YearMonth.from(initial)))
        picker = false
    })
    selected?.let { date ->
        val key = date.toString()
        val due = routine.lastDue(date) ?: date
        val completion = routine.completionKey(due)
        val period = completion.substringAfter(':')
        val done = completion in checks
        val previousNote = routine.notes[key].orEmpty()
        var note by rememberSaveable(key) { mutableStateOf(previousNote) }
        val target = routine.forDate(due).goal
        val previous = if (done) target else (routine.counts[period] ?: 0).coerceIn(0, target - 1)
        var count by rememberSaveable(key) { mutableIntStateOf(previous) }
        AlertDialog(onDismissRequest = { selected = null }, containerColor = card,
            title = { Text("${date.monthValue}월 ${date.dayOfMonth}일 기록", color = ink, fontSize = 19.sp) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (date <= today && (routine.listDue(date, today, checks) != null || done && date in dates)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("완료", Modifier.weight(1f), color = ink)
                            if (target > 1) {
                                TextButton(onClick = { count-- }, enabled = count > 0) { Text("−") }
                                Text("$count / ${target}", color = ink)
                                TextButton(onClick = { count++ }, enabled = count < target) { Text("+") }
                            } else Switch(count > 0, onCheckedChange = { count = if (it) 1 else 0 })
                        }
                    }
                    OutlinedTextField(note, { note = it.take(5000) }, Modifier.fillMaxWidth(), minLines = 3,
                        placeholder = { Text("기록을 남겨보세요.") })
                }
            },
            confirmButton = { TextButton(onClick = {
                val notes = if (note.isBlank()) routine.notes - key else routine.notes + (key to note)
                val counts = when {
                    count == previous -> routine.counts
                    count == 0 || count == target -> routine.counts - period
                    else -> routine.counts + (period to count)
                }
                if (notes != routine.notes || counts != routine.counts) onChange(routine.copy(notes = notes, counts = counts))
                if (count != previous && done != (count == target)) onToggle(completion, date)
                selected = null
            }) { Text("저장") } },
            dismissButton = { TextButton(onClick = { selected = null }) { Text("취소") } })
    }
}
