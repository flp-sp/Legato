package httpapi

import (
	"errors"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/legato/server/internal/db"
	"github.com/legato/server/internal/store"
)

func newTestAPI(t *testing.T) (*API, string) {
	t.Helper()
	dir := t.TempDir()
	database, err := db.Open(filepath.Join(dir, "legato.db"))
	if err != nil {
		t.Fatalf("abrir banco de teste: %v", err)
	}
	t.Cleanup(func() { _ = database.Close() })
	s := store.New(database)
	if err := s.EnsureDefaultPlaylist(); err != nil {
		t.Fatalf("garantir playlist padrão: %v", err)
	}
	return &API{Store: s, DataDir: dir}, dir
}

func createTestTrack(t *testing.T, api *API, id, hash string) string {
	t.Helper()
	path := filepath.Join(api.DataDir, id+".mp3")
	if err := os.WriteFile(path, []byte("audio"), 0o644); err != nil {
		t.Fatalf("criar arquivo de teste: %v", err)
	}
	_, err := api.Store.CreateTrack(store.CreateTrackInput{
		ID:               id,
		PlaylistID:       1,
		Title:            id,
		FileSize:         5,
		ContentHash:      hash,
		StoragePath:      path,
		OriginalFilename: id + ".mp3",
	})
	if err != nil {
		t.Fatalf("criar música de teste: %v", err)
	}
	return path
}

func postTrackChange(api *API, body string) *httptest.ResponseRecorder {
	req := httptest.NewRequest(http.MethodPost, "/tracks/changes", strings.NewReader(body))
	rec := httptest.NewRecorder()
	NewMux(api).ServeHTTP(rec, req)
	return rec
}

func TestTrackChangesDeleteRemovesDatabaseAndFile(t *testing.T) {
	api, _ := newTestAPI(t)
	path := createTestTrack(t, api, "track-delete", "hash-delete")

	rec := postTrackChange(api, `{"track_id":"track-delete","operation":"delete"}`)
	if rec.Code != http.StatusOK {
		t.Fatalf("status = %d; body = %s", rec.Code, rec.Body.String())
	}
	if _, err := api.Store.GetTrackByID("track-delete"); !errors.Is(err, store.ErrNotFound) {
		t.Fatalf("música ainda existe no DB: %v", err)
	}
	if _, err := os.Stat(path); !os.IsNotExist(err) {
		t.Fatalf("arquivo ainda existe após exclusão: %v", err)
	}
}

func TestTrackChangesMoveCreatesPlaylist(t *testing.T) {
	api, _ := newTestAPI(t)
	createTestTrack(t, api, "track-move", "hash-move")

	rec := postTrackChange(api, `{"track_id":"track-move","operation":"move","playlist":{"name":"Nova Playlist"}}`)
	if rec.Code != http.StatusOK {
		t.Fatalf("status = %d; body = %s", rec.Code, rec.Body.String())
	}
	track, err := api.Store.GetTrackByID("track-move")
	if err != nil {
		t.Fatalf("buscar música: %v", err)
	}
	if track.PlaylistName != "Nova Playlist" {
		t.Fatalf("playlist = %q; want %q", track.PlaylistName, "Nova Playlist")
	}
}

func TestTrackChangesInvalidPayloadDoesNotChangeLibrary(t *testing.T) {
	api, _ := newTestAPI(t)
	createTestTrack(t, api, "track-invalid", "hash-invalid")

	rec := postTrackChange(api, `{"track_id":"track-invalid","operation":"explode"}`)
	if rec.Code != http.StatusBadRequest {
		t.Fatalf("status = %d; body = %s", rec.Code, rec.Body.String())
	}
	track, err := api.Store.GetTrackByID("track-invalid")
	if err != nil {
		t.Fatalf("música não deveria ter sido alterada: %v", err)
	}
	if track.PlaylistID != 1 {
		t.Fatalf("playlist_id = %d; want 1", track.PlaylistID)
	}
}
