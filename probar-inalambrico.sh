#!/bin/sh
# Compila Olimpo, corre sus tests e instala la versión de desarrollo por ADB
# (inalámbrico o emulador). Uso:
#   ./probar-inalambrico.sh [IP:PUERTO_DEL_TELEFONO]
# Sin argumento usa el primer dispositivo ya conectado por ADB.
set -eu
cd "$(dirname "$0")"

DESTINO="${1:-${OLIMPO_DISPOSITIVO:-}}"
if [ -d "C:/Program Files/Java/jdk-25.0.2" ]; then export JAVA_HOME='C:\Program Files\Java\jdk-25.0.2'; fi

SDK=$(sed -n 's/^sdk.dir=//p' local.properties 2>/dev/null | tr -d '\r' | sed 's/\\\\/\//g; s/\\:/:/g' || true)
ADB="$(command -v adb || true)"
if [ -z "$ADB" ] && [ -n "$SDK" ]; then ADB="$SDK/platform-tools/adb.exe"; fi
if [ -z "$ADB" ]; then echo "Falta adb en PATH y no pude leer sdk.dir de local.properties."; exit 1; fi

if [ -n "$DESTINO" ] && [ "${DESTINO#*:}" != "$DESTINO" ]; then
    "$ADB" connect "$DESTINO" >/dev/null 2>&1 || true
    SERIAL="$DESTINO"
else
    SERIAL="$DESTINO"
    if [ -z "$SERIAL" ]; then
        SERIAL=$("$ADB" devices | awk 'NR>1 && $2=="device" {print $1; exit}')
    fi
fi
if [ -z "$SERIAL" ]; then
    echo "No hay dispositivo ADB conectado. En el teléfono activá Depuración inalámbrica y pasá IP:PUERTO."
    exit 1
fi

./gradlew --no-daemon :olimpo:testDevDebugUnitTest :olimpo:assembleDevDebug > build.log 2>&1 || {
    grep -E "^e:|FAILED|went wrong|AssertionError|BUILD" -A3 build.log | head -80
    exit 1
}
if ! "$ADB" -s "$SERIAL" install -r olimpo/build/outputs/apk/dev/debug/olimpo-dev-debug.apk > /dev/null 2>&1; then
    "$ADB" -s "$SERIAL" install -r olimpo/build/outputs/apk/dev/debug/olimpo-dev-debug.apk
fi
"$ADB" -s "$SERIAL" shell am start -n ar.casa.olimpo.dev/ar.casa.olimpo.MainActivity > /dev/null 2>&1 || true
echo "Olimpo dev instalado en $SERIAL (tests OK)."
