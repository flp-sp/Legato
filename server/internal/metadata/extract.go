package metadata

import (
	"io"
	"os"
	"path/filepath"
	"strconv"
	"strings"

	"github.com/dhowden/tag"
)

type Info struct {
	Title       string
	Artist      string
	Album       string
	AlbumArtist string
	TrackNumber *int
	TrackTotal  *int
	Year        string
	Genre       string
	HasCover    bool
}

// Extract lê metadados de tags do arquivo. Campos ausentes retornam vazio.
// O chamador deve aplicar fallbacks (ex.: título = nome do arquivo).
func Extract(path string, fallbackTitle string) Info {
	info := Info{Title: strings.TrimSpace(fallbackTitle)}

	f, err := os.Open(path)
	if err != nil {
		return info
	}
	defer f.Close()

	m, err := tag.ReadFrom(f)
	if err != nil {
		return info
	}

	if v := strings.TrimSpace(m.Title()); v != "" {
		info.Title = v
	}
	info.Artist = strings.TrimSpace(m.Artist())
	info.Album = strings.TrimSpace(m.Album())
	info.AlbumArtist = strings.TrimSpace(m.AlbumArtist())
	info.Genre = strings.TrimSpace(m.Genre())

	n, total := m.Track()
	if n > 0 {
		info.TrackNumber = intPtr(n)
	}
	if total > 0 {
		info.TrackTotal = intPtr(total)
	}
	if y := m.Year(); y > 0 {
		info.Year = fmtInt(y)
	}
	if pic := m.Picture(); pic != nil && len(pic.Data) > 0 {
		info.HasCover = true
	}

	// Alguns arquivos expõem título vazio mas nome útil; manter fallback.
	if strings.TrimSpace(info.Title) == "" {
		info.Title = strings.TrimSpace(fallbackTitle)
	}
	return info
}

func FallbackTitle(filename string) string {
	base := filepath.Base(filename)
	ext := filepath.Ext(base)
	name := strings.TrimSpace(strings.TrimSuffix(base, ext))
	if name == "" {
		return "Sem título"
	}
	return name
}

func intPtr(v int) *int { return &v }

func fmtInt(v int) string {
	return strconv.Itoa(v)
}

// ExtractCover lê a arte embutida (capa) do arquivo, se existir.
func ExtractCover(path string) ([]byte, string, bool) {
	f, err := os.Open(path)
	if err != nil {
		return nil, "", false
	}
	defer f.Close()

	m, err := tag.ReadFrom(f)
	if err != nil {
		return nil, "", false
	}
	pic := m.Picture()
	if pic == nil || len(pic.Data) == 0 {
		return nil, "", false
	}
	mimeType := strings.TrimSpace(pic.MIMEType)
	if mimeType == "" {
		mimeType = "image/jpeg"
	}
	return pic.Data, mimeType, true
}
