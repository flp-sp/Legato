package dev.legato.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val createdAt: String,
    val updatedAt: String
)

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val playlistId: Long,
    val playlistName: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationSeconds: Int?,
    val format: String,
    val mimeType: String,
    val fileSize: Long,
    val contentHash: String,
    val hasCover: Boolean,
    val updatedAt: String,
    val originalFilename: String = "",
    val localPath: String? = null,
    val downloaded: Boolean = false
)

fun TrackEntity.displayTitle(): String {
    val fromOriginal = originalFilename.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.', originalFilename).trim()
    if (fromOriginal.isNotBlank()) return fromOriginal
    if (title.isNotBlank()) return title
    return "Sem título"
}

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val key: String,
    val value: String
)
