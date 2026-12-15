#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

PID_FILE="$ROOT_DIR/.legato-server.pid"
LOG_FILE="$ROOT_DIR/legato-server.log"
BIN="$ROOT_DIR/bin/legato-server"

if [[ -f "$PID_FILE" ]]; then
  PID="$(cat "$PID_FILE" 2>/dev/null || true)"
  if [[ -n "$PID" ]] && kill -0 "$PID" 2>/dev/null; then
    echo "Servidor já está rodando (PID $PID)."
    exit 0
  fi
  rm -f "$PID_FILE"
fi

mkdir -p "$ROOT_DIR/bin"
echo "==> Compilando servidor..."
go build -o "$BIN" ./cmd/legato-server

echo "==> Iniciando servidor..."
nohup "$BIN" >>"$LOG_FILE" 2>&1 &
PID=$!
echo "$PID" > "$PID_FILE"

sleep 1
if kill -0 "$PID" 2>/dev/null; then
  echo "Servidor iniciado (PID $PID)."
  echo "Log: $LOG_FILE"
else
  echo "Falha ao iniciar. Veja o log: $LOG_FILE" >&2
  rm -f "$PID_FILE"
  exit 1
fi
