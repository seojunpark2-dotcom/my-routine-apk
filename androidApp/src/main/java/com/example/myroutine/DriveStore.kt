package com.example.myroutine

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

internal const val APP_DATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
private const val FILE_NAME = "my-routine.json"
private const val MAX_BYTES = 8 * 1024 * 1024

internal class DriveFailure(val code: Int) : IOException()

/** Access is granted only to the private application folder, never to general Drive files. */
internal class DriveRequest(
    val path: String, val method: String, val body: String?, val contentType: String, val etag: String?
) {
    fun send(accessToken: String): String {
        val connection = URL("https://www.googleapis.com/$path").openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 25_000
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", "Bearer $accessToken")
            if (etag != null) connection.setRequestProperty("If-Match", etag)
            if (body != null) {
                val bytes = body.toByteArray()
                require(bytes.size <= MAX_BYTES)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", contentType)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            if (code !in 200..299) throw DriveFailure(code)
            return connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= MAX_BYTES)
                    out.write(buffer, 0, n)
                }
                out.toByteArray().decodeToString(throwOnInvalidSequence = true)
            }
        } finally {
            connection.disconnect()
        }
    }

}

internal fun SharedPreferences.needsSync(data: RoutineData): Boolean =
    contains("pendingWrite") || contains("replayFrom") || getString("syncBase", null)?.let(::decodeData) != data

internal fun SharedPreferences.Editor.clearTransfer() =
    remove("pendingWrite").remove("pendingSource").remove("replayFrom")

internal class DriveStore(private val send: (DriveRequest) -> String, private val checkActive: () -> Unit) {
    private data class File(val id: String, val etag: String)

    private fun request(
        path: String, method: String = "GET", body: String? = null,
        contentType: String = "application/json; charset=UTF-8", etag: String? = null
    ): String {
        checkActive()
        return send(DriveRequest(path, method, body, contentType, etag))
    }

    fun owner(email: String): String {
        val user = JSONObject(request("drive/v3/about?fields=user(permissionId,emailAddress)")).getJSONObject("user")
        require(user.getString("emailAddress").equals(email, ignoreCase = true))
        return user.getString("permissionId")
    }

    // Drive v2 exposes the file's ETag for conditional media updates, including after edits by another phone.
    private fun findFile(): File? {
        val result = JSONObject(request("drive/v2/files?spaces=appDataFolder" +
            "&q=title%3D%27$FILE_NAME%27%20and%20trashed%3Dfalse&fields=items(id,etag),nextPageToken"))
        val files = result.optJSONArray("items") ?: JSONArray()
        if (result.has("nextPageToken") || files.length() > 1) throw DriveFailure(409)
        if (files.length() == 0) return null
        val entry = files.getJSONObject(0)
        val id = entry.getString("id")
        val etag = entry.getString("etag")
        require(id.matches(Regex("[A-Za-z0-9_-]+")) && etag.isNotBlank())
        return File(id, etag)
    }

    private fun read(file: File): String = request("drive/v3/files/${file.id}?alt=media")

    private fun create(data: String) {
        val boundary = UUID.randomUUID().toString()
        val metadata = JSONObject().put("name", FILE_NAME).put("parents", JSONArray().put("appDataFolder"))
        val payload = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$data\r\n--$boundary--\r\n"
        request("upload/drive/v3/files?uploadType=multipart&fields=id", "POST", payload,
            "multipart/related; boundary=$boundary")
    }

    fun sync(target: SharedPreferences, source: RoutineData, local: RoutineData, resolution: ConflictResolution): RoutineData {
        val file = findFile()
        val text = file?.let(::read)
        val remote = text?.let(::decodeData)
        val ids = text?.let { receipts(JSONObject(it)) }.orEmpty()
        // Recover a completed upload even if a response, app process or foreground session was lost.
        // Keep the pre-upload local view as well, so remote additions don't look like local deletions.
        target.getString("pendingWrite", null)?.let { pending ->
            val id = receipts(JSONObject(pending)).last()
            if (id in ids || remote == decodeData(pending)) {
                checkActive()
                val previous = requireNotNull(target.getString("pendingSource", null))
                check(target.edit().clearTransfer().putString("syncBase", pending)
                    .putString("replayFrom", previous).commit())
            }
        }
        val base = target.getString("syncBase", null)?.let(::decodeData)
        val replayed = target.getString("replayFrom", null)?.let {
            mergeData(decodeData(it), local, requireNotNull(base), ConflictResolution.LOCAL)
        } ?: local
        val merged = if (remote == null) replayed else mergeData(base, replayed, remote, resolution)
        if (findFile() != file) throw DriveFailure(412)
        if (remote == merged) return merged
        val client = target.getString("driveClient", null) ?: UUID.randomUUID().toString()
        // Keep only each installation's most recent receipt. No device or Google identifiers are sent.
        val receipts = ids.filterNot { it.startsWith("$client:") }.takeLast(63) + "$client:${UUID.randomUUID()}"
        val data = JSONObject(encodeData(merged)).put("syncReceipts", JSONArray(receipts)).toString()
        require(decodeData(data) == merged && data.toByteArray().size <= MAX_BYTES)
        checkActive()
        check(target.edit().putString("driveClient", client).putString("pendingWrite", data)
            .putString("pendingSource", encodeData(source)).commit())
        if (file == null) {
            create(data)
        } else {
            request("upload/drive/v2/files/${file.id}?uploadType=media&fields=id",
                "PUT", data, etag = file.etag)
        }
        val updated = findFile() ?: throw DriveFailure(412)
        if (decodeData(read(updated)) != merged) throw DriveFailure(412)
        return merged
    }

    private fun receipts(root: JSONObject): List<String> {
        val array = root.optJSONArray("syncReceipts") ?: return emptyList()
        require(array.length() <= 64)
        return List(array.length()) { array.getString(it).also { id -> require(id.length == 73 && id[36] == ':') } }
    }
}
