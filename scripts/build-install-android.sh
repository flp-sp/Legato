#!/usr/bin/env bash
set -euo pipefail

# Builda o APK debug do Legato (Android) e instala via ADB.
# Uso:
#   ./scripts/build-install-android.sh
#   ./scripts/build-install-android.sh <DEVICE_SERIAL>
#
# Requisitos:
# - JDK 17 ou 21 (JAVA_HOME configurado ou java no PATH); JDK 25 não é suportado pelo Kotlin/AGP deste projeto
# - Android SDK (ANDROID_HOME ou local.properties em android/)
# - adb no PATH
# - dispositivo com depuração USB ativa (adb devices)

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_DIR="$ROOT_DIR/android"
APK_PATH="$ANDROID_DIR/app/build/outputs/apk/debug/app-debug.apk"
DEVICE_SERIAL="${1:-}"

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

if ! command -v adb >/dev/null 2>&1; then
  echo "Erro: adb não encontrado no PATH." >&2
  exit 1
fi

if [[ -z "${ANDROID_HOME:-}" && -d "$HOME/Android" ]]; then
  export ANDROID_HOME="$HOME/Android"
fi

if JAVA_HOME_PICKED="$(pick_java_home)"; then
  export JAVA_HOME="$JAVA_HOME_PICKED"
  export PATH="$JAVA_HOME/bin:$PATH"
  echo "==> Usando JAVA_HOME=$JAVA_HOME"
fi

echo "==> Verificando dispositivos ADB..."
adb devices

if [[ -n "$DEVICE_SERIAL" ]]; then
  ADB=(adb -s "$DEVICE_SERIAL")
else
  ADB=(adb)
fi

echo "==> Gerando APK debug..."
cd "$ANDROID_DIR"
./gradlew assembleDebug

if [[ ! -f "$APK_PATH" ]]; then
  echo "Erro: APK não encontrado em $APK_PATH" >&2
  exit 1
fi

echo "==> Instalando APK no dispositivo..."
"${ADB[@]}" install -r "$APK_PATH"

echo "==> Iniciando o app..."
"${ADB[@]}" shell monkey -p dev.legato.app -c android.intent.category.LAUNCHER 1 >/dev/null

echo "==> Concluído."
