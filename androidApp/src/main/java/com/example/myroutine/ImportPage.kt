package com.example.myroutine

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.util.UUID

@Composable
internal fun ImportPage(snapshot: RoutineData, onApply: (RoutineData) -> Unit, onDismiss: () -> Unit,
                        cancelWidget: (() -> Unit)?) {
    val context = LocalContext.current
    val account = remember { context.routinePreferences() }
    val epoch = remember { context.googlePrefs.getString("epoch", "") }
    val scope = rememberCoroutineScope()
    val today = timelineToday()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<RoutineData?>(null) }
    var input by remember { mutableStateOf("") }
    var asRoutine by remember { mutableStateOf(true) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            loading = true
            error = null
            try {
                preview = withContext(Dispatchers.IO) {
                    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                    val json = context.contentResolver.openInputStream(uri)?.use { it.readImportText() } ?: throw IOException()
                    decodeData(json)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = when (e) {
                    is ImportTooLarge -> "5MB 이하의 파일을 선택해 주세요."
                    is CharacterCodingException -> "UTF-8로 저장된 파일을 선택해 주세요."
                    is IOException, is SecurityException -> "파일을 열 수 없어요. 기기에 저장한 뒤 다시 선택해 주세요."
                    else -> "전송 파일의 형식이나 기록을 확인해 주세요. 기존 데이터는 바뀌지 않았어요."
                }
            } finally {
                loading = false
            }
        }
    }
    val back = { if (preview == null) onDismiss() else preview = null }
    Dialog(onDismissRequest = back, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val focus = LocalFocusManager.current
        Column(Modifier.fillMaxSize().background(paper).systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().background(card).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = back, modifier = Modifier.semantics { contentDescription = "뒤로" }) {
                    Text("‹", color = ink, fontSize = 30.sp)
                }
                Text(if (preview == null) "오늘의 루틴에서 가져오기" else "가져오기 미리보기",
                    color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            val current = preview
            if (current == null) {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Text("전송 파일", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Phone Harness로 만든 오늘의 루틴 전송 파일 또는 나의 루틴 백업을 선택하세요. 새 항목을 추가하거나 기존 루틴의 기본색만 바꿀 수 있어요.",
                            Modifier.padding(top = 8.dp), color = ink.copy(.75f), fontSize = 14.sp, lineHeight = 21.sp)
                    }
                    item {
                        Button(onClick = {
                            try {
                                picker.launch(arrayOf("*/*"))
                            } catch (_: ActivityNotFoundException) {
                                error = "이 기기에서 파일 선택기를 열 수 없어요. 아래에 제목을 붙여넣어 주세요."
                            }
                        }, enabled = !loading, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Text(if (loading) "파일을 읽고 있어요…" else "JSON 파일 선택")
                        }
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                        Text("UTF-8 · 최대 5MB", Modifier.padding(top = 6.dp), color = muted, fontSize = 12.sp)
                        error?.let { Text(it, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error) }
                    }
                    item { HorizontalDivider(color = line) }
                    item {
                        Text("제목 붙여넣기", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("루틴", "할 일").forEachIndexed { index, label ->
                                FilterChip(selected = asRoutine == (index == 0), onClick = { asRoutine = index == 0 },
                                    label = { Text(label) }, enabled = !loading)
                            }
                        }
                        Text(if (asRoutine) "오늘 시작하는 매일 루틴으로 추가해요." else "오늘의 할 일로 추가해요.",
                            color = muted, fontSize = 14.sp)
                    }
                    item {
                        OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 8,
                            enabled = !loading, placeholder = { Text("한 줄에 한 항목씩 붙여넣으세요.") })
                        OutlinedButton(onClick = {
                            focus.clearFocus()
                            val titles = pastedTitles(input)
                            preview = RoutineData(
                                if (asRoutine) titles.map { Routine(UUID.randomUUID().toString(), it, 127, start = today.toString()) } else emptyList(),
                                if (asRoutine) emptyList() else titles.map { Todo(UUID.randomUUID().toString(), it, today.toString()) },
                                emptySet(),
                            )
                        }, enabled = input.isNotBlank() && !loading, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                            Text("미리 보기")
                        }
                    }
                }
            } else {
                ImportPreview(snapshot, current) { updated ->
                    if (account === context.routinePreferences() && epoch == context.googlePrefs.getString("epoch", "")) {
                        onApply(updated)
                    } else onDismiss()
                }
            }
        }
    }
    ReturnFromWidget(cancelWidget, input.isNotEmpty() || preview != null || loading, onDismiss)
}

@Composable
private fun ColumnScope.ImportPreview(snapshot: RoutineData, incoming: RoutineData, onApply: (RoutineData) -> Unit) {
    val today = timelineToday()
    val colors = remember(snapshot, incoming) { snapshot.previewColors(incoming) }
    var confirmColors by remember(snapshot, incoming) { mutableStateOf(false) }
    val candidates = remember(snapshot, incoming) {
        val merged = snapshot.addNew(incoming)
        RoutineData(merged.routines.drop(snapshot.routines.size), merged.todos.drop(snapshot.todos.size), merged.checks - snapshot.checks)
    }
    val count = candidates.routines.size + candidates.todos.size
    val skipped = incoming.routines.size + incoming.todos.size - count
    var excluded by remember(candidates) { mutableStateOf(emptySet<String>()) }
    var confirm by remember(candidates) { mutableStateOf(false) }
    val selected = count - excluded.size
    fun toggle(key: String) {
        excluded = if (key in excluded) excluded - key else excluded + key
    }
    if (count > 0) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("추가할 항목 $selected / $count", Modifier.weight(1f), color = ink, fontWeight = FontWeight.SemiBold)
        TextButton(onClick = {
            excluded = if (excluded.isEmpty()) {
                candidates.routines.mapTo(mutableSetOf()) { it.id } + candidates.todos.map { it.key }
            } else emptySet()
        }) { Text(if (excluded.isEmpty()) "전체 해제" else "전체 선택") }
    }
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (colors.changes.isNotEmpty()) item {
            Column(Modifier.fillMaxWidth().background(card, RoundedCornerShape(14.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("기존 루틴 ${colors.changes.size}개", color = ink, fontWeight = FontWeight.Bold)
                Text("파일과 일치하는 루틴의 기본색만 바꿔요. 직접 선택한 기본색도 바뀔 수 있어요. 새 항목은 추가하지 않아요.",
                    color = ink, fontSize = 14.sp, lineHeight = 20.sp)
                OutlinedButton(onClick = { confirmColors = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("색상만 변경")
                }
            }
        }
        if (skipped > 0) item { Text("이미 있는 항목 ${skipped}개는 다시 추가하지 않아요.", color = muted, fontSize = 14.sp) }
        if (count == 0) item { Text("새로 추가할 항목이 없어요.", color = ink) }
        if (candidates.routines.isNotEmpty()) {
            item { Text("루틴 ${candidates.routines.size}", color = ink, fontWeight = FontWeight.Bold) }
            items(candidates.routines, key = { "routine:${it.id}" }) { row ->
                val status = timelineLabels.getValue(timelineStatus(row.start, row.end, row.status, today))
                val period = if (row.end.isBlank()) row.start else "${row.start} ~ ${row.end}"
                val summary = listOf(status, period, row.tag, row.frequencyLabel(), row.time).filter { it.isNotBlank() }.joinToString(" · ")
                ImportChoice(row.title, summary, row.id !in excluded) { toggle(row.id) }
            }
        }
        if (candidates.todos.isNotEmpty()) {
            item {
                Text("할 일 ${candidates.todos.size}개", color = ink, fontWeight = FontWeight.Bold)
                val dates = remember(candidates.todos) { candidates.todos.importDateSummary() }
                if (dates.isNotEmpty()) Text(dates, color = ink, fontSize = 14.sp)
            }
            items(candidates.todos, key = { it.key }) { row ->
                val state = if (row.key in candidates.checks) "완료" else "미완료"
                val date = if (row.dateAssigned) row.date else "${row.date} (날짜 미지정)"
                val summary = listOf(date, row.time, state, row.group).filter { it.isNotBlank() }.joinToString(" · ")
                ImportChoice(row.title, summary, row.key !in excluded) { toggle(row.key) }
            }
        }
    }
    if (count > 0) Button(onClick = { confirm = true }, enabled = selected > 0,
        modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
        Text("${selected}개 가져오기")
    }
    if (confirmColors) {
        AlertDialog(onDismissRequest = { confirmColors = false }, containerColor = card,
            title = { Text("루틴 ${colors.changes.size}개의 색상만 바꿀까요?") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item { Text("아래 루틴의 색상만 바뀝니다. 새 항목을 추가하지 않고 완료 기록과 메모를 유지합니다.") }
                    items(colors.changes, key = { it.id }) { row ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(Modifier.size(18.dp).background(row.tint, CircleShape)
                                .semantics { contentDescription = "변경할 색상 ${row.color + 1}번" })
                            Text(row.title, color = ink)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                confirmColors = false
                onApply(colors.result)
            }) { Text("변경하기") } },
            dismissButton = { TextButton({ confirmColors = false }) { Text("취소") } })
    }
    if (confirm) {
        val chosen = remember(candidates, excluded) {
            candidates.copy(routines = candidates.routines.filterNot { it.id in excluded }, todos = candidates.todos.filterNot { it.key in excluded })
        }
        val dates = remember(chosen.todos) { chosen.todos.importDateSummary() }
        AlertDialog(onDismissRequest = { confirm = false }, containerColor = card, title = { Text("선택한 항목을 가져올까요?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("루틴 ${chosen.routines.size}개와 할 일 ${chosen.todos.size}개를 추가합니다.")
                    if (dates.isNotEmpty()) Text(dates)
                    Text("원본 파일과 기존 기록은 변경하지 않습니다.")
                }
            },
            confirmButton = { TextButton(onClick = {
                confirm = false
                onApply(snapshot.addNew(chosen))
            }) { Text("가져오기") } },
            dismissButton = { TextButton({ confirm = false }) { Text("취소") } })
    }
}

internal fun List<Todo>.importDateSummary(): String {
    val dates = mapNotNull { if (it.dateAssigned) it.date else null }
    val first = dates.minOrNull() ?: return ""
    val last = dates.max()
    val range = if (first == last) first else "$first ~ $last"
    return "날짜 지정 ${dates.size}개 · $range"
}

@Composable
private fun ImportChoice(title: String, summary: String, checked: Boolean, toggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(card, RoundedCornerShape(14.dp))
        .toggleable(checked, role = Role.Checkbox) { toggle() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Checkbox(checked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(title, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(summary, color = muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
