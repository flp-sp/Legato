package httpapi

import (
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"mime"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	"github.com/legato/server/internal/metadata"
	"github.com/legato/server/internal/store"
)

type API struct {
	Store   *store.Store
	DataDir string
}

func NewMux(api *API) *http.ServeMux {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health", HealthHandler)
	mux.HandleFunc("GET /manifest", api.ManifestHandler)
	mux.HandleFunc("GET /playlists", api.PlaylistsHandler)
	mux.HandleFunc("POST /tracks/changes", api.TrackChangesHandler)
	mux.HandleFunc("POST /upload", api.UploadHandler)
	mux.HandleFunc("GET /tracks/{id}/download", api.DownloadHandler)
	mux.HandleFunc("GET /tracks/{id}/cover", api.CoverHandler)
	return mux
}

func (a *API) ManifestHandler(w http.ResponseWriter, _ *http.Request) {
	m, err := a.Store.ListManifest()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "erro ao gerar manifesto")
		return
	}
	writeJSON(w, http.StatusOK, m)
}

func (a *API) PlaylistsHandler(w http.ResponseWriter, _ *http.Request) {
	items, err := a.Store.ListPlaylists()
	if err != nil {
		writeError(w, http.StatusInternalServerError, "erro ao listar playlists")
		return
	}
	writeJSON(w, http.StatusOK, map[string]any{"playlists": items})
}

type trackChangeRequest struct {
	TrackID   string `json:"track_id"`
	Operation string `json:"operation"`
	Playlist  *struct {
		ID   int64  `json:"id"`
		Name string `json:"name"`
	} `json:"playlist"`
}

// TrackChangesHandler aplica uma alteração por música: exclusão ou mudança de playlist.
// A alteração no DB é atômica (ver Store.ApplyTrackChange).
func (a *API) TrackChangesHandler(w http.ResponseWriter, r *http.Request) {
	r.Body = http.MaxBytesReader(w, r.Body, 1<<20)
	var req trackChangeRequest
	if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
		writeError(w, http.StatusBadRequest, "payload inválido")
		return
	}

	trackID := strings.TrimSpace(req.TrackID)
	operation := strings.ToLower(strings.TrimSpace(req.Operation))
	if trackID == "" {
		writeError(w, http.StatusBadRequest, "campo 'track_id' é obrigatório")
		return
	}
	if operation != "delete" && operation != "move" {
		writeError(w, http.StatusBadRequest, "operação inválida (use 'delete' ou 'move')")
		return
	}

	var playlistID int64
	var playlistName string
	if req.Playlist != nil {
		playlistID = req.Playlist.ID
		playlistName = strings.TrimSpace(req.Playlist.Name)
	}
	if operation == "move" && playlistID <= 0 && playlistName == "" {
		writeError(w, http.StatusBadRequest, "informe 'playlist' com 'id' ou 'name'")
		return
	}

	result, err := a.Store.ApplyTrackChange(store.TrackChangeInput{
		TrackID:      trackID,
		Operation:    operation,
		PlaylistID:   playlistID,
		PlaylistName: playlistName,
	})
	if err != nil {
		if errors.Is(err, store.ErrNotFound) {
			writeError(w, http.StatusNotFound, "música ou playlist não encontrada")
			return
		}
		writeError(w, http.StatusInternalServerError, "erro ao aplicar alteração: "+err.Error())
		return
	}

	response := map[string]any{
		"status":    "ok",
		"operation": operation,
		"track_id":  trackID,
	}
	var warning string
	switch operation {
	case "delete":
		path, ok := a.dataFilePath(result.StoragePath)
		if !ok {
			warning = "registro removido, mas o caminho do arquivo está fora do diretório de dados"
		} else if err := os.Remove(path); err != nil && !os.IsNotExist(err) {
			warning = fmt.Sprintf("registro removido, mas falha ao remover arquivo: %v", err)
		}
	case "move":
		response["playlist"] = result.Playlist
	}
	if warning != "" {
		response["warning"] = warning
	}
	writeJSON(w, http.StatusOK, response)
}

// dataFilePath impede que um storage_path inválido apague arquivos fora do DataDir.
func (a *API) dataFilePath(path string) (string, bool) {
	if strings.TrimSpace(path) == "" {
		return "", false
	}
	clean := filepath.Clean(path)
	base := filepath.Clean(a.DataDir)
	rel, err := filepath.Rel(base, clean)
	if err != nil || rel == ".." || strings.HasPrefix(rel, ".."+string(os.PathSeparator)) || filepath.IsAbs(rel) {
		return "", false
	}
	return clean, true
}

var allowedFormats = map[string]string{
	".mp3":  "audio/mpeg",
	".flac": "audio/flac",
	".m4a":  "audio/mp4",
	".ogg":  "audio/ogg",
	".opus": "audio/ogg",
	".wav":  "audio/wav",
}

func (a *API) UploadHandler(w http.ResponseWriter, r *http.Request) {
	// Limite simples de formulário (tamanho real também depende do proxy/cliente).
	r.Body = http.MaxBytesReader(w, r.Body, 512<<20) // 512MB
	if err := r.ParseMultipartForm(32 << 20); err != nil {
		writeError(w, http.StatusBadRequest, "upload inválido ou arquivo muito grande")
		return
	}

	file, header, err := r.FormFile("file")
	if err != nil {
		writeError(w, http.StatusBadRequest, "campo 'file' é obrigatório")
		return
	}
	defer file.Close()

	originalName := filepath.Base(header.Filename)
	ext := strings.ToLower(filepath.Ext(originalName))
	mimeType, ok := allowedFormats[ext]
	if !ok {
		writeError(w, http.StatusBadRequest, "formato não suportado no MVP (use mp3, flac, m4a, ogg, opus, wav)")
		return
	}

	playlistName := strings.TrimSpace(r.FormValue("playlist"))
	if playlistName == "" {
		playlistName = "Geral"
	}

	if err := os.MkdirAll(a.DataDir, 0o755); err != nil {
		writeError(w, http.StatusInternalServerError, "erro ao preparar armazenamento")
		return
	}

	tmp, err := os.CreateTemp(a.DataDir, ".upload-*")
	if err != nil {
		writeError(w, http.StatusInternalServerError, "erro ao armazenar arquivo")
		return
	}
	tmpPath := tmp.Name()
	cleanup := true
	defer func() {
		_ = tmp.Close()
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()

	h := sha256.New()
	size, err := io.Copy(io.MultiWriter(tmp, h), file)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "erro ao ler upload")
		return
	}
	if size <= 0 {
		writeError(w, http.StatusBadRequest, "arquivo vazio")
		return
	}
	if err := tmp.Close(); err != nil {
		writeError(w, http.StatusInternalServerError, "erro ao salvar arquivo")
		return
	}

	hash := hex.EncodeToString(h.Sum(nil))
	if existing, err := a.Store.FindTrackByHash(hash); err == nil {
		writeJSON(w, http.StatusOK, map[string]any{
			"status":    "already_exists",
			"message":   "música já existe na biblioteca (deduplicada por hash)",
			"track":     existing,
			"duplicate": true,
		})
		return
	}

	info := metadata.Extract(tmpPath, metadata.FallbackTitle(originalName))

	playlist, err := a.Store.GetOrCreatePlaylistByName(playlistName)
	if err != nil {
		writeError(w, http.StatusInternalServerError, "erro ao resolver playlist")
		return
	}

	id := newID()
	storageName := id + ext
	finalPath := filepath.Join(a.DataDir, storageName)
	if err := os.Rename(tmpPath, finalPath); err != nil {
		// fallback para cópia (ex.: fs diferente)
		if err2 := copyFile(tmpPath, finalPath); err2 != nil {
			writeError(w, http.StatusInternalServerError, "erro ao persistir arquivo")
			return
		}
		_ = os.Remove(tmpPath)
	}
	cleanup = false

	// Se o mime do sistema for mais específico, podemos usar; mas mantemos mapa MVP.
	if guessed := mime.TypeByExtension(ext); guessed != "" {
		mimeType = guessed
	}

	track, err := a.Store.CreateTrack(store.CreateTrackInput{
		ID:               id,
		PlaylistID:       playlist.ID,
		Title:            info.Title,
		Artist:           info.Artist,
		Album:            info.Album,
		AlbumArtist:      info.AlbumArtist,
		TrackNumber:      info.TrackNumber,
		TrackTotal:       info.TrackTotal,
		Year:             info.Year,
		Genre:            info.Genre,
		DurationSeconds:  nil,
		Format:           strings.TrimPrefix(ext, "."),
		MimeType:         mimeType,
		FileSize:         size,
		ContentHash:      hash,
		StoragePath:      finalPath,
		OriginalFilename: originalName,
		HasCover:         info.HasCover,
	})
	if err != nil {
		_ = os.Remove(finalPath)
		writeError(w, http.StatusInternalServerError, "erro ao salvar metadados no banco")
		return
	}

	writeJSON(w, http.StatusCreated, map[string]any{
		"status": "ok",
		"track":  track,
	})
}

func (a *API) CoverHandler(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if strings.TrimSpace(id) == "" {
		writeError(w, http.StatusBadRequest, "id inválido")
		return
	}
	path, err := a.Store.GetTrackStoragePath(id)
	if err != nil {
		if errors.Is(err, store.ErrNotFound) {
			writeError(w, http.StatusNotFound, "música não encontrada")
			return
		}
		writeError(w, http.StatusInternalServerError, "erro ao localizar arquivo")
		return
	}
	data, mimeType, ok := metadata.ExtractCover(path)
	if !ok {
		writeError(w, http.StatusNotFound, "capa não encontrada")
		return
	}
	w.Header().Set("Content-Type", mimeType)
	w.Header().Set("Content-Length", strconv.Itoa(len(data)))
	w.WriteHeader(http.StatusOK)
	_, _ = w.Write(data)
}

func (a *API) DownloadHandler(w http.ResponseWriter, r *http.Request) {
	id := r.PathValue("id")
	if strings.TrimSpace(id) == "" {
		writeError(w, http.StatusBadRequest, "id inválido")
		return
	}

	track, err := a.Store.GetTrackByID(id)
	if err != nil {
		if errors.Is(err, store.ErrNotFound) {
			writeError(w, http.StatusNotFound, "música não encontrada")
			return
		}
		writeError(w, http.StatusInternalServerError, "erro ao buscar música")
		return
	}

	path, err := a.Store.GetTrackStoragePath(id)
	if err != nil {
		if errors.Is(err, store.ErrNotFound) {
			writeError(w, http.StatusNotFound, "música não encontrada")
			return
		}
		writeError(w, http.StatusInternalServerError, "erro ao localizar arquivo")
		return
	}

	f, err := os.Open(path)
	if err != nil {
		// arquivo removido manualmente: limpa registro órfão para não quebrar syncs futuros
		_, _ = a.Store.DB.Exec(`DELETE FROM tracks WHERE id = ?`, id)
		writeError(w, http.StatusNotFound, "arquivo local não encontrado (registro órfão removido)")
		return
	}
	defer f.Close()

	ext := "." + track.Format
	name := sanitizeFilename(track.Title)
	if name == "" {
		name = track.ID
	}
	if ext != "." {
		name += ext
	}

	contentType := track.MimeType
	if contentType == "" {
		contentType = "application/octet-stream"
	}
	w.Header().Set("Content-Type", contentType)
	w.Header().Set("Content-Length", strconv.FormatInt(track.FileSize, 10))
	w.Header().Set("Content-Disposition", fmt.Sprintf("attachment; filename=%q", name))
	// Download para sync (arquivo completo). Não é endpoint de streaming de reprodução.
	http.ServeContent(w, r, name, time.Time{}, f)
}

func writeJSON(w http.ResponseWriter, status int, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(v)
}

func writeError(w http.ResponseWriter, status int, msg string) {
	writeJSON(w, status, map[string]any{"error": msg})
}

func newID() string {
	var b [16]byte
	if _, err := rand.Read(b[:]); err != nil {
		return fmt.Sprintf("%d", time.Now().UnixNano())
	}
	return hex.EncodeToString(b[:])
}

func copyFile(src, dst string) error {
	in, err := os.Open(src)
	if err != nil {
		return err
	}
	defer in.Close()
	out, err := os.Create(dst)
	if err != nil {
		return err
	}
	defer func() { _ = out.Close() }()
	if _, err := io.Copy(out, in); err != nil {
		return err
	}
	return out.Close()
}

func sanitizeFilename(name string) string {
	name = strings.TrimSpace(name)
	name = strings.ReplaceAll(name, "/", "-")
	name = strings.ReplaceAll(name, "\\", "-")
	name = strings.ReplaceAll(name, "\"", "")
	return name
}

// shim to avoid unused import issues in partial snippets? not needed.
type modelTrackShim struct{}
