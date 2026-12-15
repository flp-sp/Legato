package store

import (
	"errors"
	"testing"

	"github.com/legato/server/internal/db"
)

func TestNormalizeName(t *testing.T) {
	tests := []struct {
		in   string
		want string
	}{
		{"Geral", "geral"},
		{"  Rock   Nacional  ", "rock nacional"},
		{"", ""},
		{"  ", ""},
	}

	for _, tt := range tests {
		if got := NormalizeName(tt.in); got != tt.want {
			t.Fatalf("NormalizeName(%q) = %q; want %q", tt.in, got, tt.want)
		}
	}
}

func newTestStore(t *testing.T) *Store {
	t.Helper()
	database, err := db.Open(":memory:")
	if err != nil {
		t.Fatalf("abrir banco de teste: %v", err)
	}
	t.Cleanup(func() { _ = database.Close() })
	s := New(database)
	if err := s.EnsureDefaultPlaylist(); err != nil {
		t.Fatalf("garantir playlist padrão: %v", err)
	}
	return s
}

func createTestTrack(t *testing.T, s *Store, id, hash, storagePath string) {
	t.Helper()
	_, err := s.CreateTrack(CreateTrackInput{
		ID:           id,
		PlaylistID:   1,
		Title:        id,
		FileSize:     1,
		ContentHash:  hash,
		StoragePath:  storagePath,
		OriginalFilename: id + ".mp3",
	})
	if err != nil {
		t.Fatalf("criar música de teste: %v", err)
	}
}

func TestApplyTrackChangeDelete(t *testing.T) {
	s := newTestStore(t)
	createTestTrack(t, s, "track-delete", "hash-delete", "/tmp/legato-track-delete.mp3")

	result, err := s.ApplyTrackChange(TrackChangeInput{TrackID: "track-delete", Operation: "delete"})
	if err != nil {
		t.Fatalf("excluir música: %v", err)
	}
	if result.StoragePath != "/tmp/legato-track-delete.mp3" {
		t.Fatalf("storage_path = %q; want %q", result.StoragePath, "/tmp/legato-track-delete.mp3")
	}
	if _, err := s.GetTrackByID("track-delete"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("música ainda existe após exclusão: %v", err)
	}
}

func TestApplyTrackChangeMoveCreatesPlaylist(t *testing.T) {
	s := newTestStore(t)
	createTestTrack(t, s, "track-move", "hash-move", "/tmp/legato-track-move.mp3")

	result, err := s.ApplyTrackChange(TrackChangeInput{
		TrackID:      "track-move",
		Operation:    "move",
		PlaylistName: "Nova Playlist",
	})
	if err != nil {
		t.Fatalf("mover música: %v", err)
	}
	if result.Playlist.Name != "Nova Playlist" || result.Playlist.ID <= 0 {
		t.Fatalf("playlist retornada inválida: %+v", result.Playlist)
	}
	track, err := s.GetTrackByID("track-move")
	if err != nil {
		t.Fatalf("buscar música movida: %v", err)
	}
	if track.PlaylistID != result.Playlist.ID || track.PlaylistName != "Nova Playlist" {
		t.Fatalf("playlist da música = %q (%d); want %q (%d)", track.PlaylistName, track.PlaylistID, "Nova Playlist", result.Playlist.ID)
	}
}

func TestApplyTrackChangeMoveNotFoundIsAtomic(t *testing.T) {
	s := newTestStore(t)

	_, err := s.ApplyTrackChange(TrackChangeInput{
		TrackID:      "inexistente",
		Operation:    "move",
		PlaylistName: "Playlist que nao deve existir",
	})
	if !errors.Is(err, ErrNotFound) {
		t.Fatalf("erro = %v; want ErrNotFound", err)
	}
	playlists, err := s.ListPlaylists()
	if err != nil {
		t.Fatalf("listar playlists: %v", err)
	}
	for _, p := range playlists {
		if p.Name == "Playlist que nao deve existir" {
			t.Fatal("playlist criada apesar de falha na movimentação (transaction não revertida)")
		}
	}
}

func TestApplyTrackChangeRejectsInvalidOperation(t *testing.T) {
	s := newTestStore(t)
	createTestTrack(t, s, "track-invalid", "hash-invalid", "/tmp/legato-track-invalid.mp3")

	if _, err := s.ApplyTrackChange(TrackChangeInput{TrackID: "track-invalid", Operation: "explode"}); err == nil {
		t.Fatal("operação inválida deveria falhar")
	}
	if _, err := s.GetTrackByID("track-invalid"); err != nil {
		t.Fatalf("música deveria continuar intacta: %v", err)
	}
}
