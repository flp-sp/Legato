package dev.legato.desktop.data

import java.io.File

data class SyncDiff(
    val newTracks: List<Track> = emptyList(),
    val removedTracks: List<Track> = emptyList(),
    val changedTracks: List<Track> = emptyList()
) {
    val hasChanges: Boolean get() = newTracks.isNotEmpty() || removedTracks.isNotEmpty() || changedTracks.isNotEmpty()
}

data class SyncCheckResult(
    val serverBaseUrl: String,
    val diff: SyncDiff,
    val remoteTracks: List<Track>,
    val remotePlaylists: List<Playlist>
)

data class SyncProgress(
    val phase: String,
    val current: Int = 0,
    val total: Int = 0,
    val trackTitle: String? = null,
    val bytesRead: Long = 0,
    val totalBytes: Long = -1
)

class SyncRepository(
    private val store: Store = Store(),
    private val api: LegatoApi = LegatoApi()
) {
    private fun musicDir(): File = AppPaths.musicDir()

    fun checkServerAndDiff(): SyncCheckResult? {
        val baseUrl = api.discoverServer() ?: return null
        val manifest = api.fetchManifest(baseUrl)
        val local = store.listAllTracks().associateBy { it.id }

        val newTracks = mutableListOf<Track>()
        val changedTracks = mutableListOf<Track>()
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
        return SyncCheckResult(
            serverBaseUrl = baseUrl,
            diff = SyncDiff(newTracks = newTracks, removedTracks = removedTracks, changedTracks = changedTracks),
            remoteTracks = manifest.tracks,
            remotePlaylists = manifest.playlists
        )
    }

    fun performSync(result: SyncCheckResult, onProgress: (SyncProgress) -> Unit = {}) {
        val local = store.listAllTracks().associateBy { it.id }

        onProgress(SyncProgress(phase = "Removendo músicas deletadas", current = 0, total = result.diff.removedTracks.size))
        for ((index, removed) in result.diff.removedTracks.withIndex()) {
            removed.localPath?.let { path -> runCatching { File(path).takeIf { it.exists() }?.delete() } }
            runCatching { File(musicDir(), "${removed.id}.${removed.format}").takeIf { it.exists() }?.delete() }
            onProgress(SyncProgress(phase = "Removendo músicas deletadas", current = index + 1, total = result.diff.removedTracks.size, trackTitle = removed.title))
        }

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
        store.replaceManifest(result.remotePlaylists, mergedTracks)

        val pending = store.listAllTracks().filter { !it.downloaded || it.localPath.isNullOrBlank() || !File(it.localPath ?: "").exists() }
        var failures = 0
        for ((index, track) in pending.withIndex()) {
            val dest = File(musicDir(), "${track.id}.${track.format.ifBlank { "bin" }}")
            onProgress(SyncProgress(phase = "Baixando músicas", current = index, total = pending.size, trackTitle = track.title))
            try {
                api.downloadTrack(result.serverBaseUrl, track.id, dest) { bytesRead, totalBytes ->
                    onProgress(SyncProgress(phase = "Baixando músicas", current = index + 1, total = pending.size, trackTitle = track.title, bytesRead = bytesRead, totalBytes = totalBytes))
                }
                store.setTrackDownloaded(track.id, dest.absolutePath, true)
            } catch (_: Exception) {
                failures++
                runCatching { if (dest.exists()) dest.delete() }
                store.setTrackDownloaded(track.id, null, false)
                onProgress(SyncProgress(phase = "Baixando músicas (falhas: $failures)", current = index + 1, total = pending.size, trackTitle = track.title))
            }
        }

        onProgress(SyncProgress(phase = if (failures == 0) "Concluído" else "Concluído com falhas ($failures)", current = pending.size, total = pending.size))
    }

    fun applyTrackChange(change: TrackChangeRequest): TrackChangeResult {
        val baseUrl = api.discoverServer() ?: error("Servidor não encontrado para salvar alteração")
        return api.applyTrackChange(baseUrl, change)
    }

    fun uploadAudio(file: File, playlist: String): String {
        val baseUrl = api.discoverServer() ?: error("Servidor não encontrado para upload")
        return api.uploadTrack(baseUrl = baseUrl, file = file, playlist = playlist.ifBlank { "Geral" })
    }

    fun listDownloadedTracks(): List<Track> = store.listDownloadedTracks()

    fun pendingDownloadTracks(): List<Track> = store.listAllTracks().filter { !it.downloaded || it.localPath.isNullOrBlank() || !File(it.localPath ?: "").exists() }
}
