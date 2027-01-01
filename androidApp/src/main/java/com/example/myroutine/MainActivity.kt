package com.example.myroutine

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import android.content.Intent
import android.content.SharedPreferences
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.util.UUID
import org.json.JSONArray
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

internal val LocalSettings = staticCompositionLocalOf { AppSettings() }
internal val ink: Color @Composable get() = MaterialTheme.colorScheme.onBackground
internal val card: Color @Composable get() = MaterialTheme.colorScheme.surface
internal val paper: Color @Composable get() = MaterialTheme.colorScheme.background
internal val muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val line: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant
internal val accent = Color(0xFFED5E40)
internal val days = listOf("월","화","수","목","금","토","일")
internal val routineColors = listOf(0xFFED5E40, 0xFF2AB1E7, 0xFF38A896, 0xFFF7B600, 0xFFEC8FB8, 0xFF8E7BD5,
    0xFF9CDCCA, 0xFFB4C7FF, 0xFFF2B6D2, 0xFFB8D99B, 0xFFCFB8F2, 0xFF9DD9F4, 0xFFF5D38B, 0xFFA2DED4,
    0xFFE6B4E8, 0xFFC7DCA3, 0xFFB9BDF5, 0xFFF1BFAC, 0xFF9BC6E5, 0xFFDFD494, 0xFFBDD2C4, 0xFFE6AFC0,
    0xFFD597C0, 0xFFE5470A, 0xFF228753, 0xFFF9C700, 0xFF1954A2,
    0xFFD5BFDA, 0xFFE64313, 0xFF3E53A0, 0xFF299E8D, 0xFFF5C2AE)

internal fun defaultColorChoices(used: List<Int>): List<Int> {
    val counts = used.groupingBy { it }.eachCount()
    val choices = 1..5
    val least = choices.minOf { counts[it] ?: 0 }
    return choices.filter { (counts[it] ?: 0) == least }
}

class MainActivity : ComponentActivity() {
    private val prefs get() = routinePreferences()
    private var loadedPrefs by mutableStateOf<SharedPreferences?>(null)
    private var loadedEpoch by mutableStateOf("")
    private var widgetRevision by mutableLongStateOf(0L)
    private val epoch get() = googlePrefs.getString("epoch", "").orEmpty()
    private enum class WidgetAction { HOME, ADD_TODO }
    private var widgetAction by mutableStateOf<WidgetAction?>(null)
    private val routines = mutableStateListOf<Routine>()
    private val completed = mutableStateListOf<String>()
    private val todos = mutableStateListOf<Todo>()
    private var selected by mutableStateOf(LocalDate.now())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        var repaired = false
        val initial = runCatching {
            prefs.readRoutineData { original ->
                check(prefs.edit().putString("legacyBackup", original).commit())
                repaired = true
            }
        }.getOrElse {
            android.app.AlertDialog.Builder(this).setTitle("저장된 기록을 열지 못했어요")
                .setMessage("원본을 보호하기 위해 덮어쓰지 않았습니다. 앱을 삭제하지 말고 기존 기록을 보관해 주세요.")
                .setPositiveButton("닫기") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
            return
        }
        loadSession(initial)
        if (repaired) {
            prefs.edit().putRoutineData(initial).apply()
            android.app.AlertDialog.Builder(this).setTitle("이전 루틴의 반복 날짜를 확인해 주세요")
                .setMessage("주차에 날짜가 저장된 루틴을 휴식 중으로 옮겼어요. 원본은 기기에 보관했습니다. 타임라인에서 반복 방식을 확인하고 다시 시작해 주세요.")
                .setPositiveButton("확인", null).show()
        }
        if (savedInstanceState == null) handleWidgetIntent(intent)
        val initialSettings = readSettings()
        selected = java.time.LocalDateTime.now().routineDate(initialSettings)
        setContent {
            var settings by remember { mutableStateOf(initialSettings) }
            val dark = settings.theme == "dark" || settings.theme == "system" && isSystemInDarkTheme()
            val colors = remember(dark) {
                if (dark) darkColorScheme(primary=accent, onPrimary=Color(0xFF17100D),
                    secondaryContainer=Color(0xFF57372F), onSecondaryContainer=Color(0xFFFFDACE),
                    background=Color(0xFF101314), surface=Color(0xFF1E2124),
                    onBackground=Color(0xFFEAEAEC), onSurface=Color(0xFFEAEAEC),
                    onSurfaceVariant=Color(0xFF81868D), outlineVariant=Color(0xFF2C3034))
                else lightColorScheme(primary=Color(0xFFC54227), onPrimary=Color.White,
                    secondaryContainer=Color(0xFFFFDDD4), onSecondaryContainer=Color(0xFF643024),
                    background=Color(0xFFF4F5F7),surface=Color.White,
                    onBackground=Color(0xFF202226), onSurface=Color(0xFF202226),
                    onSurfaceVariant=Color(0xFF646A73),outlineVariant=Color(0xFFE5E7EA))
            }
            DisposableEffect(dark) {
                fun bars(color: Color) = if (dark) SystemBarStyle.dark(color.toArgb())
                    else SystemBarStyle.light(color.toArgb(), android.graphics.Color.BLACK)
                enableEdgeToEdge(bars(Color.Transparent), bars(colors.surface))
                onDispose { }
            }
            CompositionLocalProvider(LocalSettings provides settings, LocalContentColor provides colors.onBackground) {
                MaterialTheme(colorScheme=colors) {
                    val session = syncAccountKey()
                    val revision = preference(prefs) { getLong(WIDGET_REVISION, 0L) }
                    if (loadedEpoch == session && loadedPrefs === prefs && widgetRevision == revision) {
                        GoogleAutoSync(data(), ::acceptSync)
                        key(session) {
                            Content(settings) { settings = it; saveSettings(it); rescheduleRoutineAlerts(data()) }
                        }
                    } else {
                        LaunchedEffect(session, revision) { refreshSession() }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (loadedPrefs != null) {
            refreshSession()
            rescheduleRoutineAlerts(data())
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleWidgetIntent(intent)
    }

    private fun handleWidgetIntent(intent: Intent) {
        widgetAction = when {
            intent.getBooleanExtra("add_todo", false) -> WidgetAction.ADD_TODO
            intent.getBooleanExtra("widget_home", false) -> WidgetAction.HOME
            else -> return
        }
    }

    private fun loadSession(value: RoutineData) {
        loadedPrefs = prefs
        loadedEpoch = epoch
        widgetRevision = prefs.getLong(WIDGET_REVISION, 0L)
        setData(value)
    }

    private fun refreshSession() {
        if (loadedPrefs === prefs && loadedEpoch == epoch && widgetRevision == prefs.getLong(WIDGET_REVISION, 0L)) return
        val fresh = runCatching { readRoutineData() }.getOrElse {
            finish()
            return
        }
        loadSession(fresh)
    }

    private fun acceptSync(value: RoutineData) {
        loadSession(value)
        save()
    }

    private fun data() = RoutineData(routines.toList(), todos.toList(), completed.toSet())
    private fun setData(value: RoutineData) {
        routines.clear(); routines.addAll(value.routines)
        todos.clear(); todos.addAll(value.todos)
        completed.clear(); completed.addAll(value.checks)
    }
    private fun applyData(value: RoutineData) {
        setData(value)
        save()
    }
    private fun save() {
        val target = loadedPrefs ?: return
        if (target !== prefs || loadedEpoch != epoch || widgetRevision != target.getLong(WIDGET_REVISION, 0L)) {
            refreshSession()
            return
        }
        val snapshot = data()
        target.edit().putRoutineData(snapshot).apply()
        rescheduleRoutineAlerts(snapshot)
        refreshWidgets(snapshot)
    }

    @Composable
    private fun Content(settings: AppSettings, onSettings: (AppSettings) -> Unit) {
        var tab by rememberSaveable { mutableIntStateOf(settings.firstTab) }
        val entrySession = loadedEpoch
        var creating by remember { mutableStateOf(false) }
        var stale by remember { mutableStateOf(false) }
        var editor by remember { mutableStateOf<Routine?>(null) }
        var removing by remember { mutableStateOf<Routine?>(null) }
        var sheet by rememberSaveable { mutableStateOf("") }
        var extras by remember { mutableStateOf(readTags()) }
        var detailId by rememberSaveable { mutableStateOf<String?>(null) }
        val snapshot = data()
        val revision = widgetRevision
        fun reorder(move: RowOrder) {
            val applied = snapshot.applyOrderIfCurrent(move, data(), entrySession, epoch,
                loadedPrefs === prefs, revision, prefs.getLong(WIDGET_REVISION, 0L),
                ::refreshSession, ::applyData)
            if (!applied) stale = true
        }
        val today = timelineToday()
        val overlay = editor != null || sheet.isNotEmpty() || (detailId != null && todos.any { it.id == detailId })
        val cancelWidget: (() -> Unit)? = if (widgetAction == null) null else ({ widgetAction = null })
        val openWidget = widgetAction != null && !overlay
        LaunchedEffect(openWidget) {
            if (!openWidget) return@LaunchedEffect
            removing = null
            stale = false
            tab = 0
            selected = today
        }
        var previous by rememberSaveable { mutableStateOf(today) }
        LaunchedEffect(today) {
            if (selected == previous) selected = today
            previous = today
            refreshWidgets(data())
        }
        LaunchedEffect(today, snapshot.todos, snapshot.checks) {
            val current = data()
            val retained = current.withoutExpiredTodos(today)
            if (retained !== current) applyData(retained)
        }
        val tags = (extras + routines.map { it.tag }).filter { it.isNotBlank() }.distinct()
        fun change(item: Routine) {
            val i = routines.indexOfFirst { it.id == item.id }
            if (i >= 0) routines[i] = item else routines.add(item)
            save()
        }
        fun edit(item: Routine?) {
            creating = item == null
            editor = item ?: Routine(UUID.randomUUID().toString(),"",127,
                start=(if (tab == 0) selected else today).toString(),color=nextRoutineColor())
        }
        val holder = rememberSaveableStateHolder()
        BackHandler(tab != 0) { tab = 0 }
        Column(Modifier.fillMaxSize().background(if (tab == 3) card else paper).statusBarsPadding().displayCutoutPadding().navigationBarsPadding()) {
            Box(Modifier.weight(1f)) {
                holder.SaveableStateProvider(tab) {
                    when(tab) {
                        0 -> RoutineHome(snapshot, selected, today, tags, { selected = it },
                            { task ->
                                if (task.belongsToEntry(selected, entrySession, epoch) && loadedPrefs === prefs) {
                                    todos.add(task)
                                    save()
                                }
                            }, { detailId=it }, { edit(null) }, ::edit, { removing=it },
                            ::change, ::toggleRoutine, { task -> toggleTodo(task, today) },
                            { sheet=it }, ::reorder, widgetRequested = openWidget && selected == today,
                            widgetAdd = widgetAction == WidgetAction.ADD_TODO,
                            onWidgetHandled = { widgetAction = null })
                        1 -> TodoListScreen(snapshot, today, ::reorder) { detailId = it }
                        2 -> TimelinePage(snapshot.routines,snapshot.checks,::change,::edit,{ removing=it },::toggleRoutine,{ sheet="tags" })
                        else -> ProfilePage(snapshot,::acceptSync,{ sheet="import" },settings,onSettings,{ sheet="sort" })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(62.dp).background(card), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                listOf(0 to "홈", 1 to "할일목록", 2 to "타임라인", 3 to "내정보").forEach { (index, label) ->
                    Column(Modifier.weight(1f).clickable { tab = index }, horizontalAlignment = Alignment.CenterHorizontally) {
                        TabIcon(index, if (tab == index) accent else muted)
                        Text(label, color = if (tab == index) accent else Color.Gray, fontSize = 12.sp)
                    }
                }
            }
        }
        TodoDetails(detailId, today, cancelWidget) { detailId=null }
        editor?.let { item ->
            RoutineEditor(item, creating, today, tags, snapshot.checks, { draft ->
                val latest = routines.firstOrNull { it.id == item.id }
                val resolved = resolveEdit(if (creating) null else item, draft, latest)
                if (resolved == null || latest != null && resolved.shiftsRecordedPeriod(latest, completed.toSet())) stale = true else change(resolved)
                editor = null
            }, { editor=null }, cancelWidget)
        }
        removing?.let { item ->
            AlertDialog(onDismissRequest={removing=null},title={ Text("루틴을 삭제할까요?") },
                text={Text("${item.title}의 완료 기록도 삭제됩니다.")},
                confirmButton={ TextButton(onClick={
                    if (item !in routines) {
                        stale = true
                        removing = null
                        return@TextButton
                    }
                    routines.removeAll { it.id == item.id }
                    completed.removeAll { it.startsWith("${item.id}:") }
                    save()
                    removing=null
                }) { Text("삭제",color=accent) } },
                dismissButton={ TextButton({ removing=null }) { Text("취소") } })
        }
        when(sheet) {
            "import" -> ImportPage(snapshot, { updated ->
                val applied = applyImportIfCurrent(
                    snapshot, data(), entrySession, epoch, loadedPrefs === prefs,
                    widgetRevision, prefs.getLong(WIDGET_REVISION, 0L),
                ) { applyData(updated) }
                if (!applied) stale = true
                sheet = ""
            }, { sheet = "" }, cancelWidget)
            "tags","sort" -> Organize(sheet=="tags",tags,snapshot.routines,{sheet=""}, cancelWidget) { newTags, original, draft ->
                val rows = resolveOrder(original, draft, routines.toList())
                if (rows == null || loadedPrefs !== prefs || loadedEpoch != epoch) {
                    stale = true
                } else {
                    extras = newTags
                    prefs.edit().putString("tags", JSONArray(newTags).toString()).apply()
                    applyData(data().copy(routines = rows))
                }
                sheet=""
            }
        }
        if (stale) AlertDialog(
            onDismissRequest = { stale = false },
            title = { Text("루틴이 변경되었어요") },
            text = { Text("동기화된 내용을 보호하기 위해 저장하지 않았어요. 최신 목록에서 다시 편집해 주세요.") },
            confirmButton = { TextButton({ stale = false }) { Text("확인") } }
        )
    }
    private fun readTags():List<String> {
        val a = JSONArray(prefs.getString("tags","[]"))
        return List(a.length()) { a.getString(it) }
    }

    @Composable
    private fun TodoDetails(detailId: String?, today: LocalDate, cancelWidget: (() -> Unit)?, onDismiss: () -> Unit) {
        todos.firstOrNull { it.id == detailId }?.let { todo ->
            TodoDetailsSheet(
                todo = todo,
                today = today,
                cancelWidget = cancelWidget,
                onDismiss = { onDismiss() },
                onChange = { replaceTodo(it) },
                onMove = { date ->
                    applyData(data().moveTodo(todo, date))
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

    @Composable private fun TodoListScreen(snapshot: RoutineData, today: LocalDate, reorder: (RowOrder) -> Unit,
                                          showTodo: (String) -> Unit) {
        val groups = snapshot.todoGroups(today)
        LazyTaskList(groups, snapshot, reorder, header = {
            item { Text("할일목록", color = ink, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
            if (groups.isEmpty()) item { Text("할 일이 없어요", color = Color.Gray) }
        }, dayHeader = { date ->
            val day = "${date.monthValue}월 ${date.dayOfMonth}일 (${days[date.dayOfWeek.value - 1]})"
            Text(if (date == today) "오늘 · $day" else "${date.year}년 $day",
                color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }) { _, todo ->
            SectionCard {
                ChecklistRow(todo.title, todo.key in snapshot.checks, accent, { toggleTodo(todo, today) },
                    "할 일 상세", clockText(todo.time)) { showTodo(todo.id) }
            }
        }
    }
    private fun nextRoutineColor() = defaultColorChoices(routines.map { it.color }).random()

    private fun replaceTodo(todo: Todo, persist: Boolean = true) {
        val index = todos.indexOfFirst { it.id == todo.id }
        if (index >= 0) {
            todos[index] = todo
            if (persist) save()
        }
    }

    private fun toggleRoutine(key: String, day: LocalDate) {
        applyData(data().setRoutineChecked(key, day, key !in completed))
    }

    private fun toggleTodo(todo: Todo, today: LocalDate) {
        if (todo !in todos) return
        if (!completed.remove(todo.key)) {
            replaceTodo(todo.completedOn(today), persist = false)
            completed.add(todo.key)
        }
        save()
    }

    @Composable
    private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
        val shape = RoundedCornerShape(24.dp)
        Column(Modifier.fillMaxWidth().background(card, shape).border(0.5.dp, line, shape)
            .padding(horizontal = 16.dp, vertical = 8.dp), content = content)
    }
    @Composable
    private fun ChecklistRow(title: String, checked: Boolean, tint: Color, onClick: () -> Unit, action: String? = null, time: String = "", deadline: String? = null, onAction: () -> Unit = {}) {

        val dots = muted
        val canvasColor = card
        val rowAction = if (action == null) Modifier.clickable(onClick = onClick)
            else Modifier.toggleable(checked, role = Role.Checkbox, onValueChange = { onClick() })
        Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 44.dp).then(rowAction), verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.size(22.dp)) {
                    if (checked) {
                        drawCircle(tint)
                        drawLine(canvasColor, Offset(size.width * .25f, size.height * .53f), Offset(size.width * .44f, size.height * .70f), 1.7.dp.toPx(), StrokeCap.Round)
                        drawLine(canvasColor, Offset(size.width * .44f, size.height * .70f), Offset(size.width * .76f, size.height * .34f), 1.7.dp.toPx(), StrokeCap.Round)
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
                        for (fraction in listOf(.2f, .5f, .8f)) drawCircle(dots, 1.5.dp.toPx(), Offset(center.x, size.height * fraction))
                    }
                }
            }
        }
    }

    @Composable
    private fun TabIcon(index: Int, color: Color) {
        val base = card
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
                        drawLine(base, Offset(unit * (.39f - position * .08f), unit * y),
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
