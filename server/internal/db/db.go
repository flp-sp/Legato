package db

import (
	"database/sql"
	"fmt"
)

// Open abre (ou cria) o banco SQLite do Legato.
// A implementação completa (driver/migrations) será adicionada na Etapa 1.
func Open(path string) (*sql.DB, error) {
	_ = path
	return nil, fmt.Errorf("db.Open ainda não implementado (Etapa 1): configure o driver SQLite e as migrations")
}
