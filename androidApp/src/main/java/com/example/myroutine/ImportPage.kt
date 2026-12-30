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
internal fun ImportPage(snapshot: RoutineData, onApply: (RoutineData) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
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
                Text(if (preview == null) "오늘의 루틴에서 가져오기" else "가져올 항목 선택",
                    color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            val current = preview
            if (current == null) {
                LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    item {
                        Text("전송 파일", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Phone Harness로 만든 오늘의 루틴 전송 파일 또는 나의 루틴 백업을 선택하세요. 선택한 항목만 추가되며 기존 기록은 그대로 남아요.",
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
                ImportPreview(snapshot, current, onApply)
            }
        }
    }
}

@Composable
private fun ColumnScope.ImportPreview(snapshot: RoutineData, incoming: RoutineData, onApply: (RoutineData) -> Unit) {
    val today = timelineToday()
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
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("선택 $selected / $count", Modifier.weight(1f), color = ink, fontWeight = FontWeight.SemiBold)
        if (count > 0) TextButton(onClick = {
            excluded = if (excluded.isEmpty()) {
                candidates.routines.mapTo(mutableSetOf()) { it.id } + candidates.todos.map { it.key }
            } else emptySet()
        }) { Text(if (excluded.isEmpty()) "전체 해제" else "전체 선택") }
    }
    if (skipped > 0) Text("중복된 ${skipped}개 항목은 건너뛰었어요.", Modifier.padding(horizontal = 16.dp), color = muted, fontSize = 14.sp)
    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
            item { Text("할 일 ${candidates.todos.size}", color = ink, fontWeight = FontWeight.Bold) }
            items(candidates.todos, key = { it.key }) { row ->
                val state = if (row.key in candidates.checks) "완료" else "미완료"
                val summary = listOf(state, row.date, row.time, row.group).filter { it.isNotBlank() }.joinToString(" · ")
                ImportChoice(row.title, summary, row.key !in excluded) { toggle(row.key) }
            }
        }
    }
    Button(onClick = { confirm = true }, enabled = selected > 0,
        modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp), shape = RoundedCornerShape(16.dp)) {
        Text("${selected}개 가져오기")
    }
    if (confirm) {
        val chosen = remember(candidates, excluded) {
            candidates.copy(routines = candidates.routines.filterNot { it.id in excluded }, todos = candidates.todos.filterNot { it.key in excluded })
        }
        AlertDialog(onDismissRequest = { confirm = false }, containerColor = card, title = { Text("선택한 항목을 가져올까요?") },
            text = { Text("루틴 ${chosen.routines.size}개와 할 일 ${chosen.todos.size}개를 추가합니다. 원본 파일과 기존 기록은 변경하지 않습니다.") },
            confirmButton = { TextButton(onClick = {
                confirm = false
                onApply(snapshot.addNew(chosen))
            }) { Text("가져오기") } },
            dismissButton = { TextButton({ confirm = false }) { Text("취소") } })
    }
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
