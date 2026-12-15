package main

import (
	"fmt"
	"log"
	"net/http"
	"os"

	"github.com/legato/server/internal/config"
	"github.com/legato/server/internal/db"
	"github.com/legato/server/internal/httpapi"
	"github.com/legato/server/internal/store"
)

func main() {
	cfg := config.FromEnv()

	if err := os.MkdirAll(cfg.DataDir, 0o755); err != nil {
		log.Fatalf("erro ao criar diretório de dados: %v", err)
	}

	database, err := db.Open(cfg.DBPath)
	if err != nil {
		log.Fatalf("erro ao abrir banco: %v", err)
	}
	defer database.Close()

	st := store.New(database)
	if err := st.EnsureDefaultPlaylist(); err != nil {
		log.Fatalf("erro ao garantir playlist Geral: %v", err)
	}
	if removed, err := st.CleanupMissingTrackFiles(); err != nil {
		log.Printf("aviso: falha ao limpar registros sem arquivo: %v", err)
	} else if removed > 0 {
		log.Printf("limpeza: %d registro(s) removido(s) por arquivo ausente em data/", removed)
	}

	api := &httpapi.API{Store: st, DataDir: cfg.DataDir}
	mux := httpapi.NewMux(api)

	log.Printf("legato-server iniciando em %s (db=%s, data=%s)", cfg.Addr(), cfg.DBPath, cfg.DataDir)
	fmt.Println("Aviso: não exponha este servidor diretamente à internet.")

	if err := http.ListenAndServe(cfg.Addr(), mux); err != nil {
		log.Fatal(err)
	}
}
