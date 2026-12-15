package dev.legato.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface LegatoDao {
    @Query("SELECT * FROM playlists ORDER BY CASE WHEN id = 1 THEN 0 ELSE 1 END, name COLLATE NOCASE")
    suspend fun listPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM tracks WHERE downloaded = 1 ORDER BY playlistName COLLATE NOCASE, album COLLATE NOCASE, title COLLATE NOCASE")
    suspend fun listDownloadedTracks(): List<TrackEntity>

    @Query("SELECT * FROM tracks ORDER BY playlistName COLLATE NOCASE, album COLLATE NOCASE, title COLLATE NOCASE")
    suspend fun listAllTracks(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getTrack(id: String): TrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylists(items: List<PlaylistEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(items: List<TrackEntity>)

    @Query("DELETE FROM playlists")
    suspend fun clearPlaylists()

    @Query("DELETE FROM tracks")
    suspend fun clearTracks()

    @Query("DELETE FROM tracks WHERE id NOT IN (:ids)")
    suspend fun deleteTracksNotIn(ids: List<String>)

    @Query("UPDATE tracks SET localPath = :localPath, downloaded = :downloaded WHERE id = :id")
    suspend fun setTrackDownloaded(id: String, localPath: String?, downloaded: Boolean)

    @Query("SELECT value FROM sync_state WHERE key = :key LIMIT 1")
    suspend fun getState(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putState(state: SyncStateEntity)

    @Transaction
    suspend fun replaceManifest(playlists: List<PlaylistEntity>, tracks: List<TrackEntity>) {
        clearPlaylists()
        upsertPlaylists(playlists)
        upsertTracks(tracks)
        val ids = tracks.map { it.id }
        if (ids.isEmpty()) {
            clearTracks()
        } else {
            deleteTracksNotIn(ids)
        }
    }
}
