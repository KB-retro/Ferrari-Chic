#!/bin/sh
# Ferrari-Chic: descarga tu paquete desde un enlace de Google Drive o Dropbox.
# Uso: sh tools/descargar.sh "<enlace>" <destino>
# No imprime el enlace (va en un secreto del repositorio).
set -eu
URL=$1 DEST=$2
case "$URL" in
  *drive.google.com*|*drive.usercontent.google.com*|*docs.google.com*)
    ID=$(printf '%s' "$URL" | sed -n 's#.*/d/\([A-Za-z0-9_-]*\).*#\1#p')
    [ -n "$ID" ] || ID=$(printf '%s' "$URL" | sed -n 's#.*[?&]id=\([A-Za-z0-9_-]*\).*#\1#p')
    [ -n "$ID" ] || { echo "El enlace de Drive no tiene el identificador del archivo (¿es una carpeta? Sube el archivo suelto o un ZIP)."; exit 1; }
    # confirm=t salta el aviso de «no se puede analizar en busca de virus».
    URL="https://drive.usercontent.google.com/download?id=$ID&export=download&confirm=t"
    ;;
  *dropbox.com*)
    URL=$(printf '%s' "$URL" | sed 's/[?&]dl=0//; s/$/\&dl=1/; s/\(\.com[^?]*\)&dl=1/\1?dl=1/')
    ;;
esac
curl -fsSL --retry 3 --retry-delay 5 -o "$DEST" "$URL" || { echo "No se pudo descargar el paquete (¿el enlace es público?)."; exit 1; }
echo "Descargado: $(( $(wc -c < "$DEST") / 1048576 )) MB"
