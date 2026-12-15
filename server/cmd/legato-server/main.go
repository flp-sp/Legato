package main

import (
	"fmt"
	"log"
	"net/http"

	"github.com/legato/server/internal/config"
	"github.com/legato/server/internal/httpapi"
)

func main() {
	cfg := config.FromEnv()
	mux := httpapi.NewMux()

	log.Printf("legato-server iniciando em %s (db=%s, data=%s)", cfg.Addr(), cfg.DBPath, cfg.DataDir)
	fmt.Println("Aviso: não exponha este servidor diretamente à internet.")

	if err := http.ListenAndServe(cfg.Addr(), mux); err != nil {
		log.Fatal(err)
	}
}
