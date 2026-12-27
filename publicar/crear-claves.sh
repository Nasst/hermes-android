#!/bin/sh
# Crea las dos claves (la de la app y la del repo de F-Droid) y las carga como secretos en GitHub.
# Las contraseñas no se muestran. Si las claves ya existen, no las toca: solo vuelve a cargarlas.
set -eu
umask 077
REPO=Nasst/hermes-android
DONDE=${1:-$HOME/claves-hermes-android}
if [ -d "C:/Program Files/Java/jdk-25.0.2/bin" ]; then PATH="/c/Program Files/Java/jdk-25.0.2/bin:$PATH"; fi
command -v keytool >/dev/null || { echo "Falta keytool: instalá un JDK."; exit 1; }
mkdir -p "$DONDE"
for n in app repo; do
    alias=$n; [ $n = app ] && alias=hermes
    if [ -e "$DONDE/$n.p12" ]; then echo "La clave «$n» ya existe: la uso."; continue; fi
    printf %s "$(head -c 32 /dev/urandom | base64 | tr -dc 'A-Za-z0-9')" > "$DONDE/$n.clave.txt"
    CLAVE=$(cat "$DONDE/$n.clave.txt"); export CLAVE
    keytool -genkeypair -alias $alias -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 18250 -storetype PKCS12 \
        -keystore "$DONDE/$n.p12" -storepass:env CLAVE -dname "CN=Hermes for Android ($n)" || { echo "No pude crear la clave «$n»."; exit 1; }
    echo "Clave «$n» creada."
done
if [ "${SOLO_LOCAL:-}" ]; then exit 0; fi
for n in app repo; do
    N=$(echo $n | tr a-z A-Z)
    base64 "$DONDE/$n.p12" | tr -d '\r\n' | gh secret set "${N}_CLAVE_BASE64" --repo $REPO --env publicar
    gh secret set "${N}_CLAVE" --repo $REPO --env publicar < "$DONDE/$n.clave.txt"
done
echo
echo "Listo. Guardá una copia de esta carpeta en un lugar seguro: $DONDE"
echo "Sin esas claves no se puede actualizar la app instalada."
