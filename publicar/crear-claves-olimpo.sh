#!/bin/sh
# Crea las dos claves de Olimpo: la que firma la app Android y la que firma las versiones de Windows.
# Las contraseñas no se muestran. Si ya existen, no las toca. Con «subir» las carga como secretos en GitHub.
set -eu
umask 077
REPO=Nasst/hermes-android
DONDE="$HOME/claves-olimpo-app"
if [ -d "C:/Program Files/Java/jdk-25.0.2/bin" ]; then PATH="/c/Program Files/Java/jdk-25.0.2/bin:$PATH"; fi
mkdir -p "$DONDE"
if [ ! -e "$DONDE/android.p12" ]; then
    printf %s "$(head -c 32 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')" > "$DONDE/android.clave.txt"
    CLAVE=$(cat "$DONDE/android.clave.txt"); export CLAVE
    keytool -genkeypair -alias olimpo -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 18250 -storetype PKCS12 \
        -keystore "$DONDE/android.p12" -storepass:env CLAVE -dname "CN=Olimpo for Android"
    echo "Clave de Android creada."
fi
if [ ! -e "$DONDE/windows.pem" ]; then
    openssl genpkey -algorithm ed25519 -out "$DONDE/windows.pem"
    echo "Clave de Windows creada."
fi
echo "Clave pública de Windows (va en gradle.properties, no es secreta):"
openssl pkey -in "$DONDE/windows.pem" -pubout -outform DER | base64 | tr -d '\r\n'; echo
if [ "${1:-}" = subir ]; then
    base64 "$DONDE/android.p12" | tr -d '\r\n' | gh secret set OLIMPO_APP_CLAVE_BASE64 --repo $REPO --env publicar
    gh secret set OLIMPO_APP_CLAVE --repo $REPO --env publicar < "$DONDE/android.clave.txt"
    gh secret set OLIMPO_WINDOWS_CLAVE --repo $REPO --env publicar < "$DONDE/windows.pem"
fi
echo "Guardá una copia de esta carpeta en un lugar seguro: $DONDE"
