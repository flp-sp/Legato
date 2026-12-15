package dev.legato.app.data.remote

import dev.legato.app.core.ServerConfig
import dev.legato.app.data.local.PlaylistEntity
import dev.legato.app.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class ManifestResult(
    val serverTime: String,
    val playlists: List<PlaylistEntity>,
    val tracks: List<TrackEntity>
)

data class TrackChangeRequest(
    val trackId: String,
    val operation: String,
    val playlistId: Long? = null,
    val playlistName: String? = null
)

data class TrackChangeResult(
    val warning: String? = null
)

class LegatoApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    suspend fun discoverServer(): String? = withContext(Dispatchers.IO) {
        for (baseUrl in ServerConfig.baseUrls()) {
            val ok = runCatching {
                val req = Request.Builder().url("$baseUrl/health").get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use false
                    val body = resp.body?.string().orEmpty()
                    body.contains("\"ok\"") || body.contains("legato-server")
                }
            }.getOrDefault(false)
            if (ok) return@withContext baseUrl
        }
        null
    }

    suspend fun fetchManifest(baseUrl: String): ManifestResult = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$baseUrl/manifest").get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Falha ao buscar manifesto: HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            parseManifest(body)
        }
    }

    suspend fun uploadTrack(
        baseUrl: String,
        file: File,
        playlist: String,
        mimeType: String = "audio/mpeg",
        displayName: String = file.name
    ): String = withContext(Dispatchers.IO) {
        val safeName = displayName.substringAfterLast('/').substringAfterLast('\\').ifBlank { file.name }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("playlist", playlist)
            .addFormDataPart(
                "file",
                safeName,
                file.asRequestBody(mimeType.toMediaTypeOrNull())
            )
            .build()
        val req = Request.Builder().url("$baseUrl/upload").post(body).build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Falha no upload (HTTP ${resp.code}): $text")
            text
        }
    }

    suspend fun applyTrackChange(
        baseUrl: String,
        change: TrackChangeRequest
    ): TrackChangeResult = withContext(Dispatchers.IO) {
        val root = JSONObject().apply {
            put("track_id", change.trackId)
            put("operation", change.operation)
            val playlist = JSONObject()
            change.playlistId?.takeIf { it > 0 }?.let { playlist.put("id", it) }
            change.playlistName?.takeIf { it.isNotBlank() }?.let { playlist.put("name", it) }
            if (playlist.length() > 0) put("playlist", playlist)
        }
        val body = root.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull())
        val req = Request.Builder().url("$baseUrl/tracks/changes").post(body).build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("Falha ao salvar alteração (HTTP ${resp.code}): $text")
            val json = runCatching { JSONObject(text) }.getOrNull()
                ?: error("Resposta inválida ao salvar alteração: $text")
            if (json.optString("status") != "ok") error("Falha ao salvar alteração: $text")
            TrackChangeResult(warning = json.optString("warning").takeIf { it.isNotBlank() })
        }
    }

    suspend fun downloadTrack(
        baseUrl: String,
        trackId: String,
        destFile: File,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ) = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$baseUrl/tracks/$trackId/download").get().build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Falha no download ($trackId): HTTP ${resp.code}")
            val body = resp.body ?: error("Resposta vazia no download")
            val total = body.contentLength()
            destFile.parentFile?.mkdirs()
            val tmp = File(destFile.parentFile, destFile.name + ".tmp")
            body.byteStream().use { input ->
                FileOutputStream(tmp).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var readTotal = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        readTotal += n
                        onProgress(readTotal, total)
                    }
                    output.flush()
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!tmp.renameTo(destFile)) {
                tmp.copyTo(destFile, overwrite = true)
                tmp.delete()
            }
        }
    }

    private fun parseManifest(body: String): ManifestResult {
        val root = JSONObject(body)
        val serverTime = root.optString("server_time")
        val playlistsJson = root.optJSONArray("playlists") ?: org.json.JSONArray()
        val tracksJson = root.optJSONArray("tracks") ?: org.json.JSONArray()

        val playlists = buildList {
            for (i in 0 until playlistsJson.length()) {
                val p = playlistsJson.getJSONObject(i)
                add(
                    PlaylistEntity(
                        id = p.optLong("id"),
                        name = p.optString("name"),
                        createdAt = p.optString("created_at"),
                        updatedAt = p.optString("updated_at")
                    )
                )
            }
        }

        val tracks = buildList {
            for (i in 0 until tracksJson.length()) {
                val t = tracksJson.getJSONObject(i)
                add(
                    TrackEntity(
                        id = t.optString("id"),
                        playlistId = t.optLong("playlist_id"),
                        playlistName = t.optString("playlist_name"),
                        title = t.optString("title"),
                        artist = t.optString("artist"),
                        album = t.optString("album"),
                        durationSeconds = if (t.has("duration_seconds") && !t.isNull("duration_seconds")) t.optInt("duration_seconds") else null,
                        format = t.optString("format"),
                        mimeType = t.optString("mime_type"),
                        fileSize = t.optLong("file_size"),
                        contentHash = t.optString("content_hash"),
                        hasCover = t.optBoolean("has_cover"),
                        updatedAt = t.optString("updated_at"),
                        originalFilename = t.optString("original_filename"),
                        localPath = null,
                        downloaded = false
                    )
                )
            }
        }

        return ManifestResult(serverTime = serverTime, playlists = playlists, tracks = tracks)
    }
}
