#!/bin/sh
# Ferrari-Chic: compila la parte nativa para Android arm64 con el NDK y deja
# las .so en android/app/src/main/jniLibs/arm64-v8a para Gradle.
# Uso: ANDROID_NDK_HOME=/ruta/al/ndk sh tools/compilar_nativo.sh [-k]
#   -k  sigue compilando tras un error (para ver todos los errores de golpe)
set -eu
cd "$(dirname "$0")/.."
ROOT=$(pwd)
NDK=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}
[ -n "$NDK" ] && [ -f "$NDK/build/cmake/android.toolchain.cmake" ] || { echo "Define ANDROID_NDK_HOME"; exit 1; }
BUILD="$ROOT/build/android"
KEEP=""
# Plume es el único renderizador: necesita DXC para Android (tools/dxc_android.sh).
DXC="$ROOT/build/dxc-android/lib/libdxcompiler.so"
[ -f "$DXC" ] || { echo "Falta $DXC (sh tools/dxc_android.sh): Plume es obligatorio"; exit 1; }
[ "${1:-}" = "-k" ] && KEEP="-k 0"

cmake -S "$ROOT" -B "$BUILD" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-30 -DANDROID_STL=c++_shared \
  -DCMAKE_BUILD_TYPE=Release -DCMAKE_POLICY_VERSION_MINIMUM=3.5
# shellcheck disable=SC2086
# (ferrari_driver, main_hook y hook_impl: libadrenotools y sus bibliotecas de enganche, para los
# drivers de GPU personalizados; se cargan desde la carpeta de bibliotecas de la app.)
cmake --build "$BUILD" --target outrun rexgpu-xenos ferrari_driver main_hook hook_impl -- $KEEP

LIBS="$ROOT/android/app/src/main/jniLibs/arm64-v8a"
rm -rf "$LIBS"; mkdir -p "$LIBS"
# Solo lo compilado para Android: third_party/rexglue-sdk/out también tiene las de PC
# (out/linux-amd64, del recompilador de tools/codegen.sh) con los mismos nombres.
for so in libmain.so librexruntime.so librexgpu-xenos.so libSDL3.so libferrari_driver.so libhook_impl.so libmain_hook.so; do
  f=$(find "$BUILD" "$ROOT/third_party/rexglue-sdk/out/linux-arm64" -name "$so" -type f 2>/dev/null | head -1)
  [ -n "$f" ] || { echo "No se generó $so"; exit 1; }
  cp "$f" "$LIBS/"
done
cp "$DXC" "$LIBS/"
cp "$(find "$NDK/toolchains/llvm/prebuilt" -path '*aarch64-linux-android/libc++_shared.so' | head -1)" "$LIBS/"
STRIP=$(find "$NDK/toolchains/llvm/prebuilt" -name llvm-strip | head -1)
[ -n "$STRIP" ] || { echo "No encuentro llvm-strip en el NDK"; exit 1; }
"$STRIP" --strip-unneeded "$LIBS"/*.so
READELF=$(find "$NDK/toolchains/llvm/prebuilt" -name llvm-readelf | head -1)
for so in "$LIBS"/*.so; do
  "$READELF" -h "$so" | grep -q "AArch64" || { echo "$(basename "$so") no es arm64"; exit 1; }
done
ls -la "$LIBS"
