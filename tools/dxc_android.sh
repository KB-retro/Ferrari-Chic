#!/bin/sh
# Ferrari-Chic: compila DXC (DirectXShaderCompiler de Microsoft, licencia NCSA/MIT) para
# Android arm64: libdxcompiler.so, que el renderizador nativo (Plume) usa para traducir
# los shaders del juego a SPIR-V en el móvil, como hace el port de PC con dxcompiler.dll.
# Nada del juego: se puede guardar en la caché de Actions.
# Uso: ANDROID_NDK_HOME=… sh tools/dxc_android.sh   → build/dxc-android/lib/libdxcompiler.so
set -eu
cd "$(dirname "$0")/.."
ROOT=$(pwd)
# El mismo NDK que la parte nativa (su libc++_shared.so va en el APK).
NDK=${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:?Define ANDROID_NDK_HOME}}
DXC_TAG=v1.8.2505.1
SRC="$ROOT/third_party/dxc"
HOST="$ROOT/build/dxc-host"
OUT="$ROOT/build/dxc-android"
CC=${CC:-clang-20} CXX=${CXX:-clang++-20}

if [ ! -f "$SRC/CMakeLists.txt" ]; then
  git clone -q --depth 1 --branch "$DXC_TAG" https://github.com/microsoft/DirectXShaderCompiler "$SRC"
  for i in 1 2 3; do
    git -C "$SRC" submodule update --init --depth 1 external/SPIRV-Headers external/SPIRV-Tools external/DirectX-Headers && break
    sleep 15
  done
fi

COMMON="-C $SRC/cmake/caches/PredefinedParams.cmake -DCMAKE_BUILD_TYPE=Release \
  -DHLSL_INCLUDE_TESTS=OFF -DSPIRV_BUILD_TESTS=OFF -DLLVM_INCLUDE_TESTS=OFF -DCLANG_INCLUDE_TESTS=OFF \
  -DLLVM_INCLUDE_UTILS=ON -DLLVM_ENABLE_ASSERTIONS=OFF -DLLVM_APPEND_VC_REV=OFF \
  -DCMAKE_POLICY_VERSION_MINIMUM=3.5"

# 1) TableGen para el PC que compila.
if [ ! -x "$HOST/bin/clang-tblgen" ]; then
  # shellcheck disable=SC2086
  cmake -S "$SRC" -B "$HOST" -G Ninja $COMMON -DCMAKE_C_COMPILER="$CC" -DCMAKE_CXX_COMPILER="$CXX"
  cmake --build "$HOST" --target llvm-tblgen clang-tblgen
fi

# 2) libdxcompiler.so para Android.
# shellcheck disable=SC2086
cmake -S "$SRC" -B "$OUT" -G Ninja $COMMON \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-30 -DANDROID_STL=c++_shared \
  -DLLVM_TABLEGEN="$HOST/bin/llvm-tblgen" -DCLANG_TABLEGEN="$HOST/bin/clang-tblgen" \
  -DLLVM_HOST_TRIPLE=aarch64-linux-android -DLLVM_ENABLE_PIC=ON
cmake --build "$OUT" --target dxcompiler
ls -la "$OUT/lib/libdxcompiler.so"
