PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS playlists (
    id              INTEGER PRIMARY KEY AUTOINCREMENT,
    name            TEXT NOT NULL,
    name_normalized TEXT NOT NULL UNIQUE,
    created_at      TEXT NOT NULL,
    updated_at      TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS tracks (
    id                TEXT PRIMARY KEY,
    playlist_id       INTEGER NOT NULL REFERENCES playlists(id),
    title             TEXT NOT NULL,
    artist            TEXT NOT NULL DEFAULT '',
    album             TEXT NOT NULL DEFAULT '',
    album_artist      TEXT NOT NULL DEFAULT '',
    track_number      INTEGER,
    track_total       INTEGER,
    year              TEXT NOT NULL DEFAULT '',
    genre             TEXT NOT NULL DEFAULT '',
    duration_seconds  INTEGER,
    format            TEXT NOT NULL DEFAULT '',
    mime_type         TEXT NOT NULL DEFAULT '',
    file_size         INTEGER NOT NULL,
    content_hash      TEXT NOT NULL UNIQUE,
    storage_path      TEXT NOT NULL,
    original_filename TEXT NOT NULL DEFAULT '',
    has_cover         INTEGER NOT NULL DEFAULT 0,
    created_at        TEXT NOT NULL,
    updated_at        TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_tracks_playlist_id ON tracks(playlist_id);
CREATE INDEX IF NOT EXISTS idx_tracks_updated_at ON tracks(updated_at);

INSERT OR IGNORE INTO playlists (id, name, name_normalized, created_at, updated_at)
VALUES (1, 'Geral', 'geral', strftime('%Y-%m-%dT%H:%M:%fZ', 'now'), strftime('%Y-%m-%dT%H:%M:%fZ', 'now'));
