package com.example.myroutine

import android.content.SharedPreferences
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.CancellationException

class SyncTransferTest {
    private val base = RoutineData(emptyList(), listOf(Todo("a", "산책", "2026-12-31")), emptySet())
    private val checked = base.copy(checks = setOf("todo:a"))
    private val account = "routines_google_alice"
    private val session = memoryPreferences().apply {
        edit().putString("epoch", "first").putString("file", account)
            .putString("email", "alice@example.org").putBoolean("automatic", true).commit()
    }
    private val records = memoryPreferences().apply {
        edit().putRoutineData(checked).putString("syncBase", encodeData(base)).putLong("last", 7).commit()
    }
    private val bob = memoryPreferences()
    private var remote = encodeData(base)
    private var calls = 0
    private var applies = 0

    // Run the real transfer, preferences journal and HTTP protocol with an in-memory endpoint.
    private fun sync(onUpload: () -> Unit = {}) {
        val source = records.readRoutineData()
        val storage = SyncStorage(session) { if (it == account) records else bob }
        runBlocking {
            storage.syncGoogle("alice@example.org", { req ->
                when {
                    req.path.startsWith("drive/v3/about") ->
                        """{"user":{"emailAddress":"alice@example.org","permissionId":"alice"}}"""
                    req.path.startsWith("drive/v2/files?") -> """{"items":[{"id":"file","etag":"etag"}]}"""
                    req.method == "PUT" -> {
                        calls++
                        assertEquals("etag", req.etag)
                        val previous = remote
                        remote = requireNotNull(req.body)
                        try { onUpload() }
                        catch (error: DriveFailure) {
                            remote = previous
                            throw error
                        }
                        "{}"
                    }
                    req.path == "drive/v3/files/file?alt=media" -> remote
                    else -> error("Unexpected request")
                }
            }, "first", source, { records.readRoutineData() }, { applies++ }, automatic = true)
        }
    }

    @Test fun rejectedConditionalWriteCannotChangeLocalDataOrSuccessTime() {
        val failure = assertThrows(DriveFailure::class.java) { sync { throw DriveFailure(412) } }
        assertEquals(412, failure.code)
        assertEquals(checked, records.readRoutineData())
        assertEquals(base, decodeData(records.getString("syncBase", null)!!))
        assertEquals(7, records.getLong("last", 0))
        assertEquals(0, applies)
        assertEquals(base, decodeData(remote))
    }

    @Test fun logoutWhileWaitingCannotApplyToAnotherAccount() {
        assertThrows(CancellationException::class.java) {
            sync {
                session.edit().putString("file", "routines_google_bob").putString("epoch", "second").commit()
            }
        }
        assertEquals(0, applies)
        assertTrue(bob.all.isEmpty())
        assertEquals(checked, records.readRoutineData())
        assertEquals(base, decodeData(records.getString("syncBase", null)!!))
        assertEquals(7, records.getLong("last", 0))
    }

    @Test fun uncheckWhileUploadIsInFlightSurvivesRestart() {
        assertThrows(LocalDataChanged::class.java) {
            sync { records.edit().putRoutineData(base).commit() }
        }
        assertEquals(0, applies)
        assertEquals(base, records.readRoutineData())
        assertEquals(checked, decodeData(remote))
        assertEquals(7, records.getLong("last", 0))
        assertTrue(records.needsSync(base))
        sync()
        assertEquals(2, calls)
        assertEquals(base, decodeData(remote))
        assertEquals(base, records.readRoutineData())
        assertFalse(records.needsSync(base))
    }

    @Test fun retryPreservesBothLaterEditsAndPreviouslyDownloadedItems() {
        val second = Todo("b", "독서", "2026-12-31")
        remote = encodeData(base.copy(todos = base.todos + second))
        assertThrows(IOException::class.java) { sync { throw IOException("lost response") } }
        records.edit().putRoutineData(base).commit()
        val another = Todo("c", "수영", "2026-12-31")
        val cloud = decodeData(remote)
        val updated = JSONObject(encodeData(cloud.copy(todos = cloud.todos + another)))
        updated.put("syncReceipts", JSONObject(remote).getJSONArray("syncReceipts"))
        remote = updated.toString()
        assertThrows(DriveFailure::class.java) { sync { throw DriveFailure(412) } }
        sync()
        val expected = base.copy(todos = base.todos + second + another)
        assertEquals(expected, decodeData(remote))
        assertEquals(expected, records.readRoutineData())
        assertEquals(1, applies)
    }
}

internal fun memoryPreferences(): SharedPreferences {
    val values = mutableMapOf<String, Any?>()
    val loader = SharedPreferences::class.java.classLoader
    fun editor(): SharedPreferences.Editor {
        val pending = mutableMapOf<String, Any?>()
        return Proxy.newProxyInstance(loader, arrayOf(SharedPreferences.Editor::class.java)) { proxy, method, args ->
            val arguments = args.orEmpty()
            when (method.name) {
                "commit", "apply" -> {
                    pending.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                    true
                }
                "putString", "putInt", "putLong", "putBoolean", "remove" -> {
                    pending[arguments[0] as String] = arguments.getOrNull(1)
                    proxy
                }
                else -> error(method.name)
            }
        } as SharedPreferences.Editor
    }
    return Proxy.newProxyInstance(loader, arrayOf(SharedPreferences::class.java)) { _, method, args ->
        val arguments = args.orEmpty()
        when (method.name) {
            "edit" -> editor()
            "getString", "getInt", "getBoolean", "getLong" -> values[arguments[0]] ?: arguments[1]
            "contains" -> values.containsKey(arguments[0])
            "getAll" -> values.toMap()
            else -> error(method.name)
        }
    } as SharedPreferences
}
