package httpapi

import "net/http"

// NewMux registra as rotas HTTP do servidor Legato.
func NewMux() *http.ServeMux {
	mux := http.NewServeMux()
	mux.HandleFunc("GET /health", HealthHandler)
	return mux
}
