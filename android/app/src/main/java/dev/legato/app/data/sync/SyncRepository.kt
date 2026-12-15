package dev.legato.app.data.sync

import android.content.Context
import dev.legato.app.data.local.LegatoDatabase
import dev.legato.app.data.local.TrackEntity
import dev.legato.app.data.remote.LegatoApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

class SyncRepository(context: Context) {
    private val db = LegatoDatabase.get(context)
    private val dao = db.dao()
    private val api = LegatoApi()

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
                val changed = existing.contentHash != remote.contentHash ||
                    existing.updatedAt != remote.updatedAt ||
                    existing.playlistId != remote.playlistId ||
                    !existing.downloaded ||
                    existing.localPath.isNullOrBlank()
                if (changed) {
                    changedTracks += remote.copy(
                        localPath = if (existing.contentHash == remote.contentHash) existing.localPath else null,
                        downloaded = existing.contentHash == remote.contentHash && existing.downloaded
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

    suspend fun applyManifest(result: SyncCheckResult) = withContext(Dispatchers.IO) {
        val local = dao.listAllTracks().associateBy { it.id }
        val mergedTracks = result.remoteTracks.map { remote ->
            val existing = local[remote.id]
            if (existing != null && existing.contentHash == remote.contentHash) {
                remote.copy(localPath = existing.localPath, downloaded = existing.downloaded)
            } else {
                remote.copy(localPath = null, downloaded = false)
            }
        }
        dao.replaceManifest(result.remotePlaylists, mergedTracks)
    }

    suspend fun listDownloadedTracks() = withContext(Dispatchers.IO) { dao.listDownloadedTracks() }

    suspend fun pendingDownloadTracks() = withContext(Dispatchers.IO) {
        dao.listAllTracks().filter { !it.downloaded || it.localPath.isNullOrBlank() }
    }
}
