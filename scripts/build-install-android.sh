#!/usr/bin/env bash
set -euo pipefail

# Builda o APK debug do Legato (Android) e instala via ADB.
# Uso:
#   ./scripts/build-install-android.sh
#   ./scripts/build-install-android.sh <DEVICE_SERIAL>
#
# Requisitos:
# - JDK 17+ (JAVA_HOME configurado ou java no PATH)
# - Android SDK (ANDROID_HOME ou local.properties em android/)
# - adb no PATH
# - dispositivo com depuração USB ativa (adb devices)

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ANDROID_DIR="$ROOT_DIR/android"
APK_PATH="$ANDROID_DIR/app/build/outputs/apk/debug/app-debug.apk"
DEVICE_SERIAL="${1:-}"

if ! command -v adb >/dev/null 2>&1; then
  echo "Erro: adb não encontrado no PATH." >&2
  exit 1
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
