package dev.legato.desktop.data

import java.io.File
import java.sql.Connection
import java.sql.DriverManager

class Store(dbFile: File = AppPaths.dbFile()) {
    private val url = "jdbc:sqlite:${dbFile.absolutePath}"
    private val lock = Any()

    init {
        dbFile.parentFile?.mkdirs()
        withConn { conn ->
            conn.createStatement().use { st ->
                st.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS playlists (
                        id INTEGER PRIMARY KEY,
                        name TEXT NOT NULL,
                        created_at TEXT NOT NULL DEFAULT '',
                        updated_at TEXT NOT NULL DEFAULT ''
                    )
                    """.trimIndent()
                )
                st.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS tracks (
                        id TEXT PRIMARY KEY,
                        playlist_id INTEGER NOT NULL,
                        playlist_name TEXT NOT NULL,
                        title TEXT NOT NULL,
                        artist TEXT NOT NULL DEFAULT '',
                        album TEXT NOT NULL DEFAULT '',
                        duration_seconds INTEGER,
                        format TEXT NOT NULL DEFAULT '',
                        mime_type TEXT NOT NULL DEFAULT '',
                        file_size INTEGER NOT NULL DEFAULT 0,
                        content_hash TEXT NOT NULL DEFAULT '',
                        has_cover INTEGER NOT NULL DEFAULT 0,
                        updated_at TEXT NOT NULL DEFAULT '',
                        original_filename TEXT NOT NULL DEFAULT '',
                        local_path TEXT,
                        downloaded INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                st.executeUpdate(
                    """
                    CREATE TABLE IF NOT EXISTS sync_state (
                        key TEXT PRIMARY KEY,
                        value TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }
    }

    private fun <T> withConn(block: (Connection) -> T): T = synchronized(lock) {
        DriverManager.getConnection(url).use { conn -> block(conn) }
    }

    fun listAllTracks(): List<Track> = withConn { conn ->
        conn.prepareStatement("SELECT * FROM tracks ORDER BY playlist_name COLLATE NOCASE, title COLLATE NOCASE").use { ps ->
            ps.executeQuery().use { rs ->
                val out = mutableListOf<Track>()
                while (rs.next()) {
                    out += Track(
                        id = rs.getString("id"),
                        playlistId = rs.getLong("playlist_id"),
                        playlistName = rs.getString("playlist_name"),
                        title = rs.getString("title"),
                        artist = rs.getString("artist") ?: "",
                        album = rs.getString("album") ?: "",
                        durationSeconds = (rs.getObject("duration_seconds") as? Number)?.toInt(),
                        format = rs.getString("format") ?: "",
                        mimeType = rs.getString("mime_type") ?: "",
                        fileSize = rs.getLong("file_size"),
                        contentHash = rs.getString("content_hash") ?: "",
                        hasCover = rs.getInt("has_cover") == 1,
                        updatedAt = rs.getString("updated_at") ?: "",
                        originalFilename = rs.getString("original_filename") ?: "",
                        localPath = rs.getString("local_path"),
                        downloaded = rs.getInt("downloaded") == 1
                    )
                }
                out
            }
        }
    }

    fun listDownloadedTracks(): List<Track> = listAllTracks().filter { it.downloaded && !it.localPath.isNullOrBlank() && File(it.localPath).exists() }

    fun replaceManifest(playlists: List<Playlist>, tracks: List<Track>) = withConn { conn ->
        conn.autoCommit = false
        try {
            conn.createStatement().use { it.executeUpdate("DELETE FROM playlists") }
            conn.createStatement().use { it.executeUpdate("DELETE FROM tracks") }
            conn.prepareStatement(
                "INSERT INTO playlists(id, name, created_at, updated_at) VALUES(?,?,?,?)"
            ).use { ps ->
                for (p in playlists) {
                    ps.setLong(1, p.id)
                    ps.setString(2, p.name)
                    ps.setString(3, p.createdAt)
                    ps.setString(4, p.updatedAt)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
            conn.prepareStatement(
                """
                INSERT INTO tracks(
                    id, playlist_id, playlist_name, title, artist, album, duration_seconds, format, mime_type,
                    file_size, content_hash, has_cover, updated_at, original_filename, local_path, downloaded
                ) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
                """.trimIndent()
            ).use { ps ->
                for (t in tracks) {
                    ps.setString(1, t.id)
                    ps.setLong(2, t.playlistId)
                    ps.setString(3, t.playlistName)
                    ps.setString(4, t.title)
                    ps.setString(5, t.artist)
                    ps.setString(6, t.album)
                    if (t.durationSeconds == null) ps.setNull(7, java.sql.Types.INTEGER) else ps.setInt(7, t.durationSeconds)
                    ps.setString(8, t.format)
                    ps.setString(9, t.mimeType)
                    ps.setLong(10, t.fileSize)
                    ps.setString(11, t.contentHash)
                    ps.setInt(12, if (t.hasCover) 1 else 0)
                    ps.setString(13, t.updatedAt)
                    ps.setString(14, t.originalFilename)
                    ps.setString(15, t.localPath)
                    ps.setInt(16, if (t.downloaded) 1 else 0)
                    ps.addBatch()
                }
                ps.executeBatch()
            }
            conn.commit()
        } catch (e: Exception) {
            conn.rollback()
            throw e
        } finally {
            conn.autoCommit = true
        }
    }

    fun setTrackDownloaded(trackId: String, localPath: String?, downloaded: Boolean) = withConn { conn ->
        conn.prepareStatement("UPDATE tracks SET local_path = ?, downloaded = ? WHERE id = ?").use { ps ->
            ps.setString(1, localPath)
            ps.setInt(2, if (downloaded) 1 else 0)
            ps.setString(3, trackId)
            ps.executeUpdate()
        }
    }

    fun getState(key: String): String? = withConn { conn ->
        conn.prepareStatement("SELECT value FROM sync_state WHERE key = ?").use { ps ->
            ps.setString(1, key)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getString("value") else null }
        }
    }

    fun setState(key: String, value: String) = withConn { conn ->
        conn.prepareStatement(
            "INSERT INTO sync_state(key, value) VALUES(?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value"
        ).use { ps ->
            ps.setString(1, key)
            ps.setString(2, value)
            ps.executeUpdate()
        }
    }
}
