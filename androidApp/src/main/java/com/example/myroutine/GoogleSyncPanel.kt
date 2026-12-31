package com.example.myroutine

import android.accounts.AccountManager
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Checkbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.ExecutionException

internal fun syncMessage(error: Exception): String = when (error) {
    is LocalDataChanged -> "기록이 변경됐어요. 최신 기록을 확인하고 다시 시도해 주세요."
    is DriveFailure -> "Drive (HTTP ${error.code}) " + when (error.code) {
        400 -> "Drive 요청 형식을 확인해야 해요. 오류 코드를 앱 개발자에게 알려 주세요."
        401 -> "인증이 만료됐어요. 다시 로그인해 주세요."
        403 -> "Drive 앱 데이터 권한과 저장 공간을 확인해 주세요."
        409 -> "Drive에 같은 이름의 파일이 여러 개 있어 동기화를 중단했어요."
        404, 412 -> "다른 기기에서 변경했어요. 잠시 후 다시 동기화해 주세요."
        429 -> "요청이 많아요. 잠시 후 다시 동기화해 주세요."
        else -> "Drive에 연결하지 못했어요. 잠시 후 다시 시도해 주세요."
    }
    is ApiException -> googleStatusMessage(error.statusCode)
    is ExecutionException -> (error.cause as? ApiException)?.let { googleStatusMessage(it.statusCode) }
        ?: "Google 계정 연결을 확인하고 다시 시도해 주세요."
    is IOException -> "인터넷 연결을 확인하고 다시 시도해 주세요."
    else -> "데이터를 확인할 수 없어 동기화를 중단했어요."
}

private fun googleStatusMessage(code: Int): String = when (code) {
    16, 12501 -> "로그인을 취소했어요."
    7 -> "Google 오류 $code · 인터넷 연결을 확인해 주세요."
    10 -> "Google 오류 $code · 앱 서명과 OAuth 등록 정보를 확인해야 해요. 앱 개발자에게 알려 주세요."
    else -> "Google 오류 $code · Google Play 서비스를 확인한 뒤 다시 로그인해 주세요."
}

// Even a failed activity can carry a specific Google status. Never authorize a canceled result.
internal fun <T : Any> handleConsent(
    accepted: Boolean, read: () -> T?, authorize: (T) -> Unit, finish: (String) -> Unit
) {
    val result = try { read() } catch (error: Exception) {
        finish(syncMessage(error))
        return
    }
    when {
        !accepted -> finish("Google 연결을 취소했어요.")
        result == null -> finish("Google 응답이 비어 있어요. 다시 로그인해 주세요.")
        else -> authorize(result)
    }
}

private enum class SyncDialog { FIRST_SYNC, CONFLICT, RESTORE, LOGOUT }

@Composable
internal fun GoogleSyncPanel(data: RoutineData, onApply: (RoutineData) -> Unit) {
    val context = LocalContext.current
    val prefs = context.routinePreferences()
    val epoch = syncAccountKey()
    val session = context.googlePrefs
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(data)
    val applyData by rememberUpdatedState(onApply)
    val account = preference(session) { getString("email", null) }
    val automatic = preference(session) { getBoolean("automatic", false) }
    val last = preference(prefs) { getLong("last", 0) }
    val backup = preference(prefs) { contains("backup") }
    val warning = preference(prefs) { getString("warning", "")!! }
    var copyGuest by rememberSaveable { mutableStateOf(false) }
    val hasItems = data.todos.isNotEmpty() || data.routines.isNotEmpty()
    var busy by remember { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var resolution by rememberSaveable { mutableStateOf(ConflictResolution.ASK) }
    var dialog by remember { mutableStateOf<SyncDialog?>(null) }
    var message by remember { mutableStateOf("") }

    fun finish(text: String) {
        busy = false
        pending = null
        message = text
    }

    fun authorized(result: AuthorizationResult) {
        val email = pending ?: return finish("다시 로그인해 주세요.")
        val token = result.accessToken
        if (token.isNullOrBlank() || APP_DATA_SCOPE !in result.grantedScopes) {
            return finish("동기화하려면 Drive 앱 데이터 접근을 허용해 주세요.")
        }
        val local = latest
        busy = true
        scope.launch {
            try {
                context.syncStorage().syncGoogle(email, { it.send(token) }, epoch, local, { latest }, { applyData(it) }, resolution, copyGuest)
                finish("동기화를 마쳤어요.")
            } catch (error: CancellationException) {
                throw error
            } catch (_: SyncConflict) {
                busy = false
                dialog = SyncDialog.CONFLICT
            } catch (error: Exception) {
                finish(syncMessage(error))
            }
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { response ->
        handleConsent(response.resultCode == Activity.RESULT_OK, {
            response.data?.let { Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(it) }
        }, ::authorized, ::finish)
    }

    fun authorize(email: String, choice: ConflictResolution = ConflictResolution.ASK) {
        busy = true
        pending = email
        resolution = choice
        message = ""
        try {
            context.requestDrive(email).addOnCompleteListener { task ->
                if (!scope.isActive) return@addOnCompleteListener
                if (task.isCanceled) return@addOnCompleteListener finish("Google 연결을 취소했어요.")
                try {
                    val result = task.getResult(ApiException::class.java)
                    if (result.hasResolution()) {
                        consent.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent)).build())
                    } else authorized(result)
                } catch (error: Exception) {
                    finish(syncMessage(error))
                }
            }
        } catch (error: Exception) {
            finish(syncMessage(error))
        }
    }

    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val email = it.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (it.resultCode != Activity.RESULT_OK || email.isNullOrBlank()) finish("로그인을 취소했어요.")
        else {
            busy = false
            pending = email
            copyGuest = false
            dialog = SyncDialog.FIRST_SYNC
        }
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(account ?: "Google 계정 동기화", style = MaterialTheme.typography.titleMedium)
        Text(if (last == 0L) "같은 계정으로 로그인한 기기에서 루틴, 할 일, 완료 기록을 합칠 수 있어요."
            else "마지막 동기화  " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(last)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(enabled = !busy, onClick = {
                val email = account
                if (email == null) {
                    busy = true
                    try {
                        chooser.launch(AccountManager.newChooseAccountIntent(null, null,
                            arrayOf("com.google"), null, null, null, null))
                    } catch (_: Exception) {
                        finish("Google 계정을 선택할 수 없어요. Google Play 서비스를 확인해 주세요.")
                    }
                } else authorize(email)
            }) {
                Text(when {
                    busy -> "연결 중…"
                    account == null -> "Google로 로그인"
                    else -> "지금 동기화"
                })
            }
            if (account != null) TextButton(enabled = !busy, onClick = { dialog = SyncDialog.LOGOUT }) {
                Text("로그아웃")
            }
        }
        if (account != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("앱 사용 중 자동 동기화")
                Switch(checked = automatic, enabled = !busy, onCheckedChange = {
                    session.edit().putBoolean("automatic", it).apply()
                })
            }
        }
        if (account != null && backup) TextButton(enabled = !busy, onClick = { dialog = SyncDialog.RESTORE }) {
            Text("동기화 전 기록 복원")
        }
        if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
        if (warning.isNotBlank() && warning != message) Text(warning, style = MaterialTheme.typography.bodySmall)
    }

    dialog?.let { prompt ->
        val (description, label) = when (prompt) {
            SyncDialog.FIRST_SYNC -> "$pending 계정의 루틴, 할 일, 메모와 완료 기록을 Google Drive 앱 전용 공간과 동기화합니다. 앱을 열거나 기록을 변경하면 자동으로 동기화하며 내 정보에서 끌 수 있어요." to "동의하고 시작"
            SyncDialog.CONFLICT -> "두 기기에서 같은 항목이나 목록 순서를 다르게 바꿨어요. 삭제를 포함해 충돌한 부분은 어느 쪽을 따를까요?" to "이 기기"
            SyncDialog.RESTORE -> "직전 동기화로 변경되기 전의 기기 기록을 불러옵니다. 현재 기록은 복원본으로 남으며, 자동 동기화는 꺼집니다." to "복원"
            SyncDialog.LOGOUT -> "계정 기록은 이 기기에 따로 보관하고 로그인 전 기록으로 돌아갑니다." to "로그아웃"
        }
        AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Google 계정 동기화") },
            text = {
                Column {
                    Text(description)
                    if (prompt == SyncDialog.FIRST_SYNC && hasItems) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = copyGuest, onCheckedChange = { copyGuest = it })
                            Text("이 기기의 로그인 전 기록도 복사")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    when (prompt) {
                        SyncDialog.FIRST_SYNC -> pending?.let { authorize(it) }
                        SyncDialog.CONFLICT -> pending?.let { authorize(it, ConflictResolution.LOCAL) }
                        SyncDialog.RESTORE -> try {
                            session.edit().putBoolean("automatic", false).apply()
                            val old = decodeData(requireNotNull(prefs.getString("backup", null)))
                            prefs.edit().putString("backup", encodeData(latest)).apply()
                            applyData(old)
                            finish("기기 기록을 복원했어요.")
                        } catch (error: Exception) {
                            finish(syncMessage(error))
                        }
                        SyncDialog.LOGOUT -> try {
                            context.disconnectGoogle(epoch, latest) { applyData(it) }
                        } catch (error: Exception) {
                            finish(syncMessage(error))
                        }
                    }
                }) { Text(label) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { dialog = null }) { Text("취소") }
                    if (prompt == SyncDialog.CONFLICT) TextButton(onClick = {
                        dialog = null
                        pending?.let { authorize(it, ConflictResolution.REMOTE) }
                    }) { Text("Google") }
                }
            }
        )
    }
}
