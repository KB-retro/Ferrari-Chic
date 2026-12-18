#!/bin/sh
# Ferrari-Chic: compila el recompilador (rexglue, para el PC que compila) y
# traduce tu default.xex a C++ en third_party/outrun/generated/default.
# Requisitos (Ubuntu 24.04): clang 18+, cmake, ninja, pkg-config,
# libx11-xcb-dev y libwayland-dev (los pide la configuración del SDK en Linux).
set -eu
cd "$(dirname "$0")/.."
ROOT=$(pwd)
SDK="$ROOT/third_party/rexglue-sdk"
OUT="$ROOT/third_party/outrun"
HOST="$ROOT/build/host"
mkdir -p "$ROOT/build"
[ -f "$OUT/private/assets/default.xex" ] || { echo "Falta default.xex: python3 tools/preparar_juego.py <paquete>"; exit 1; }

CC=${CC:-clang-20} CXX=${CXX:-clang++-20}
cmake -S "$SDK" -B "$HOST" -G Ninja -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_C_COMPILER="$CC" -DCMAKE_CXX_COMPILER="$CXX" \
  -DCMAKE_C_FLAGS=-march=x86-64-v2 -DCMAKE_CXX_FLAGS=-march=x86-64-v2 \
  -DREXGLUE_ENABLE_TRACY=OFF -DREXGLUE_BUILD_TESTS=OFF > "$ROOT/build/host-configure.log" 2>&1 \
  || { tail -40 "$ROOT/build/host-configure.log"; exit 1; }
cmake --build "$HOST" --target rexglue
REXGLUE=$(find "$SDK/out" "$HOST" -type f -name rexglue -perm -u+x 2>/dev/null | head -1)
[ -n "$REXGLUE" ] || { echo "No encuentro el ejecutable rexglue"; exit 1; }

rm -rf "$OUT/generated/default"
(cd "$OUT" && "$REXGLUE" codegen outrun_manifest.toml)
[ -f "$OUT/generated/default/sources.cmake" ] || { echo "El codegen no generó sources.cmake"; exit 1; }
echo "Código generado: $(grep -c '\.cpp' "$OUT/generated/default/sources.cmake") archivos"
