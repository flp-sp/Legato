package store

import (
	"database/sql"
	"errors"
	"fmt"
	"os"
	"strings"
	"time"

	"github.com/legato/server/internal/model"
)

var ErrNotFound = errors.New("não encontrado")

type Store struct {
	DB *sql.DB
}

func New(db *sql.DB) *Store {
	return &Store{DB: db}
}

func NormalizeName(name string) string {
	return strings.ToLower(strings.Join(strings.Fields(strings.TrimSpace(name)), " "))
}

func nowUTC() string {
	return time.Now().UTC().Format(time.RFC3339Nano)
}

func (s *Store) EnsureDefaultPlaylist() error {
	_, err := s.DB.Exec(`
		INSERT OR IGNORE INTO playlists (id, name, name_normalized, created_at, updated_at)
		VALUES (1, 'Geral', 'geral', ?, ?)
	`, nowUTC(), nowUTC())
	return err
}

func (s *Store) ListPlaylists() ([]model.Playlist, error) {
	rows, err := s.DB.Query(`SELECT id, name, name_normalized, created_at, updated_at FROM playlists ORDER BY CASE WHEN id = 1 THEN 0 ELSE 1 END, name COLLATE NOCASE`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()

	var out []model.Playlist
	for rows.Next() {
		var p model.Playlist
		if err := rows.Scan(&p.ID, &p.Name, &p.NameNormalized, &p.CreatedAt, &p.UpdatedAt); err != nil {
			return nil, err
		}
		out = append(out, p)
	}
	return out, rows.Err()
}

func (s *Store) GetOrCreatePlaylistByName(name string) (model.Playlist, error) {
	name = strings.TrimSpace(name)
	if name == "" {
		name = "Geral"
	}
	norm := NormalizeName(name)
	if norm == "" {
		norm = "geral"
		name = "Geral"
	}

	var p model.Playlist
	err := s.DB.QueryRow(`SELECT id, name, name_normalized, created_at, updated_at FROM playlists WHERE name_normalized = ?`, norm).
		Scan(&p.ID, &p.Name, &p.NameNormalized, &p.CreatedAt, &p.UpdatedAt)
	if err == nil {
		return p, nil
	}
	if !errors.Is(err, sql.ErrNoRows) {
		return model.Playlist{}, err
	}

	now := nowUTC()
	res, err := s.DB.Exec(`INSERT INTO playlists (name, name_normalized, created_at, updated_at) VALUES (?, ?, ?, ?)`, name, norm, now, now)
	if err != nil {
		// corrida simples: tenta ler de novo
		err2 := s.DB.QueryRow(`SELECT id, name, name_normalized, created_at, updated_at FROM playlists WHERE name_normalized = ?`, norm).
			Scan(&p.ID, &p.Name, &p.NameNormalized, &p.CreatedAt, &p.UpdatedAt)
		if err2 == nil {
			return p, nil
		}
		return model.Playlist{}, fmt.Errorf("criar playlist: %w", err)
	}
	id, _ := res.LastInsertId()
	return model.Playlist{ID: id, Name: name, NameNormalized: norm, CreatedAt: now, UpdatedAt: now}, nil
}

func (s *Store) FindTrackByHash(hash string) (model.Track, error) {
	return s.getTrack(`WHERE t.content_hash = ?`, hash)
}

func (s *Store) GetTrackByID(id string) (model.Track, error) {
	return s.getTrack(`WHERE t.id = ?`, id)
}

func (s *Store) getTrack(where string, arg any) (model.Track, error) {
	query := `
		SELECT t.id, t.playlist_id, p.name, t.title, t.artist, t.album, t.album_artist,
		       t.track_number, t.track_total, t.year, t.genre, t.duration_seconds,
		       t.format, t.mime_type, t.file_size, t.content_hash, t.original_filename,
		       t.has_cover, t.created_at, t.updated_at
		FROM tracks t
		JOIN playlists p ON p.id = t.playlist_id
		` + where
	var t model.Track
	var hasCover int
	err := s.DB.QueryRow(query, arg).Scan(
		&t.ID, &t.PlaylistID, &t.PlaylistName, &t.Title, &t.Artist, &t.Album, &t.AlbumArtist,
		&t.TrackNumber, &t.TrackTotal, &t.Year, &t.Genre, &t.DurationSeconds,
		&t.Format, &t.MimeType, &t.FileSize, &t.ContentHash, &t.OriginalFilename,
		&hasCover, &t.CreatedAt, &t.UpdatedAt,
	)
	if errors.Is(err, sql.ErrNoRows) {
		return model.Track{}, ErrNotFound
	}
	if err != nil {
		return model.Track{}, err
	}
	t.HasCover = hasCover == 1
	return t, nil
}

func (s *Store) ListManifest() (model.Manifest, error) {
	playlists, err := s.ListPlaylists()
	if err != nil {
		return model.Manifest{}, err
	}

	rows, err := s.DB.Query(`
		SELECT t.id, t.playlist_id, p.name, t.title, t.artist, t.album, t.album_artist,
		       t.track_number, t.track_total, t.year, t.genre, t.duration_seconds,
		       t.format, t.mime_type, t.file_size, t.content_hash, t.original_filename,
		       t.has_cover, t.created_at, t.updated_at
		FROM tracks t
		JOIN playlists p ON p.id = t.playlist_id
		ORDER BY p.name COLLATE NOCASE, t.album COLLATE NOCASE, t.track_number, t.title COLLATE NOCASE
	`)
	if err != nil {
		return model.Manifest{}, err
	}
	defer rows.Close()

	var tracks []model.Track
	for rows.Next() {
		var t model.Track
		var hasCover int
		if err := rows.Scan(
			&t.ID, &t.PlaylistID, &t.PlaylistName, &t.Title, &t.Artist, &t.Album, &t.AlbumArtist,
			&t.TrackNumber, &t.TrackTotal, &t.Year, &t.Genre, &t.DurationSeconds,
			&t.Format, &t.MimeType, &t.FileSize, &t.ContentHash, &t.OriginalFilename,
			&hasCover, &t.CreatedAt, &t.UpdatedAt,
		); err != nil {
			return model.Manifest{}, err
		}
		t.HasCover = hasCover == 1
		tracks = append(tracks, t)
	}
	if err := rows.Err(); err != nil {
		return model.Manifest{}, err
	}

	return model.Manifest{
		ServerTime: nowUTC(),
		Playlists:  playlists,
		Tracks:     tracks,
	}, nil
}

type CreateTrackInput struct {
	ID               string
	PlaylistID       int64
	Title            string
	Artist           string
	Album            string
	AlbumArtist      string
	TrackNumber      *int
	TrackTotal       *int
	Year             string
	Genre            string
	DurationSeconds  *int
	Format           string
	MimeType         string
	FileSize         int64
	ContentHash      string
	StoragePath      string
	OriginalFilename string
	HasCover         bool
}

func (s *Store) CreateTrack(in CreateTrackInput) (model.Track, error) {
	now := nowUTC()
	hasCover := 0
	if in.HasCover {
		hasCover = 1
	}
	_, err := s.DB.Exec(`
		INSERT INTO tracks (
			id, playlist_id, title, artist, album, album_artist, track_number, track_total,
			year, genre, duration_seconds, format, mime_type, file_size, content_hash,
			storage_path, original_filename, has_cover, created_at, updated_at
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
	`,
		in.ID, in.PlaylistID, in.Title, in.Artist, in.Album, in.AlbumArtist, in.TrackNumber, in.TrackTotal,
		in.Year, in.Genre, in.DurationSeconds, in.Format, in.MimeType, in.FileSize, in.ContentHash,
		in.StoragePath, in.OriginalFilename, hasCover, now, now,
	)
	if err != nil {
		return model.Track{}, err
	}
	return s.GetTrackByID(in.ID)
}

func (s *Store) GetTrackStoragePath(id string) (string, error) {
	var path string
	err := s.DB.QueryRow(`SELECT storage_path FROM tracks WHERE id = ?`, id).Scan(&path)
	if errors.Is(err, sql.ErrNoRows) {
		return "", ErrNotFound
	}
	return path, err
}

// CleanupMissingTrackFiles remove registros cujo arquivo de storage não existe mais.
// Útil quando arquivos foram removidos manualmente da pasta de dados.
func (s *Store) CleanupMissingTrackFiles() (int, error) {
	rows, err := s.DB.Query(`SELECT id, storage_path FROM tracks`)
	if err != nil {
		return 0, err
	}
	defer rows.Close()

	type missing struct {
		id   string
		path string
	}
	var miss []missing
	for rows.Next() {
		var id, path string
		if err := rows.Scan(&id, &path); err != nil {
			return 0, err
		}
		if strings.TrimSpace(path) == "" {
			miss = append(miss, missing{id: id, path: path})
			continue
		}
		if _, err := os.Stat(path); err != nil {
			if os.IsNotExist(err) {
				miss = append(miss, missing{id: id, path: path})
			}
		}
	}
	if err := rows.Err(); err != nil {
		return 0, err
	}

	for _, m := range miss {
		if _, err := s.DB.Exec(`DELETE FROM tracks WHERE id = ?`, m.id); err != nil {
			return len(miss), err
		}
	}
	return len(miss), nil
}

// TrackChangeInput descreve uma única alteração aplicada ao DB em transação.
// Operações aceitas: "delete" e "move".
type TrackChangeInput struct {
	TrackID      string
	Operation    string
	PlaylistID   int64
	PlaylistName string
}

type TrackChangeResult struct {
	StoragePath string
	Playlist    model.Playlist
}

// ApplyTrackChange aplica exclusão ou mudança de playlist de uma música.
// Toda a alteração no banco acontece em uma transação: em caso de erro, nada é persistido.
func (s *Store) ApplyTrackChange(in TrackChangeInput) (TrackChangeResult, error) {
	tx, err := s.DB.Begin()
	if err != nil {
		return TrackChangeResult{}, err
	}
	defer func() { _ = tx.Rollback() }()

	var result TrackChangeResult

	switch in.Operation {
	case "delete":
		path, err := storagePathTx(tx, in.TrackID)
		if err != nil {
			return TrackChangeResult{}, err
		}
		res, err := tx.Exec(`DELETE FROM tracks WHERE id = ?`, in.TrackID)
		if err != nil {
			return TrackChangeResult{}, err
		}
		affected, err := res.RowsAffected()
		if err != nil {
			return TrackChangeResult{}, err
		}
		if affected == 0 {
			return TrackChangeResult{}, ErrNotFound
		}
		result.StoragePath = path

	case "move":
		playlist, err := playlistForChangeTx(tx, in.PlaylistID, in.PlaylistName)
		if err != nil {
			return TrackChangeResult{}, err
		}
		res, err := tx.Exec(
			`UPDATE tracks SET playlist_id = ?, updated_at = ? WHERE id = ?`,
			playlist.ID, nowUTC(), in.TrackID,
		)
		if err != nil {
			return TrackChangeResult{}, err
		}
		affected, err := res.RowsAffected()
		if err != nil {
			return TrackChangeResult{}, err
		}
		if affected == 0 {
			// rollback também desfaz a playlist criada nesta operação
			return TrackChangeResult{}, ErrNotFound
		}
		result.Playlist = playlist

	default:
		return TrackChangeResult{}, fmt.Errorf("operação inválida: %q", in.Operation)
	}

	if err := tx.Commit(); err != nil {
		return TrackChangeResult{}, err
	}
	return result, nil
}

func storagePathTx(tx *sql.Tx, id string) (string, error) {
	var path string
	err := tx.QueryRow(`SELECT storage_path FROM tracks WHERE id = ?`, id).Scan(&path)
	if errors.Is(err, sql.ErrNoRows) {
		return "", ErrNotFound
	}
	return path, err
}

func playlistForChangeTx(tx *sql.Tx, id int64, name string) (model.Playlist, error) {
	if id > 0 {
		var p model.Playlist
		err := tx.QueryRow(`SELECT id, name, name_normalized, created_at, updated_at FROM playlists WHERE id = ?`, id).
			Scan(&p.ID, &p.Name, &p.NameNormalized, &p.CreatedAt, &p.UpdatedAt)
		if errors.Is(err, sql.ErrNoRows) {
			return model.Playlist{}, ErrNotFound
		}
		return p, err
	}

	name = strings.TrimSpace(name)
	if name == "" {
		name = "Geral"
	}
	norm := NormalizeName(name)
	if norm == "" {
		name, norm = "Geral", "geral"
	}

	var p model.Playlist
	err := tx.QueryRow(`SELECT id, name, name_normalized, created_at, updated_at FROM playlists WHERE name_normalized = ?`, norm).
		Scan(&p.ID, &p.Name, &p.NameNormalized, &p.CreatedAt, &p.UpdatedAt)
	if err == nil {
		return p, nil
	}
	if !errors.Is(err, sql.ErrNoRows) {
		return model.Playlist{}, err
	}

	now := nowUTC()
	res, err := tx.Exec(
		`INSERT INTO playlists (name, name_normalized, created_at, updated_at) VALUES (?, ?, ?, ?)`,
		name, norm, now, now,
	)
	if err != nil {
		return model.Playlist{}, fmt.Errorf("criar playlist: %w", err)
	}
	newID, err := res.LastInsertId()
	if err != nil {
		return model.Playlist{}, err
	}
	return model.Playlist{ID: newID, Name: name, NameNormalized: norm, CreatedAt: now, UpdatedAt: now}, nil
}
