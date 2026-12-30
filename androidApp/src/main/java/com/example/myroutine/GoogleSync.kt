package com.example.myroutine

import android.accounts.Account
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

internal const val guestFile = "routines"
private val syncLock = Mutex()

internal fun accountFile(permissionId: String, expected: String?): String {
    require(permissionId.matches(Regex("[A-Za-z0-9_-]{1,160}")))
    val file = "routines_google_$permissionId"
    require(expected == null || file == expected)
    return file
}

internal fun initialSyncData(account: RoutineData, guest: RoutineData, copyGuest: Boolean) =
    if (copyGuest) account.addNew(guest) else account

internal fun autoSyncDue(approved: Boolean, opened: Boolean, changed: Boolean) =
    approved && (opened || changed)

internal val Context.googlePrefs: SharedPreferences
    get() = getSharedPreferences("google_sync", Context.MODE_PRIVATE)

internal fun Context.routinePreferences(): SharedPreferences =
    getSharedPreferences(googlePrefs.getString("file", guestFile)!!, Context.MODE_PRIVATE)

@Composable
internal fun <T> preference(prefs: SharedPreferences, read: SharedPreferences.() -> T): T {
    var value by remember(prefs) { mutableStateOf(prefs.read()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> value = prefs.read() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        value = prefs.read()
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

@Composable
internal fun syncAccountKey(): String =
    preference(LocalContext.current.googlePrefs) { getString("epoch", "")!! }

internal fun Context.requestDrive(email: String) =
    Identity.getAuthorizationClient(this).authorize(
        AuthorizationRequest.builder()
            .setAccount(Account(email, "com.google"))
            .setRequestedScopes(listOf(Scope(APP_DATA_SCOPE)))
            .build()
    )

internal fun Context.disconnectGoogle(epoch: String, current: RoutineData, onApply: (RoutineData) -> Unit) {
    check(googlePrefs.getString("epoch", "") == epoch && googlePrefs.contains("file"))
    val guest = getSharedPreferences(guestFile, Context.MODE_PRIVATE).readRoutineData()
    if (routinePreferences().readRoutineData() != current) throw LocalDataChanged()
    googlePrefs.edit().remove("file").remove("email").remove("automatic")
        .putString("epoch", UUID.randomUUID().toString()).apply()
    onApply(guest)
}

internal class LocalDataChanged : Exception()

internal class SyncStorage(val session: SharedPreferences, val open: (String) -> SharedPreferences)

internal fun Context.syncStorage() = SyncStorage(googlePrefs) { getSharedPreferences(it, Context.MODE_PRIVATE) }

internal suspend fun SyncStorage.syncGoogle(
    email: String, send: (DriveRequest) -> String, epoch: String, snapshot: RoutineData, latest: () -> RoutineData,
    onApply: (RoutineData) -> Unit, resolution: ConflictResolution = ConflictResolution.ASK,
    copyGuest: Boolean = false, automatic: Boolean = false
) = syncLock.withLock {
    val activeFile = session.getString("file", null)
    val entering = activeFile == null
    fun checkSession() {
        if (session.getString("epoch", "") != epoch || session.getString("file", null) != activeFile ||
            (automatic && (entering || !session.getBoolean("automatic", false)))) throw CancellationException()
    }
    checkSession()
    if (!entering) require(email == session.getString("email", null))
    if (snapshot != latest()) throw LocalDataChanged()
    val (target, file, local, merged) = withContext(Dispatchers.IO) {
        val job = coroutineContext
        val source = open(activeFile ?: guestFile)
        fun checkCurrent() {
            job.ensureActive()
            checkSession()
            if (source.readRoutineData() != snapshot) throw LocalDataChanged()
        }
        val drive = DriveStore(send, ::checkCurrent)
        val file = accountFile(drive.owner(email), activeFile)
        val target = open(file)
        val original = if (entering) target.readRoutineData() else snapshot
        val local = if (entering) initialSyncData(original, snapshot, copyGuest) else snapshot
        val merged = drive.sync(target, original, local, resolution)
        checkCurrent()
        Transfer(target, file, local, merged)
    }
    checkSession()
    if (snapshot != latest() || open(activeFile ?: guestFile).readRoutineData() != snapshot) throw LocalDataChanged()
    // Keep the account data and the merge baseline in the same preferences transaction.
    val editor = target.edit().clearTransfer().putRoutineData(merged).putString("syncBase", encodeData(merged))
        .putLong("last", System.currentTimeMillis()).remove("warning")
    if (merged != local) editor.putString("backup", encodeData(local))
    if (entering) {
        check(editor.commit())
        session.edit().putString("file", file).putString("email", email).putBoolean("automatic", true)
            .putString("epoch", UUID.randomUUID().toString()).apply()
    } else editor.apply()
    if (entering || merged != snapshot) onApply(merged)
}

private data class Transfer(
    val target: SharedPreferences, val file: String, val local: RoutineData, val merged: RoutineData
)

@Composable
internal fun GoogleAutoSync(data: RoutineData, onApply: (RoutineData) -> Unit) {
    val context = LocalContext.current
    val epoch = syncAccountKey()
    val automatic = preference(context.googlePrefs) { getBoolean("automatic", false) }
    val latest by rememberUpdatedState(data)
    val applyData by rememberUpdatedState(onApply)
    var active by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        active = true
        opened = true
        onPauseOrDispose { active = false }
    }
    LaunchedEffect(epoch, automatic, active, data) {
        if (!active || !automatic) return@LaunchedEffect
        delay(1500)
        val email = context.googlePrefs.getString("email", null) ?: return@LaunchedEffect
        val target = context.routinePreferences()
        try {
            val changed = withContext(Dispatchers.IO) {
                target.needsSync(data)
            }
            if (!autoSyncDue(automatic, opened, changed)) return@LaunchedEffect
            opened = false
            val result = withContext(Dispatchers.IO) {
                Tasks.await(context.requestDrive(email), 30, TimeUnit.SECONDS)
            }
            val token = result.accessToken
            if (result.hasResolution() || token.isNullOrBlank() || APP_DATA_SCOPE !in result.grantedScopes) {
                target.edit().putString("warning", "‘지금 동기화’를 눌러 Google 접근을 허용해 주세요.").apply()
                return@LaunchedEffect
            }
            context.syncStorage().syncGoogle(email, { it.send(token) }, epoch, data, { latest }, { applyData(it) }, automatic = true)
        } catch (error: CancellationException) {
            throw error
        } catch (_: LocalDataChanged) {
            target.edit().putString("warning", "기록이 변경되어 동기화를 멈췄어요. 다시 동기화해 주세요.").apply()
        } catch (error: Exception) {
            val warning = if (error is SyncConflict) "기기 간 변경이 겹쳤어요. ‘지금 동기화’에서 선택해 주세요."
                else syncMessage(error)
            target.edit().putString("warning", warning).apply()
        }
    }
}
