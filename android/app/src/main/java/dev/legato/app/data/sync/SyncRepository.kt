package dev.legato.app.data.sync

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.legato.app.data.local.LegatoDatabase
import dev.legato.app.data.local.TrackEntity
import dev.legato.app.data.remote.LegatoApi
import dev.legato.app.data.remote.TrackChangeRequest
import dev.legato.app.data.remote.TrackChangeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class SyncDiff(
    val newTracks: List<TrackEntity> = emptyList(),
    val removedTracks: List<TrackEntity> = emptyList(),
    val changedTracks: List<TrackEntity> = emptyList()
) {
    val hasChanges: Boolean get() = newTracks.isNotEmpty() || removedTracks.isNotEmpty() || changedTracks.isNotEmpty()
}

data class SyncCheckResult(
    val serverBaseUrl: String,
    val diff: SyncDiff,
    val remoteTracks: List<TrackEntity>,
    val remotePlaylists: List<dev.legato.app.data.local.PlaylistEntity>
)

data class SyncProgress(
    val phase: String,
    val current: Int = 0,
    val total: Int = 0,
    val trackTitle: String? = null,
    val bytesRead: Long = 0,
    val totalBytes: Long = -1
)

class SyncRepository(private val context: Context) {
    private val db = LegatoDatabase.get(context)
    private val dao = db.dao()
    private val api = LegatoApi()

    private fun musicDir(): File = File(context.filesDir, "music").also { it.mkdirs() }

    suspend fun checkServerAndDiff(): SyncCheckResult? = withContext(Dispatchers.IO) {
        val baseUrl = api.discoverServer() ?: return@withContext null
        val manifest = api.fetchManifest(baseUrl)
        val local = dao.listAllTracks().associateBy { it.id }

        val newTracks = mutableListOf<TrackEntity>()
        val changedTracks = mutableListOf<TrackEntity>()
        val remoteIds = manifest.tracks.map { it.id }.toSet()

        for (remote in manifest.tracks) {
            val existing = local[remote.id]
            if (existing == null) {
                newTracks += remote
            } else {
                val sameContent = existing.contentHash == remote.contentHash
                val hasLocalFile = !existing.localPath.isNullOrBlank() && File(existing.localPath).exists()
                val needsDownload = !sameContent || !existing.downloaded || !hasLocalFile
                val metadataChanged = existing.updatedAt != remote.updatedAt ||
                    existing.playlistId != remote.playlistId ||
                    existing.title != remote.title ||
                    existing.artist != remote.artist ||
                    existing.album != remote.album
                if (needsDownload || metadataChanged) {
                    changedTracks += remote.copy(
                        localPath = if (sameContent && hasLocalFile) existing.localPath else null,
                        downloaded = sameContent && hasLocalFile && existing.downloaded
                    )
                }
            }
        }

        val removedTracks = local.values.filter { it.id !in remoteIds }
        SyncCheckResult(
            serverBaseUrl = baseUrl,
            diff = SyncDiff(newTracks = newTracks, removedTracks = removedTracks, changedTracks = changedTracks),
            remoteTracks = manifest.tracks,
            remotePlaylists = manifest.playlists
        )
    }

    suspend fun performSync(
        result: SyncCheckResult,
        onProgress: (SyncProgress) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val local = dao.listAllTracks().associateBy { it.id }

        // 1) Remover músicas deletadas no servidor (após sync confirmada)
        onProgress(SyncProgress(phase = "Removendo músicas deletadas", current = 0, total = result.diff.removedTracks.size))
        for ((index, removed) in result.diff.removedTracks.withIndex()) {
            removed.localPath?.let { path ->
                runCatching { File(path).takeIf { it.exists() }?.delete() }
            }
            // também remove arquivo padrão se existir
            runCatching {
                File(musicDir(), "${removed.id}.${removed.format}").takeIf { it.exists() }?.delete()
            }
            onProgress(
                SyncProgress(
                    phase = "Removendo músicas deletadas",
                    current = index + 1,
                    total = result.diff.removedTracks.size,
                    trackTitle = removed.title
                )
            )
        }

        // 2) Atualizar manifesto local (merge preservando downloads válidos)
        onProgress(SyncProgress(phase = "Atualizando biblioteca local"))
        val mergedTracks = result.remoteTracks.map { remote ->
            val existing = local[remote.id]
            val sameContent = existing?.contentHash == remote.contentHash
            val existingFile = existing?.localPath?.let { File(it) }?.takeIf { it.exists() }
            if (sameContent && existingFile != null && existing.downloaded) {
                remote.copy(localPath = existing.localPath, downloaded = true)
            } else {
                if (existing?.localPath != null && !sameContent) {
                    runCatching { File(existing.localPath).takeIf { it.exists() }?.delete() }
                }
                remote.copy(localPath = null, downloaded = false)
            }
        }
        dao.replaceManifest(result.remotePlaylists, mergedTracks)

        // 3) Baixar arquivos faltantes
        val pending = dao.listAllTracks().filter { !it.downloaded || it.localPath.isNullOrBlank() || !File(it.localPath ?: "").exists() }
        var failures = 0
        for ((index, track) in pending.withIndex()) {
            val dest = File(musicDir(), "${track.id}.${track.format.ifBlank { "bin" }}")
            onProgress(
                SyncProgress(
                    phase = "Baixando músicas",
                    current = index,
                    total = pending.size,
                    trackTitle = track.title
                )
            )
            try {
                api.downloadTrack(result.serverBaseUrl, track.id, dest) { bytesRead, totalBytes ->
                    onProgress(
                        SyncProgress(
                            phase = "Baixando músicas",
                            current = index + 1,
                            total = pending.size,
                            trackTitle = track.title,
                            bytesRead = bytesRead,
                            totalBytes = totalBytes
                        )
                    )
                }
                dao.setTrackDownloaded(track.id, dest.absolutePath, true)
            } catch (_: Exception) {
                failures++
                runCatching { if (dest.exists()) dest.delete() }
                dao.setTrackDownloaded(track.id, null, false)
                onProgress(
                    SyncProgress(
                        phase = "Baixando músicas (falhas: $failures)",
                        current = index + 1,
                        total = pending.size,
                        trackTitle = track.title
                    )
                )
            }
        }

        onProgress(
            SyncProgress(
                phase = if (failures == 0) "Concluído" else "Concluído com falhas ($failures)",
                current = pending.size,
                total = pending.size
            )
        )
    }

    suspend fun applyTrackChange(change: TrackChangeRequest): TrackChangeResult = withContext(Dispatchers.IO) {
        val baseUrl = api.discoverServer() ?: error("Servidor não encontrado para salvar alteração")
        api.applyTrackChange(baseUrl, change)
    }

    suspend fun uploadAudio(uri: Uri, playlist: String): String = withContext(Dispatchers.IO) {
        val baseUrl = api.discoverServer() ?: error("Servidor não encontrado para upload")
        val displayName = (queryDisplayName(uri) ?: "audio.mp3")
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .ifBlank { "audio.mp3" }
        val mime = context.contentResolver.getType(uri) ?: "audio/mpeg"
        val ext = displayName.substringAfterLast('.', "")
        val temp = File.createTempFile("legato-upload-", if (ext.isNotBlank()) ".$ext" else null, context.cacheDir)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(temp).use { output -> input.copyTo(output) }
        } ?: error("Não foi possível ler o arquivo selecionado")
        try {
            api.uploadTrack(
                baseUrl = baseUrl,
                file = temp,
                playlist = playlist.ifBlank { "Geral" },
                mimeType = mime,
                displayName = displayName
            )
        } finally {
            temp.delete()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) return c.getString(idx)
        }
        return null
    }

    suspend fun listDownloadedTracks() = withContext(Dispatchers.IO) { dao.listDownloadedTracks() }

    suspend fun pendingDownloadTracks() = withContext(Dispatchers.IO) {
        dao.listAllTracks().filter { !it.downloaded || it.localPath.isNullOrBlank() || !File(it.localPath ?: "").exists() }
    }
}
