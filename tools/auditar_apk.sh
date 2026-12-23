#!/bin/sh
# Ferrari-Chic: auditoría del APK antes de darlo por bueno.
#  - Cada .so: sus dependencias (NEEDED) están en el APK o son bibliotecas públicas de Android.
#  - Cada .so: arm64, sin símbolos sin resolver que no exporte nadie del APK ni del sistema.
#  - Recursos: outrun.toml, el juego (assets/juego) y Plume (DXC, pipelines y HUD), obligatorio.
# Uso: ANDROID_NDK_HOME=… sh tools/auditar_apk.sh <apk>
set -eu
APK=$1
NDK=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:?Define ANDROID_NDK_HOME}}
BIN=$(dirname "$(find "$NDK/toolchains/llvm/prebuilt" -name llvm-readelf | head -1)")
SYSROOT=$(find "$NDK/toolchains/llvm/prebuilt" -type d -path '*sysroot/usr/lib/aarch64-linux-android/30' | head -1)
W=$(mktemp -d)
trap 'rm -rf "$W"' EXIT
unzip -q -o "$APK" 'lib/arm64-v8a/*' -d "$W"
LIBS="$W/lib/arm64-v8a"
FALLOS=0
mal() { echo "FALLO: $*"; FALLOS=$((FALLOS + 1)); }

# Bibliotecas que Android garantiza a las apps (NDK, API 30).
SISTEMA="libc.so libm.so libdl.so liblog.so libandroid.so libvulkan.so libz.so libEGL.so libGLESv2.so
libGLESv3.so libOpenSLES.so libaaudio.so libmediandk.so libjnigraphics.so libnativewindow.so libsync.so
libamidi.so libbinder_ndk.so libcamera2ndk.so libneuralnetworks.so libstdc++.so"

# Símbolos que exporta el sistema (stubs del NDK) y el APK.
: > "$W/exportados"
for so in "$SYSROOT"/*.so "$LIBS"/*.so; do
  "$BIN/llvm-nm" -D --defined-only "$so" 2>/dev/null | awk '{print $NF}' | sed 's/@.*//' >> "$W/exportados"
done
sort -u "$W/exportados" -o "$W/exportados"

for so in "$LIBS"/*.so; do
  n=$(basename "$so")
  "$BIN/llvm-readelf" -h "$so" | grep -q "AArch64" || mal "$n no es arm64"
  for dep in $("$BIN/llvm-readelf" -d "$so" | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p'); do
    if [ -f "$LIBS/$dep" ]; then continue; fi
    echo " $SISTEMA " | tr '\n' ' ' | grep -q " $dep " || mal "$n necesita $dep, que no está en el APK ni en Android"
  done
  "$BIN/llvm-nm" -D --undefined-only "$so" | awk '{print $NF}' | sed 's/@.*//' | sort -u > "$W/faltan"
  sin=$(comm -23 "$W/faltan" "$W/exportados" | grep -v '^__cxa_\|^_ITM_\|^__gmon_start__\|^__register_frame_info\|^__deregister_frame_info' || true)
  if [ -n "$sin" ]; then
    mal "$n tiene símbolos sin resolver: $(echo "$sin" | head -8 | tr '\n' ' ')"
  fi
  echo "ok  $n  ($(du -h "$so" | cut -f1); necesita: $("$BIN/llvm-readelf" -d "$so" | sed -n 's/.*(NEEDED).*\[\(.*\)\]/\1/p' | tr '\n' ' '))"
done

# Plume es el único renderizador: libdxcompiler.so (DXC) es obligatoria, como el resto. libhook_impl.so
# y libmain_hook.so: las de enganche de libadrenotools (drivers de GPU personalizados).
for f in libmain.so librexruntime.so librexgpu-xenos.so libSDL3.so libc++_shared.so libdxcompiler.so \
         libferrari_driver.so libhook_impl.so libmain_hook.so; do
  [ -f "$LIBS/$f" ] || mal "falta lib/arm64-v8a/$f"
done

unzip -l "$APK" > "$W/lista"
for r in res/ assets/outrun.toml assets/juego/juego-lista.txt assets/juego/default.xex \
         assets/nativo/native_pipelines.bin assets/nativo/hud/ \
         assets/licencias/libadrenotools.txt assets/licencias/liblinkernsbypass.txt; do
  grep -q " $r" "$W/lista" || mal "falta $r en el APK"
done
# libmain.so trae el renderizador nativo (sus mensajes ORNATIVE) y el puente con la app.
"$BIN/llvm-nm" -D --defined-only "$LIBS/libmain.so" 2>/dev/null | grep -q "Java_es_kbretro_ferrari_Nativo_ajustar" \
  || mal "libmain.so sin el puente con la app (Nativo.ajustar)"
grep -a -q "ORNATIVE scene" "$LIBS/libmain.so" || mal "libmain.so sin el renderizador nativo (Plume)"
grep -a -q "Driver de GPU: no se pudo cargar" "$LIBS/libmain.so" \
  || mal "libmain.so sin el cargador de drivers de GPU personalizados (Cargar drivers)"
# libadrenotools solo en libferrari_driver.so (se abre si hay un driver elegido), nunca en libmain.so:
# su liblinkernsbypass toca el enlazador al cargarse.
"$BIN/llvm-nm" -D --defined-only "$LIBS/libferrari_driver.so" 2>/dev/null | grep -q " ferrari_abrir_driver$" \
  || mal "libferrari_driver.so sin ferrari_abrir_driver"
grep -a -q "__loader_android_create_namespace" "$LIBS/libferrari_driver.so" \
  || mal "libferrari_driver.so sin libadrenotools"
if grep -a -q "__loader_android_create_namespace" "$LIBS/libmain.so"; then
  mal "libmain.so lleva libadrenotools dentro: debe ir solo en libferrari_driver.so"
fi
"$BIN/llvm-nm" -D --defined-only "$LIBS/librexruntime.so" 2>/dev/null | grep -q " rex_vulkan_set_loader_override$" \
  || mal "librexruntime.so sin rex_vulkan_set_loader_override (parche sdk-android)"
echo "Plume: sí (libdxcompiler.so, pipelines y HUD)"
echo "Archivos del juego en el APK: $(grep -c ' assets/juego/' "$W/lista")"

if [ "$FALLOS" -gt 0 ]; then
  echo "Auditoría: $FALLOS fallos"
  exit 1
fi
echo "Auditoría: todo correcto"
