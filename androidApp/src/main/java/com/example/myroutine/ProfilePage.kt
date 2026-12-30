package com.example.myroutine

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val themes = linkedMapOf("system" to "자동", "light" to "라이트", "dark" to "다크")
private val tabs = listOf("홈", "할일목록", "타임라인", "내정보")
private val weekdays = listOf("월요일", "화요일", "수요일", "목요일", "금요일", "토요일", "일요일")
private const val NOTICES = "알림 설정"
private const val DISPLAY = "화면 설정"
private const val CLOCK = "시간 및 요일 설정"
private const val TASKS = "루틴 및 할 일 설정"

@Composable
internal fun ProfilePage(
    data: RoutineData,
    onApply: (RoutineData) -> Unit,
    onImport: () -> Unit,
    preferences: AppSettings,
    onSettings: (AppSettings) -> Unit,
    onSort: () -> Unit,
) {
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf<String?>(null) }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Column(Modifier.fillMaxSize().background(card).verticalScroll(rememberScrollState())) {
        Text("내 정보", Modifier.padding(start = 20.dp, top = 9.dp, bottom = 18.dp),
            fontWeight = FontWeight.Bold, color = ink, fontSize = 21.sp)
        GoogleSyncPanel(data, onApply)
        SettingsRow("오늘의 루틴 가져오기", onClick = onImport)
        DividerSpace()
        listOf(NOTICES, DISPLAY, CLOCK, TASKS).forEach { title ->
            SettingsRow(title) { page = title }
        }
        SettingsRow("언어 설정") {
            if (Build.VERSION.SDK_INT >= 33) {
                context.openSetting(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:${context.packageName}")))
            } else {
                context.openSetting(Intent(Settings.ACTION_LOCALE_SETTINGS))
            }
        }
        DividerSpace()
        SettingsRow("앱 공유하기") {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                Intent.EXTRA_TEXT, "https://github.com/seojunpark2-dotcom/my-routine-apk/releases/latest"
            )
            context.startActivity(Intent.createChooser(send, "앱 공유하기"))
        }
        SettingsRow("앱 버전", version) {
            context.openSetting(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
        }
        Spacer(Modifier.height(28.dp))
    }
    page?.let { title ->
        SettingsDialog(title, { page = null }) {
            when (title) {
                NOTICES -> NotificationSettings(preferences, onSettings)
                DISPLAY -> DisplaySettings(preferences, onSettings)
                CLOCK -> ClockSettings(preferences, onSettings)
                TASKS -> TaskSettings(preferences, onSettings) { page = null; onSort() }
            }
        }
    }
}

private fun Context.openSetting(intent: Intent) {
    runCatching { startActivity(intent) }.onFailure {
        Toast.makeText(this, "이 기기에서는 해당 설정을 열 수 없어요.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
private fun SettingsDialog(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val visible = remember { MutableTransitionState(false).apply { targetState = true } }
    val close = { visible.targetState = false }
    LaunchedEffect(visible.isIdle, visible.currentState) {
        if (visible.isIdle && !visible.currentState) onClose()
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AnimatedVisibility(
            visibleState = visible,
            enter = slideInHorizontally(tween(240)) { it },
            exit = slideOutHorizontally(tween(190)) { it }
        ) {
            Column(Modifier.fillMaxSize().background(paper).windowInsetsPadding(WindowInsets.safeDrawing)) {
                Box(Modifier.fillMaxWidth().background(card).heightIn(min = 54.dp), contentAlignment = Alignment.Center) {
                    val color = ink
                    IconButton(close, Modifier.align(Alignment.CenterStart).padding(start = 4.dp)) {
                        Canvas(Modifier.size(22.dp).semantics { contentDescription = "뒤로" }) {
                            val tip = Offset(size.width * .18f, center.y)
                            val width = 1.8.dp.toPx()
                            drawLine(color, tip, Offset(size.width * .85f, center.y), width, StrokeCap.Round)
                            drawLine(color, tip, Offset(center.x, size.height * .18f), width, StrokeCap.Round)
                            drawLine(color, tip, Offset(center.x, size.height * .82f), width, StrokeCap.Round)
                        }
                    }
                    Text(title, Modifier.padding(horizontal = 55.dp), color = ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) { content() }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    title: String,
    value: String = "",
    description: String = "",
    checked: Boolean? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(card)
            .then(if (checked == null) Modifier.clickable(role = Role.Button, onClick = onClick)
                else Modifier.toggleable(checked, role = Role.Switch) { onClick() })
            .heightIn(min = if (checked != null || description.isNotEmpty()) 66.dp else 48.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, color = ink, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp)
            if (description.isNotBlank()) Text(description, color = muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
        if (checked != null) {
            Switch(checked, onCheckedChange = null, colors = SwitchDefaults.colors(
                checkedTrackColor = accent, checkedThumbColor = card, uncheckedTrackColor = card,
                uncheckedThumbColor = muted, uncheckedBorderColor = muted,
            ), thumbContent = {
                Text(if (checked) "✓" else "×", color = if (checked) accent else card, fontSize = 14.sp, lineHeight = 16.sp)
            })
        } else {
            if (value.isNotBlank()) Text(value, color = accent, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            val tint = muted
            Spacer(Modifier.width(8.dp))
            Canvas(Modifier.size(11.dp, 16.dp)) {
                val tip = Offset(size.width * .85f, center.y)
                drawLine(tint, Offset(1f, 1f), tip, 1.7.dp.toPx(), StrokeCap.Round)
                drawLine(tint, tip, Offset(1f, size.height - 1f), 1.7.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun DividerSpace() = Spacer(Modifier.fillMaxWidth().height(4.dp).background(paper))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceRow(title: String, options: List<String>, selected: Int, description: String = "", onSelect: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsRow(title, options[selected], description) { open = true }
    if (open) {
        ModalBottomSheet(onDismissRequest = { open = false }, containerColor = card) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
                Text(title, Modifier.padding(horizontal = 24.dp, vertical = 10.dp), color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                options.forEachIndexed { index, label ->
                    Row(Modifier.fillMaxWidth().clickable { onSelect(index); open = false }
                        .padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label, Modifier.weight(1f), color = if (selected == index) accent else ink, fontSize = 16.sp)
                        if (selected == index) Text("✓", color = accent, fontSize = 18.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DisplaySettings(p: AppSettings, save: (AppSettings) -> Unit) {
    val keys = themes.keys.toList()
    val values = themes.values.toList()
    ChoiceRow("앱 테마 설정", values, keys.indexOf(p.theme).coerceAtLeast(0)) { save(p.copy(theme = keys[it])) }
    ChoiceRow("위젯 테마 설정", values, keys.indexOf(p.widgetTheme).coerceAtLeast(0)) { save(p.copy(widgetTheme = keys[it])) }
    DividerSpace()
    ChoiceRow("탭 설정", tabs, p.firstTab, "앱을 열 때 처음 보이는 탭을 선택하세요.") { save(p.copy(firstTab = it)) }
}

@Composable
private fun ClockSettings(p: AppSettings, save: (AppSettings) -> Unit) {
    ChoiceRow("주간 시작 요일", weekdays, p.weekStart - 1, "한 주를 시작하는 요일을 선택하세요.") { save(p.copy(weekStart = it + 1)) }
    TimeRow("하루 종료 시간", p.dayEndMinutes, p.use24Hour, "내 생활 패턴에 맞춰 하루가 끝나는 시간을 정하세요.") { save(p.copy(dayEndMinutes = it)) }
    ChoiceRow("시간 표시 방식", listOf("24시간 형식", "12시간 형식"), if (p.use24Hour) 0 else 1) { save(p.copy(use24Hour = it == 0)) }
}

@Composable
private fun TimeRow(title: String, minutes: Int, use24Hour: Boolean, description: String, save: (Int) -> Unit) {
    val context = LocalContext.current
    val time = LocalTime.of(minutes / 60, minutes % 60)
    val label = time.format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "a h:mm", Locale.KOREAN))
    SettingsRow(title, label, description) {
        TimePickerDialog(context, { _, h, m -> save(h * 60 + m) }, time.hour, time.minute, use24Hour).show()
    }
}

@Composable
private fun TaskSettings(p: AppSettings, save: (AppSettings) -> Unit, onSort: () -> Unit) {
    @Composable fun Section(name: String) {
        Text(name, Modifier.fillMaxWidth().background(card).padding(horizontal = 24.dp, vertical = 18.dp),
            color = ink, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
    Section("루틴")
    SettingsRow("루틴 정렬", description = "루틴이 표시되는 순서를 바꿔요.", onClick = onSort)
    SettingsRow("완료한 루틴 뒤로 보내기", description = "홈에서 미완료 루틴을 먼저 보여줘요.", checked = p.completedLast) {
        save(p.copy(completedLast = !p.completedLast))
    }
    DividerSpace()
    Section("할 일")
    SettingsRow("오늘의 할 일 사용", description = "홈에 오늘의 할 일 섹션을 표시해요.", checked = p.showTodos) {
        save(p.copy(showTodos = !p.showTodos))
    }
    SettingsRow("날짜 자동 지정", description = "할 일을 추가할 때 선택한 날짜를 지정해요.", checked = p.assignDate) {
        save(p.copy(assignDate = !p.assignDate))
    }
}

@Composable
private fun NotificationSettings(p: AppSettings, save: (AppSettings) -> Unit) {
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save(p.copy(dailyAlert = true))
        else Toast.makeText(context, "알림을 받으려면 앱 알림 권한을 허용하세요.", Toast.LENGTH_SHORT).show()
    }
    SettingsRow("오늘의 알림", checked = p.dailyAlert) {
        when {
            p.dailyAlert -> save(p.copy(dailyAlert = false))
            Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ->
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> save(p.copy(dailyAlert = true))
        }
    }
    if (p.dailyAlert) TimeRow("알림 시간", p.alertMinutes, p.use24Hour, "기기 절전 상태에 따라 알림이 늦어질 수 있어요.") {
        save(p.copy(alertMinutes = it))
    }
    DividerSpace()
    fun openChannel(channel: String) {
        context.alertManager()
        context.openSetting(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, channel))
    }
    SettingsRow("푸시 알림 소리", "시스템 설정") { openChannel(DAILY_CHANNEL) }
    DividerSpace()
    SettingsRow("알람 모드 및 소리", "시스템 설정", "루틴과 할 일의 소리, 진동을 설정해요.") { openChannel(ITEM_CHANNEL) }
    SettingsRow("앱 알림 권한") {
        context.openSetting(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }
}
