package com.example.myroutine

import android.os.Bundle
import android.app.DatePickerDialog
import android.content.Intent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.DayOfWeek.MONDAY
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.format.DateTimeFormatter
import java.util.UUID

private val ink = Color(0xFFECECEE)
private val accent = Color(0xFFEA5C40)
private val paper = Color(0xFF111517)
private val card = Color(0xFF1D2124)
private val muted = Color(0xFF747982)
private val line = Color(0xFF2E3236)
private val days = listOf("월", "화", "수", "목", "금", "토", "일")
private val firstBrowseWeek = LocalDate.of(1, 1, 1)
private val browseDayCount = ChronoUnit.DAYS.between(firstBrowseWeek, LocalDate.of(9999, 12, 31)).toInt() + 1

private fun weekIndex(date: LocalDate): Int = ChronoUnit.WEEKS.between(firstBrowseWeek, date).toInt()
private val routineColors = listOf(0xFFEA5C40, 0xFF34B4E5, 0xFF35A995, 0xFFFFBD20, 0xFFDF82AE, 0xFF9278D9,
    0xFF9CDCCA, 0xFFB4C7FF, 0xFFF2B6D2, 0xFFB8D99B, 0xFFCFB8F2, 0xFF9DD9F4, 0xFFF5D38B, 0xFFA2DED4,
    0xFFE6B4E8, 0xFFC7DCA3, 0xFFB9BDF5, 0xFFF1BFAC, 0xFF9BC6E5, 0xFFDFD494, 0xFFBDD2C4, 0xFFE6AFC0)
private data class Routine(val id: String, val title: String, val dayMask: Int, val repeat: String = "daily", val start: String = LocalDate.now().toString(), val mode: String = "fixed", val choice: Int = 0, val color: Int = 0) {
    fun occursOn(date: LocalDate): Boolean {
        val first = LocalDate.parse(start)
        if (date.isBefore(first)) return false
        return when (repeat) {
            "weekly" -> mode == "any" || dayMask and (1 shl (date.dayOfWeek.value - 1)) != 0
            "monthly" -> when (mode) { "any" -> true; "week" -> (date.dayOfMonth - 1) / 7 + 1 == choice; else -> date.dayOfMonth == (if (choice == 0) first.dayOfMonth else choice) }
            "yearly" -> mode == "any" || date.monthValue == (if (choice == 0) first.monthValue else choice)
            else -> true
        }
    }
}
internal data class Todo(
    val id: String,
    val title: String,
    val date: String,
    val memo: String = "",
    val time: String = "",
    val group: String = "",
    val dateAssigned: Boolean = false,
) {
    val key get() = "todo:$id"

    fun effectiveDate(today: LocalDate, checked: Boolean): LocalDate {
        val scheduled = LocalDate.parse(date)
        return if (checked) scheduled else maxOf(scheduled, today)
    }
}

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("routines", MODE_PRIVATE) }
    private val routines = mutableStateListOf<Routine>()
    private val completed = mutableStateListOf<String>()
    private val todos = mutableStateListOf<Todo>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.BLACK)
        )
        load()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = accent, background = paper, surface = card)) {
                var tab by remember { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().background(if (tab == 3) card else paper).statusBarsPadding().displayCutoutPadding().navigationBarsPadding()) {
                    Box(Modifier.weight(1f)) {
                        when (tab) {
                            0 -> RoutineScreen()
                            1 -> TodoListScreen()
                            2 -> TimelineScreen { tab = 1 }
                            else -> ProfileScreen()
                        }
                    }
                    BackHandler(tab != 0) { tab = 0 }
                    Row(Modifier.fillMaxWidth().height(62.dp).background(card), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                        listOf(0 to "홈", 1 to "할일목록", 2 to "타임라인", 3 to "내정보").forEach { (index, label) ->
                            Column(Modifier.weight(1f).clickable { tab = index }, horizontalAlignment = Alignment.CenterHorizontally) {
                                TabIcon(index, if (tab == index) accent else muted)
                                Text(label, color = if (tab == index) accent else Color.Gray, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun load() {
        runCatching {
            val rows = JSONArray(prefs.getString("items", "[]"))
            repeat(rows.length()) { i ->
                val row = rows.getJSONObject(i)
                routines.add(Routine(row.getString("id"), row.getString("title"), row.getInt("days"), row.optString("repeat", "weekly"), row.optString("start", "1970-01-01"), row.optString("mode", "fixed"), row.optInt("choice"), row.optInt("color")))
            }
            val checks = JSONArray(prefs.getString("checks", "[]"))
            repeat(checks.length()) { i -> completed.add(checks.getString(i)) }
            val tasks = JSONArray(prefs.getString("todos", "[]"))
            repeat(tasks.length()) { i ->
                val row = tasks.getJSONObject(i)
                todos.add(Todo(row.getString("id"), row.getString("title"), row.getString("date"), row.optString("memo"), row.optString("time"), row.optString("group"), row.optBoolean("dateAssigned")))
            }
        }
    }

    private fun save() {
        val rows = JSONArray()
        routines.forEach { rows.put(JSONObject().put("id", it.id).put("title", it.title).put("days", it.dayMask).put("repeat", it.repeat).put("start", it.start).put("mode", it.mode).put("choice", it.choice).put("color", it.color)) }
        val checks = JSONArray()
        completed.forEach { checks.put(it) }
        val tasks = JSONArray()
        todos.forEach { tasks.put(JSONObject().put("id", it.id).put("title", it.title).put("date", it.date).put("memo", it.memo).put("time", it.time).put("group", it.group).put("dateAssigned", it.dateAssigned)) }
        prefs.edit().putString("items", rows.toString()).putString("checks", checks.toString()).putString("todos", tasks.toString()).apply()
        val manager = AppWidgetManager.getInstance(this)
        val ids = manager.getAppWidgetIds(ComponentName(this, RoutineWidget::class.java))
        if (ids.isNotEmpty()) RoutineWidget().onUpdate(this, manager, ids)
    }

    @Composable
    private fun RoutineScreen() {
        var today by remember { mutableStateOf(LocalDate.now()) }
        var selectedDate by rememberSaveable { mutableStateOf(today) }
        val weekScroll = rememberLazyListState(weekIndex(today) * days.size)
        val screenScroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        fun selectDate(date: LocalDate, revealWeek: Boolean = false) {
            if (date < firstBrowseWeek || date.year > 9999) return
            selectedDate = date
            if (revealWeek) weekScroll.requestScrollToItem(weekIndex(date) * days.size)
            scope.launch { screenScroll.scrollTo(0) }
        }
        LaunchedEffect(Unit) {
            while (true) {
                val current = LocalDate.now()
                if (current != today) {
                    if (selectedDate == today) {
                        selectedDate = current
                        if (!weekScroll.isScrollInProgress &&
                            weekScroll.firstVisibleItemIndex == weekIndex(today) * days.size &&
                            weekScroll.firstVisibleItemScrollOffset == 0 &&
                            weekIndex(current) != weekIndex(today)
                        ) weekScroll.requestScrollToItem(weekIndex(current) * days.size)
                    }
                    today = current
                }
                delay(1000)
            }
        }
        val flexible = routines.filter { it.repeat != "daily" && it.mode == "any" && it.occursOn(selectedDate) }
        val shown = routines.filter { it !in flexible && it.occursOn(selectedDate) }
            .sortedBy { "${it.id}:$selectedDate" in completed }
        val done = shown.count { "${it.id}:$selectedDate" in completed }
        val dayTodos = todos.filter { it.effectiveDate(today, it.key in completed) == selectedDate }
        val doneTodos = dayTodos.count { "todo:${it.id}" in completed }
        var detailId by remember { mutableStateOf<String?>(null) }
        var calendarDate by remember { mutableStateOf<LocalDate?>(null) }
        var addingTodo by remember { mutableStateOf(intent?.getBooleanExtra("add_todo", false) == true) }
        val todoFocus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        var todoTitle by remember { mutableStateOf("") }
        var editing by remember { mutableStateOf<Routine?>(null) }
        var editorOpen by remember { mutableStateOf(false) }
        var deleting by remember { mutableStateOf<Routine?>(null) }

        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().background(paper).verticalScroll(screenScroll).padding(16.dp)) {
            Row(Modifier.fillMaxWidth().height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.clickable(role = Role.Button) { calendarDate = selectedDate }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${selectedDate.year}년 ${selectedDate.monthValue}월", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = ink)
                    Chevron(ink)
                }
            }
            LazyRow(Modifier.fillMaxWidth(), state = weekScroll) {
                items(browseDayCount) { index ->
                    val date = firstBrowseWeek.plusDays(index.toLong())
                    val label = days[index % days.size]
                    val selected = date == selectedDate
                    val progress = dayProgress(date, today)
                    Column(Modifier.fillParentMaxWidth(1f / days.size).padding(horizontal = 2.dp).clip(RoundedCornerShape(26.dp))
                        .background(if (selected) accent else paper).clickable { selectDate(date) }
                        .padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(5.dp))
                        Box(Modifier.widthIn(max = 40.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
                            Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                                val stroke = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round)
                                val inset = Offset(stroke.width / 2, stroke.width / 2)
                                val bounds = Size(size.width - stroke.width, size.height - stroke.width)
                                if (selected || date <= today) drawCircle(if (selected) Color.White.copy(alpha = .20f) else card, radius = bounds.minDimension / 2, style = stroke)
                                if (date <= today && progress >= 1f) {
                                    drawCircle(if (selected) Color(0xFFFFC4A4) else accent, radius = bounds.minDimension / 2, style = stroke)
                                } else if (date <= today && progress > 0f) {
                                    drawArc(if (selected) Color(0xFFFFC4A4) else accent, -90f, progress * 360f, false, inset, bounds, style = stroke)
                                }
                            }
                            Text(date.dayOfMonth.toString(), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(17.dp))
            var expanded by remember { mutableStateOf(true) }
            var filter by remember { mutableIntStateOf(0) }
            val dateLabel = if (selectedDate == today) "오늘의" else "${selectedDate.monthValue}월 ${selectedDate.dayOfMonth}일"
            SectionCard {
                SectionTitle("✅ $dateLabel 할 일", "$doneTodos/${dayTodos.size}", expanded) { expanded = !expanded }
                if (expanded) {
                    ChecklistRow("+ 할 일 추가", false, muted, { todoTitle = ""; addingTodo = true })
                    dayTodos.forEach { todo ->
                        HorizontalDivider(color = line)
                        ChecklistRow(todo.title, todo.key in completed, accent, {
                            if (todo.key !in completed && todo.date != selectedDate.toString()) {
                                replaceTodo(todo.copy(date = selectedDate.toString()), persist = false)
                            }
                            toggle(todo.key)
                        }, "할 일 상세", todo.time) { detailId = todo.id }
                    }
                }
            }
            val flexibleKeys = flexible.associateWith { it.completionKey(selectedDate) }
            val total = shown.size + flexible.size
            val flexibleDone = flexibleKeys.values.count { it in completed }
            val totalDone = done + flexibleDone
            Spacer(Modifier.height(26.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("전체 $total", "미완료 ${total - totalDone}", "완료 $totalDone").forEachIndexed { index, label ->
                    StatusPill(label, filter == index) { filter = index }
                }
            }
            Spacer(Modifier.height(17.dp))
            val matchesFilter: (String) -> Boolean = { key -> filter == 0 || ((key in completed) == (filter == 2)) }
            val visibleFlexible = flexibleKeys.filterValues(matchesFilter)
            if (visibleFlexible.isNotEmpty()) {
                SectionCard {
                    SectionTitle("🗓️ 꼭 오늘이 아니어도 돼요", "$flexibleDone/${flexible.size}")
                    visibleFlexible.entries.forEachIndexed { index, (habit, key) ->
                        if (index > 0) HorizontalDivider(color = line)
                        val remainingDays = habit.remainingDays(selectedDate)
                        val deadline = if (remainingDays == 0L) "D-Day" else "D-$remainingDays"
                        ChecklistRow(habit.title, key in completed, habit.tint, { toggle(key) },
                            "수정", deadline = deadline) { editing = habit; editorOpen = true }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            SectionCard {
                SectionTitle("🔥 $dateLabel 루틴", "$done/${shown.size}")
                if (shown.isEmpty() && filter == 0) ChecklistRow("+ 루틴 추가", false, muted, { editing = null; editorOpen = true })
                shown.filter { matchesFilter("${it.id}:$selectedDate") }.forEachIndexed { index, habit ->
                    if (index > 0) HorizontalDivider(color = line)
                    val key = "${habit.id}:$selectedDate"
                    ChecklistRow(habit.title, key in completed, habit.tint, { toggle(key) }, "수정") { editing = habit; editorOpen = true }
                }
            }
            Spacer(Modifier.height(85.dp))
        }
        AddButton(Modifier.align(Alignment.BottomEnd)) { editing = null; editorOpen = true }
        }

        calendarDate?.let { date ->
            TodoCalendarDialog(date, onDismiss = { calendarDate = null }, onConfirm = {
                selectDate(it, revealWeek = true)
                calendarDate = null
            }, progress = { dayProgress(it, today) })
        }
        TodoDetails(detailId, today) { detailId = null }

        if (addingTodo) AlertDialog(onDismissRequest = { addingTodo = false }, title = { Text("할 일 추가") }, text = {
            Column {
                Text("${selectedDate.year}년 ${selectedDate.monthValue}월 ${selectedDate.dayOfMonth}일  📅", Modifier.clickable {
                    DatePickerDialog(this@MainActivity, { _, year, month, day ->
                        selectDate(LocalDate.of(year, month + 1, day), revealWeek = true)
                    }, selectedDate.year, selectedDate.monthValue - 1, selectedDate.dayOfMonth).show()
                })
                OutlinedTextField(todoTitle, { todoTitle = it }, Modifier.focusRequester(todoFocus), label = { Text("할 일") }, singleLine = true)
                LaunchedEffect(Unit) { todoFocus.requestFocus(); keyboard?.show() }
            }
        }, confirmButton = { TextButton(enabled = todoTitle.isNotBlank(), onClick = {
            todos.add(Todo(UUID.randomUUID().toString(), todoTitle.trim(), selectedDate.toString(), dateAssigned = selectedDate != today)); save(); addingTodo = false
        }) { Text("저장") } }, dismissButton = { TextButton(onClick = { addingTodo = false }) { Text("취소") } })

        if (editorOpen) {
            var title by remember(editing, editorOpen) { mutableStateOf(editing?.title ?: "") }
            var mask by remember(editing, editorOpen) { mutableIntStateOf(editing?.dayMask ?: 127) }
            var repeatType by remember(editing, editorOpen) { mutableStateOf(editing?.repeat ?: "daily") }
            var startDate by remember(editing, editorOpen) { mutableStateOf(editing?.start ?: selectedDate.toString()) }
            var mode by remember(editing, editorOpen) { mutableStateOf(editing?.mode ?: "fixed") }
            var choice by remember(editing, editorOpen) { mutableIntStateOf(editing?.choice ?: 0) }
            var color by remember(editing, editorOpen) { mutableIntStateOf(editing?.color ?: nextRoutineColor()) }
            Dialog(onDismissRequest = { editorOpen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                Column(Modifier.fillMaxSize().background(card).verticalScroll(rememberScrollState()).padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("‹", Modifier.clickable { editorOpen = false }.padding(end = 90.dp), color = ink, fontSize = 32.sp)
                        Text(if (editing == null) "루틴 추가" else "루틴 수정", color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(48.dp))
                    Text("루틴 *", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), placeholder = { Text("책 읽기, 5km 러닝 등") }, singleLine = true)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { routineColors.forEachIndexed { index, value ->
                        Box(Modifier.size(34.dp).background(Color(value.toInt()), RoundedCornerShape(50)).clickable { color = index }.border(if (color == index) 3.dp else 0.dp, ink, RoundedCornerShape(50)))
                    } }
                    Spacer(Modifier.height(42.dp))
                    Text("목표치 설정  ⓘ                         ×", color = ink, fontSize = 18.sp)
                    Spacer(Modifier.height(50.dp))
                    Text("반복 주기", color = ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("주기", Modifier.padding(top = 25.dp), color = ink)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("매일" to "daily", "주" to "weekly", "월" to "monthly", "년" to "yearly").forEach { (label, value) ->
                            FilterChip(selected = repeatType == value, onClick = { repeatType = value; mode = "fixed"; choice = 0 }, label = { Text(label) })
                        }
                    }
                    if (repeatType == "weekly") {
                        Row { listOf("주중 아무때나" to "any", "요일 선택" to "fixed").forEach { (label, value) -> FilterChip(selected = mode == value, onClick = { mode = value }, label = { Text(label) }, modifier = Modifier.padding(end = 8.dp)) } }
                        if (mode == "fixed") {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            listOf("평일만" to 31, "주말만" to 96).forEach { (label, value) ->
                                FilterChip(selected = mask == value, onClick = { mask = value }, label = { Text(label) }, modifier = Modifier.padding(end = 5.dp))
                            }
                            days.forEachIndexed { index, day -> FilterChip(selected = mask and (1 shl index) != 0, onClick = { mask = mask xor (1 shl index) }, label = { Text(day) }, modifier = Modifier.padding(end = 5.dp)) }
                        }
                        }
                    }
                    if (repeatType == "monthly" || repeatType == "yearly") {
                        Row(Modifier.horizontalScroll(rememberScrollState())) { (if (repeatType == "monthly") listOf("월중 아무때나" to "any", "날짜 선택" to "date", "주 선택" to "week") else listOf("연중 아무때나" to "any", "월 선택" to "month")).forEach { (label, value) -> FilterChip(selected = mode == value, onClick = { mode = value }, label = { Text(label) }, modifier = Modifier.padding(end = 8.dp)) } }
                        if (mode == "date" || mode == "week" || mode == "month") {
                            val options = when (mode) { "week" -> (1..5).toList(); "month" -> (1..12).toList(); else -> (1..31).toList() }
                            Row(Modifier.horizontalScroll(rememberScrollState())) { options.forEach { number -> FilterChip(selected = choice == number, onClick = { choice = number }, label = { Text(if (mode == "week") "${number}주" else if (mode == "month") "${number}월" else "${number}일") }, modifier = Modifier.padding(end = 4.dp)) } }
                        }
                    }
                    Spacer(Modifier.height(30.dp))
                    Text("시간 지정                               ×", color = ink, fontSize = 18.sp)
                    Spacer(Modifier.height(25.dp))
                    Text("알림 설정                            없음  ›", color = ink, fontSize = 18.sp)
                    Spacer(Modifier.height(50.dp))
                    Text("태그", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("태그 없음     🌱 건강     운동     관리     공부", color = Color.Gray, modifier = Modifier.padding(top = 20.dp))
                    Spacer(Modifier.height(60.dp))
                    Text("기간 설정", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("시작일 $startDate  📅", color = Color.Gray, modifier = Modifier.padding(top = 20.dp).clickable {
                        val date = LocalDate.parse(startDate)
                        DatePickerDialog(this@MainActivity, { _, year, month, day -> startDate = LocalDate.of(year, month + 1, day).toString() }, date.year, date.monthValue - 1, date.dayOfMonth).show()
                    })
                    if (editing != null) TextButton(onClick = { deleting = editing; editorOpen = false }) { Text("루틴 삭제", color = Color.Red) }
                    Button(enabled = title.isNotBlank() && (repeatType != "weekly" || mode != "fixed" || mask != 0) && (mode !in listOf("date", "week", "month") || choice != 0), onClick = {
                        val item = Routine(editing?.id ?: UUID.randomUUID().toString(), title.trim(), mask, repeatType, startDate, mode, choice, color)
                        val index = routines.indexOfFirst { it.id == item.id }
                        if (index < 0) routines.add(item) else routines[index] = item
                        save(); editorOpen = false
                    }, modifier = Modifier.fillMaxWidth()) { Text("저장") }
                }
            }
        }
        deleting?.let { item ->
            AlertDialog(
                onDismissRequest = { deleting = null },
                title = { Text("루틴을 삭제할까요?") },
                text = { Text("${item.title}의 완료 기록도 삭제됩니다.") },
                confirmButton = {
                    TextButton(onClick = {
                        routines.removeAll { it.id == item.id }
                        completed.removeAll { it.startsWith("${item.id}:") }
                        save()
                        deleting = null
                    }) { Text("삭제", color = Color(0xFFBD3D48)) }
                },
                dismissButton = { TextButton(onClick = { deleting = null }) { Text("취소") } }
            )
        }
    }

    @Composable
    private fun TimelineScreen(openSuggestions: () -> Unit) {
        var status by remember { mutableStateOf("진행 중") }
        var editing by remember { mutableStateOf(false) }
        var title by remember { mutableStateOf("") }
        var mask by remember { mutableIntStateOf(127) }

        var month by remember { mutableStateOf(YearMonth.now()) }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(15.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("타임라인", Modifier.weight(1f), color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("▣", Modifier.clickable {
                        DatePickerDialog(this@MainActivity, { _, year, selectedMonth, _ ->
                            month = YearMonth.of(year, selectedMonth + 1)
                        }, month.year, month.monthValue - 1, 1).show()
                    }.padding(8.dp), color = ink, fontSize = 22.sp)
                    Text("♧", Modifier.clickable(onClick = openSuggestions).padding(start = 12.dp), color = ink, fontSize = 23.sp)
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("진행 중", "휴식 중", "종료됨").forEach { label ->
                        StatusPill("$label ${if (label == "진행 중") routines.size else 0}", status == label) { status = label }
                    }
                    Spacer(Modifier.weight(1f))
                    Text("태그 관리", color = Color.Gray, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).background(card, RoundedCornerShape(14.dp)).padding(12.dp)) {
                    repeat(7) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(22) { col ->
                                val date = LocalDate.now().minusDays((153 - row * 22 - col).toLong())
                                val count = routines.count { routine ->
                                    val period = when (routine.repeat) {
                                        "weekly" -> date.with(java.time.DayOfWeek.MONDAY)
                                        "monthly" -> date.withDayOfMonth(1)
                                        "yearly" -> date.withDayOfYear(1)
                                        else -> date
                                    }
                                    "${routine.id}:${if (routine.mode == "any" && routine.repeat != "daily") period else date}" in completed
                                }
                                Box(Modifier.weight(1f).aspectRatio(1f).padding(bottom = 3.dp).background(if (count > 0) accent.copy(alpha = (0.35f + count * 0.15f).coerceAtMost(1f)) else Color(0xFF303438), RoundedCornerShape(2.dp)).then(if (row == 6 && col == 21) Modifier.border(1.dp, accent, RoundedCornerShape(2.dp)) else Modifier))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(15.dp))
                if (status == "진행 중") {
                    if (routines.isEmpty()) Text("루틴을 추가해 기록을 시작하세요", Modifier.clickable { editing = true }.padding(18.dp), color = Color.Gray)
                    routines.groupBy { if (it.color == 2) "🌱 건강" else "루틴" }.forEach { (group, items) ->
                        Column(Modifier.fillMaxWidth().background(Color(0xFF14181A), RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).padding(horizontal = 16.dp, vertical = 24.dp)) {
                        var groupExpanded by remember(group) { mutableStateOf(true) }
                        Row(Modifier.fillMaxWidth().clickable { groupExpanded = !groupExpanded }, verticalAlignment = Alignment.CenterVertically) {
                            Text("$group  ${items.size}", Modifier.weight(1f), color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(if (groupExpanded) "⌃" else "⌄", color = ink, fontSize = 24.sp)
                        }
                        Spacer(Modifier.height(18.dp))
                        if (groupExpanded) items.chunked(2).forEach { pair ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { item ->
                                    val shape = RoundedCornerShape(14.dp)
                                    Column(Modifier.weight(1f).clip(shape).background(card).border(.5.dp, line, shape).drawBehind {
                                        drawRoundRect(item.tint, topLeft = Offset(0f, 15.dp.toPx()), size = Size(3.dp.toPx(), 34.dp.toPx()),
                                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()))
                                    }.padding(12.dp)) {
                                        Text(when (item.repeat) { "daily" -> "매일"; "monthly" -> "매월"; "yearly" -> "매년"; else -> if (item.mode == "any") "매주" else if (item.dayMask == 31) "평일" else days.filterIndexed { i, _ -> item.dayMask and (1 shl i) != 0 }.joinToString("·") }, color = Color.Gray, fontSize = 11.sp)
                                        Text(item.title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Spacer(Modifier.height(30.dp))
                                        repeat((month.atDay(1).dayOfWeek.value - 1 + month.lengthOfMonth() + 6) / 7) { row ->
                                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                repeat(7) { col ->
                                                    val number = row * 7 + col + 1 - (month.atDay(1).dayOfWeek.value - 1)
                                                    val date = if (number in 1..month.lengthOfMonth()) month.atDay(number) else null
                                                    val period = date?.let { when (item.repeat) { "weekly" -> it.with(java.time.DayOfWeek.MONDAY); "monthly" -> it.withDayOfMonth(1); "yearly" -> it.withDayOfYear(1); else -> it } }
                                                    val done = date != null && "${item.id}:${if (item.mode == "any" && item.repeat != "daily") period else date}" in completed
                                                    Box(Modifier.weight(1f).aspectRatio(1f).background(if (done) Color(routineColors[item.color.coerceIn(routineColors.indices)]) else if (date != null) Color(0xFF303438) else card, RoundedCornerShape(4.dp)).then(if (date == LocalDate.now()) Modifier.border(1.dp, item.tint, RoundedCornerShape(4.dp)) else Modifier), contentAlignment = Alignment.Center) {
                                                        if (date != null) Text("$number", color = if (done) paper else Color.Gray, fontSize = 9.sp)
                                                    }
                                                }
                                            }
                                            Spacer(Modifier.height(2.dp))
                                        }
                                    }
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        }
                    }
                }
            }
            AddButton(Modifier.align(Alignment.BottomEnd)) { editing = true }
        }
        if (editing) AlertDialog(onDismissRequest = { editing = false }, title = { Text("루틴 추가") }, text = {
            Column {
                OutlinedTextField(title, { title = it }, label = { Text("루틴") }, singleLine = true)
                Text("반복 주기", Modifier.padding(top = 16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    days.forEachIndexed { index, day -> FilterChip(selected = mask and (1 shl index) != 0, onClick = { mask = mask xor (1 shl index) }, label = { Text(day) }, modifier = Modifier.padding(end = 4.dp)) }
                }
            }
        }, confirmButton = { TextButton(enabled = title.isNotBlank() && mask != 0, onClick = {
            routines.add(Routine(UUID.randomUUID().toString(), title.trim(), mask, repeat = "weekly", color = nextRoutineColor())); save(); title = ""; editing = false
        }) { Text("저장") } }, dismissButton = { TextButton(onClick = { editing = false }) { Text("취소") } })
    }

    private fun dayProgress(date: LocalDate, today: LocalDate): Float {
        if (date > today) return 0f
        val routineKeys = routines.filter { it.occursOn(date) && (it.mode != "any" || date == today) }
            .map { it.completionKey(date) }
        val keys = routineKeys + todos.filter { it.effectiveDate(today, it.key in completed) == date }.map { it.key }
        return if (keys.isEmpty()) 0f else keys.count { it in completed }.toFloat() / keys.size
    }

    @Composable
    private fun TodoDetails(detailId: String?, today: LocalDate, onDismiss: () -> Unit) {
        todos.firstOrNull { it.id == detailId }?.let { todo ->
            TodoDetailsSheet(
                todo = todo,
                today = today,
                onDismiss = { onDismiss() },
                onChange = { replaceTodo(it) },
                onMove = { date ->
                    replaceTodo(todo.copy(date = date.toString(), dateAssigned = true))
                    onDismiss()
                },
                onDelete = {
                    todos.remove(todo)
                    completed.remove(todo.key)
                    save()
                    onDismiss()
                }
            )
        }

    }

    @Composable private fun TodoListScreen() {
        var today by remember { mutableStateOf(LocalDate.now()) }
        var detailId by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            while (true) {
                today = LocalDate.now()
                delay(1000)
            }
        }
        val groups = todos.filterNot { it.key in completed }.groupBy { it.effectiveDate(today, false) }.toSortedMap()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("할일목록", color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
            if (groups.isEmpty()) item { Text("미완료 할 일이 없어요", color = Color.Gray) }
            groups.forEach { (date, tasks) ->
                item(key = date.toString()) {
                    val day = "${date.monthValue}월 ${date.dayOfMonth}일 (${days[date.dayOfWeek.value - 1]})"
                    Text(if (date == today) "오늘 · $day" else "${date.year}년 $day",
                        color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                items(tasks, key = { it.id }) { todo ->
                    SectionCard {
                        ChecklistRow(todo.title, false, accent, {
                            if (todo.date != date.toString()) {
                                replaceTodo(todo.copy(date = date.toString()), persist = false)
                            }
                            toggle(todo.key)
                        }, "할 일 상세", todo.time) { detailId = todo.id }
                    }
                }
            }
        }
        TodoDetails(detailId, today) { detailId = null }
    }

    @Composable private fun ProfileScreen() {
        Column(Modifier.fillMaxSize().background(card).verticalScroll(rememberScrollState())) {
            Text("내 정보", Modifier.padding(start = 20.dp, top = 12.dp), color = ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Column(Modifier.padding(horizontal = 23.dp, vertical = 32.dp)) {
                Text("나의 루틴", color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("로컬 프로필", color = muted, fontSize = 15.sp)
            }
            HorizontalDivider(thickness = 4.dp, color = paper)
            listOf("알림 설정", "화면 설정", "시간 및 요일 설정", "루틴 및 할 일 설정", "언어 설정").forEach { label ->
                ProfileRow(label)
            }
            HorizontalDivider(thickness = 4.dp, color = paper)
            ProfileRow("앱 공유하기") {
                val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                    Intent.EXTRA_TEXT, "https://github.com/seojunpark2-dotcom/my-routine-apk/releases/latest"
                )
                startActivity(Intent.createChooser(share, "앱 공유하기"))
            }
            ProfileRow("앱 버전") {
                val version = packageManager.getPackageInfo(packageName, 0).versionName
                android.widget.Toast.makeText(this@MainActivity, version, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Composable
    private fun ProfileRow(label: String, onClick: (() -> Unit)? = null) {
        Row(Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).height(48.dp).padding(horizontal = 23.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = ink, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (onClick != null) Text("›", color = muted, fontSize = 25.sp)
        }
    }

    private fun nextRoutineColor(): Int {
        val counts = routines.groupingBy { it.color }.eachCount()
        val pastels = 6..routineColors.lastIndex
        val leastUsed = pastels.minOf { counts[it] ?: 0 }
        return pastels.filter { (counts[it] ?: 0) == leastUsed }.random()
    }

    private fun replaceTodo(todo: Todo, persist: Boolean = true) {
        val index = todos.indexOfFirst { it.id == todo.id }
        if (index >= 0) {
            todos[index] = todo
            if (persist) save()
        }
    }

    private fun Routine.completionKey(date: LocalDate): String {
        val period = if (mode != "any") date else when (repeat) {
            "weekly" -> date.with(MONDAY)
            "monthly" -> date.withDayOfMonth(1)
            "yearly" -> date.withDayOfYear(1)
            else -> date
        }
        return "$id:$period"
    }

    private fun Routine.remainingDays(date: LocalDate): Long {
        val end = when (repeat) {
            "weekly" -> date.with(MONDAY).plusDays(6)
            "monthly" -> date.withDayOfMonth(date.lengthOfMonth())
            else -> date.withDayOfYear(date.lengthOfYear())
        }
        return ChronoUnit.DAYS.between(date, end)
    }

    private val Routine.tint: Color get() = Color(routineColors[color.coerceIn(routineColors.indices)])

    private fun toggle(key: String) {
        if (!completed.remove(key)) completed.add(key)
        save()
    }

    @Composable
    private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
        val shape = RoundedCornerShape(24.dp)
        Column(Modifier.fillMaxWidth().background(card, shape).border(0.5.dp, line, shape)
            .padding(horizontal = 16.dp, vertical = 8.dp), content = content)
    }

    @Composable
    private fun SectionTitle(title: String, count: String, expanded: Boolean? = null, onClick: () -> Unit = {}) {
        Row(Modifier.fillMaxWidth().then(if (expanded == null) Modifier else Modifier.clickable(onClick = onClick)).heightIn(min = 46.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(count, Modifier.padding(start = 6.dp), color = muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (expanded != null) {
                Spacer(Modifier.weight(1f))
                Chevron(ink, up = expanded)
            }
        }
    }

    @Composable
    private fun StatusPill(label: String, selected: Boolean, onClick: () -> Unit) {
        Text(label, Modifier.clip(RoundedCornerShape(50)).background(if (selected) Color.White else card)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 7.dp),
            color = if (selected) card else muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }

    @Composable
    private fun ChecklistRow(title: String, checked: Boolean, tint: Color, onClick: () -> Unit, action: String? = null, time: String = "", deadline: String? = null, onAction: () -> Unit = {}) {

        val rowAction = if (action == null) Modifier.clickable(onClick = onClick)
            else Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = { onClick() })
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 44.dp).then(rowAction), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(22.dp)) {
                    if (checked) {
                        drawCircle(tint)
                        drawLine(card, Offset(size.width * .25f, size.height * .53f), Offset(size.width * .44f, size.height * .70f), 1.7.dp.toPx(), StrokeCap.Round)
                        drawLine(card, Offset(size.width * .44f, size.height * .70f), Offset(size.width * .76f, size.height * .34f), 1.7.dp.toPx(), StrokeCap.Round)
                    } else {
                        val width = 1.5.dp.toPx()
                        drawCircle(tint, radius = size.minDimension / 2 - width / 2, style = Stroke(width))
                    }
                }
                Text(title, Modifier.padding(start = 12.dp), color = if (checked || action == null) muted else ink,
                    fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None)
            }
            if (time.isNotEmpty()) Text(time, color = muted, fontSize = 11.sp)
            if (deadline != null) {
                Text(deadline, Modifier.background(line, RoundedCornerShape(50))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                    color = Color(0xFFA5AAB1), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            if (action != null) {
                Box(Modifier.size(44.dp).semantics { contentDescription = action }.clickable(role = Role.Button, onClick = onAction),
                    contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(16.dp)) {
                        for (fraction in listOf(.2f, .5f, .8f)) drawCircle(muted, 1.5.dp.toPx(), Offset(center.x, size.height * fraction))
                    }
                }
            }
        }
    }

    @Composable
    private fun AddButton(modifier: Modifier, onClick: () -> Unit) {
        Surface(onClick = onClick, modifier = modifier.padding(end = 18.dp, bottom = 17.dp).size(54.dp),
            color = Color.White, shape = RoundedCornerShape(21.dp), shadowElevation = 4.dp) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(23.dp).semantics { contentDescription = "루틴 추가" }) {
                    val stroke = 3.dp.toPx()
                    drawLine(card, Offset(0f, center.y), Offset(size.width, center.y), stroke, StrokeCap.Round)
                    drawLine(card, Offset(center.x, 0f), Offset(center.x, size.height), stroke, StrokeCap.Round)
                }
            }
        }
    }

    @Composable
    private fun TabIcon(index: Int, color: Color) {
        Canvas(Modifier.size(23.dp)) {
            val unit = size.width
            when (index) {
                0 -> drawPath(Path().apply {
                    moveTo(unit * .5f, 0f)
                    lineTo(unit * .91f, unit * .34f)
                    quadraticTo(unit * .97f, unit * .40f, unit * .97f, unit * .53f)
                    lineTo(unit * .97f, unit * .82f)
                    quadraticTo(unit * .97f, unit * .98f, unit * .81f, unit * .98f)
                    lineTo(unit * .19f, unit * .98f)
                    quadraticTo(unit * .03f, unit * .98f, unit * .03f, unit * .82f)
                    lineTo(unit * .03f, unit * .53f)
                    quadraticTo(unit * .03f, unit * .40f, unit * .09f, unit * .34f)
                    close()
                }, color)
                1 -> {
                    val stroke = 1.8.dp.toPx()
                    for (y in listOf(.29f, .70f)) {
                        drawPath(Path().apply {
                            moveTo(unit * .09f, unit * y)
                            lineTo(unit * .20f, unit * (y + .11f))
                            lineTo(unit * .39f, unit * (y - .08f))
                        }, color, style = Stroke(stroke, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                        drawLine(color, Offset(unit * .56f, unit * y), Offset(unit * .94f, unit * y), stroke, StrokeCap.Round)
                    }
                }
                2 -> {
                    drawRoundRect(color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(unit * .23f))
                    listOf(.28f, .48f, .68f).forEachIndexed { position, y ->
                        drawLine(card, Offset(unit * (.39f - position * .08f), unit * y),
                            Offset(unit * (.78f - position * .08f), unit * y), unit * .095f, StrokeCap.Round)
                    }
                }
                else -> {
                    drawCircle(color, unit * .29f, Offset(unit * .5f, unit * .3f))
                    drawRoundRect(color, Offset(unit * .03f, unit * .55f), Size(unit * .94f, unit * .45f),
                        androidx.compose.ui.geometry.CornerRadius(unit * .24f))
                }
            }
        }
    }
}
