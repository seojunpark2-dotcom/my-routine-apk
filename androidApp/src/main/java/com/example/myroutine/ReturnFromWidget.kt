package com.example.myroutine

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

internal class WidgetExit(val openHome: () -> Unit, val keepEditing: (() -> Unit)?)

internal fun widgetExit(cancelWidget: (() -> Unit)?, hasDraft: Boolean, dismiss: () -> Unit): WidgetExit? =
    if (cancelWidget == null) null else WidgetExit(dismiss, if (hasDraft) cancelWidget else null)

// MainActivity is singleTask. An existing dialog must yield before Home can handle the request.
@Composable
internal fun ReturnFromWidget(cancelWidget: (() -> Unit)?, hasDraft: Boolean, dismiss: () -> Unit) {
    val exit = widgetExit(cancelWidget, hasDraft, dismiss) ?: return
    val keepEditing = exit.keepEditing
    if (keepEditing == null) {
        LaunchedEffect(Unit) { exit.openHome() }
        return
    }
    AlertDialog(
        onDismissRequest = keepEditing,
        title = { Text("작성 중인 내용이 있어요") },
        text = { Text("저장하지 않은 내용을 버리고 오늘의 홈으로 이동할까요?") },
        confirmButton = { TextButton(onClick = exit.openHome) { Text("버리고 이동") } },
        dismissButton = { TextButton(onClick = keepEditing) { Text("계속 편집") } },
    )
}
