package config

import "os"

const (
	// DefaultPort é a porta fixa do servidor Legato no MVP.
	// O cliente Android usa essa mesma porta para descoberta/conexão.
	DefaultPort = "4747"

	// DefaultHost é o endereço de bind do servidor.
	// Em uso normal, mantenha o servidor acessível apenas na LAN/Tailscale.
	DefaultHost = "0.0.0.0"
)

// Config reúne configurações de execução do servidor.
type Config struct {
	Host    string
	Port    string
	DBPath  string
	DataDir string
}

// FromEnv carrega configuração com valores padrão do MVP.
// Variáveis de ambiente são opcionais e servem para desenvolvimento local.
func FromEnv() Config {
	return Config{
		Host:    envOr("LEGATO_HOST", DefaultHost),
		Port:    envOr("LEGATO_PORT", DefaultPort),
		DBPath:  envOr("LEGATO_DB_PATH", "./data/legato.db"),
		DataDir: envOr("LEGATO_DATA_DIR", "./data/music"),
	}
}

func (c Config) Addr() string {
	return c.Host + ":" + c.Port
}

func envOr(key, fallback string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return fallback
}
