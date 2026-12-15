# Legato Server (MVP)

Servidor do Legato em Go + SQLite.

## Estado

Base inicial da Etapa 0. O servidor sobe com endpoint de health; banco/migrations e endpoints de sync/upload/download entram nas próximas etapas.

## Configuração

Constantes padrão (código):

- Porta: `4747` (`internal/config/config.go`)
- Bind: `0.0.0.0`

Variáveis de ambiente opcionais (desenvolvimento):

- `LEGATO_HOST`
- `LEGATO_PORT`
- `LEGATO_DB_PATH` (padrão: `./data/legato.db`)
- `LEGATO_DATA_DIR` (padrão: `./data/music`)

## Executar

> Requer Go instalado.

```bash
cd server
go run ./cmd/legato-server
```

Health check:

```bash
curl http://localhost:4747/health
```

## Convenções

- Não expor publicamente sem rede privada (LAN/Tailscale).
- Sem streaming de áudio no MVP.
- DB é a fonte da verdade.
