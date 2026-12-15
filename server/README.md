# Legato Server (MVP)

Servidor do Legato em Go + SQLite.

## Estado

Etapa 1 (MVP servidor) em implementação inicial:

- `GET /health` — status do servidor
- `GET /manifest` — manifesto de sync (playlists + músicas + metadados)
- `GET /playlists` — lista playlists
- `POST /upload` — upload de música (`multipart/form-data`, campos `file` e `playlist`)
- `GET /tracks/{id}/download` — download do arquivo para sync local (não é streaming de reprodução)
- `GET /tracks/{id}/cover` — capa embutida (quando existir)

## Configuração

Constantes padrão (código):

- Porta: `4747` (`internal/config/config.go`)
- Bind: `0.0.0.0`

Variáveis de ambiente opcionais (desenvolvimento):

- `LEGATO_HOST`
- `LEGATO_PORT`
- `LEGATO_DB_PATH` (padrão: `./data/legato.db`)
- `LEGATO_DATA_DIR` (padrão: `./data/music`)

## Dependências

O projeto usa:

- `modernc.org/sqlite` (driver SQLite pure Go)
- `github.com/dhowden/tag` (leitura de tags de áudio)

Antes de compilar pela primeira vez, rode:

```bash
cd server
go mod tidy
```

## Executar

> Requer Go instalado.

```bash
cd server
go mod tidy
go run ./cmd/legato-server
```

Health check:

```bash
curl http://localhost:4747/health
```

Exemplo de upload:

```bash
curl -F "file=@/caminho/musica.mp3" -F "playlist=Geral" http://localhost:4747/upload
```

## Convenções

- Não expor publicamente sem rede privada (LAN/Tailscale).
- Sem streaming de reprodução no MVP (download apenas para sync).
- DB é a fonte da verdade.
