#!/usr/bin/env bash
set -euo pipefail

# Executa o cliente desktop do Legato em modo desenvolvimento.
# Requisitos: JDK 17 ou 21 (o Gradle 8.7 do wrapper não suporta JDK 25).

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DESKTOP_DIR="$ROOT_DIR/desktop"

pick_java_home() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
    local ver
    ver="$("${JAVA_HOME}/bin/java" -version 2>&1 | head -n 1 || true)"
    if [[ "$ver" == *"\"17"* || "$ver" == *"\"21"* ]]; then
      echo "$JAVA_HOME"; return 0
    fi
  fi
  local cand
  for cand in /tmp/jdk17 /tmp/jdk21 "$HOME/.jdks"/*17* "$HOME/.jdks"/*21* /usr/lib/jvm/*17* /usr/lib/jvm/*21* /usr/lib/jvm/java-17-openjdk /usr/lib/jvm/java-21-openjdk; do
    if [[ -x "$cand/bin/java" ]]; then
      echo "$cand"; return 0
    fi
  done
  return 1
}

if JAVA_HOME_PICKED="$(pick_java_home)"; then
  export JAVA_HOME="$JAVA_HOME_PICKED"
  export PATH="$JAVA_HOME/bin:$PATH"
  echo "==> Usando JAVA_HOME=$JAVA_HOME"
else
  echo "Aviso: JDK 17/21 não encontrado; usando java do sistema (pode falhar com Gradle 8.7)." >&2
fi

cd "$DESKTOP_DIR"
exec ./gradlew run "$@"
