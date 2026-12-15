package model

type Playlist struct {
	ID             int64  `json:"id"`
	Name           string `json:"name"`
	NameNormalized string `json:"-"`
	CreatedAt      string `json:"created_at"`
	UpdatedAt      string `json:"updated_at"`
}

type Track struct {
	ID               string `json:"id"`
	PlaylistID       int64  `json:"playlist_id"`
	PlaylistName     string `json:"playlist_name,omitempty"`
	Title            string `json:"title"`
	Artist           string `json:"artist"`
	Album            string `json:"album"`
	AlbumArtist      string `json:"album_artist,omitempty"`
	TrackNumber      *int   `json:"track_number,omitempty"`
	TrackTotal       *int   `json:"track_total,omitempty"`
	Year             string `json:"year,omitempty"`
	Genre            string `json:"genre,omitempty"`
	DurationSeconds  *int   `json:"duration_seconds,omitempty"`
	Format           string `json:"format"`
	MimeType         string `json:"mime_type,omitempty"`
	FileSize         int64  `json:"file_size"`
	ContentHash      string `json:"content_hash"`
	OriginalFilename string `json:"original_filename,omitempty"`
	HasCover         bool   `json:"has_cover"`
	CreatedAt        string `json:"created_at"`
	UpdatedAt        string `json:"updated_at"`
}

type Manifest struct {
	ServerTime string     `json:"server_time"`
	Playlists  []Playlist `json:"playlists"`
	Tracks     []Track    `json:"tracks"`
}
