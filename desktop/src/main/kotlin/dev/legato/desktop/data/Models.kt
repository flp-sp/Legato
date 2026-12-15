package dev.legato.desktop.data

data class Playlist(
    val id: Long,
    val name: String,
    val createdAt: String = "",
    val updatedAt: String = ""
)

data class Track(
    val id: String,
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

fun Track.displayTitle(): String {
    val fromOriginal = originalFilename.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.', originalFilename).trim()
    if (fromOriginal.isNotBlank()) return fromOriginal
    if (title.isNotBlank()) return title
    return "Sem título"
}

data class PlaylistSummary(
    val name: String,
    val trackCount: Int
)
