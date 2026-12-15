#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PID_FILE="$ROOT_DIR/.legato-server.pid"

PORT="${LEGATO_PORT:-4747}"

if [[ -f "$PID_FILE" ]]; then
  PID="$(cat "$PID_FILE" 2>/dev/null || true)"
  if [[ -n "$PID" ]] && kill -0 "$PID" 2>/dev/null; then
    echo "==> Parando servidor (PID $PID)..."
    kill "$PID"
    for _ in $(seq 1 10); do
      if ! kill -0 "$PID" 2>/dev/null; then
        rm -f "$PID_FILE"
        echo "Servidor parado."
        exit 0
      fi
      sleep 1
    done
    echo "==> Forçando parada (PID $PID)..."
    kill -9 "$PID" 2>/dev/null || true
    rm -f "$PID_FILE"
    echo "Servidor parado."
    exit 0
  fi
  rm -f "$PID_FILE"
fi

# fallback: tenta pela porta
PID="$(ss -ltnp "sport = :$PORT" 2>/dev/null | sed -n 's/.*pid=\([0-9]\+\).*/\1/p' | head -n 1 || true)"
if [[ -n "$PID" ]]; then
  echo "==> Parando processo na porta $PORT (PID $PID)..."
  kill "$PID" 2>/dev/null || true
  sleep 1
  if kill -0 "$PID" 2>/dev/null; then
    kill -9 "$PID" 2>/dev/null || true
  fi
  echo "Servidor parado."
  exit 0
fi

echo "Servidor não está rodando."
