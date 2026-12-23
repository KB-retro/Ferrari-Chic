#!/bin/sh
# Ferrari-Chic: descarga el recomp de OutRun, el SDK ReXGlue y libadrenotools en versiones fijas
# y les aplica los parches (los del port de PC, en su orden, y los de Android).
# Uso: sh tools/fetch_deps.sh        (idempotente: no repite lo ya hecho)
set -eu
cd "$(dirname "$0")/.."
ROOT=$(pwd)
TP="$ROOT/third_party"
mkdir -p "$TP"

OUTRUN_REPO=https://github.com/CaiusCodes/Outrun-Online-Arcade-XBLA-PC-Recomp
OUTRUN_COMMIT=7666910b829b5abd9d1dd8e040e6334ae92727bc   # 0.9.3a, 13-12-2026
SDK_REPO=https://github.com/rexglue/rexglue-sdk
SDK_COMMIT=3eb9b511b4140d2769e27be63eae57d41bfa2afa      # v0.9.0 (la base del port de PC)

# GitHub falla a veces (timeouts SSL): cada descarga se reintenta.
retry() {
  for intento in 1 2 3 4; do
    "$@" && return 0
    echo "  (reintento $intento: $*)"; sleep $((intento * 10))
  done
  return 1
}

fetch() {  # fetch <dir> <repo> <commit>
  if [ ! -d "$1/.git" ]; then
    git init -q "$1"
    git -C "$1" remote add origin "$2"
  fi
  if [ "$(git -C "$1" rev-parse -q --verify HEAD 2>/dev/null || true)" != "$3" ]; then
    retry git -C "$1" fetch -q --depth 1 origin "$3"
    git -C "$1" -c advice.detachedHead=false checkout -q FETCH_HEAD
  fi
}

# --- Recomp de OutRun -------------------------------------------------------
OUT="$TP/outrun"
fetch "$OUT" "$OUTRUN_REPO" "$OUTRUN_COMMIT"
if [ ! -f "$OUT/.ferrari-parcheado" ]; then
  git -C "$OUT" apply "$ROOT/tools/patches/outrun-android.patch"
  touch "$OUT/.ferrari-parcheado"
fi

# --- Renderizador nativo del port de PC: Plume y XenosRecomp (Get-NativeRendererDeps.ps1) ---
DEPS="$OUT/out/dependencies"
mkdir -p "$DEPS"
fetch "$DEPS/plume" https://github.com/zolaware/plume e0c8871b930dc1a6544bf457f2348c456b9d7e13
fetch "$DEPS/XenosRecomp" https://github.com/hedge-dev/XenosRecomp 990d03b28a27b50277ee5d8d942e1c5f873869d1
for lib in plume:plume XenosRecomp:xenosrecomp; do
  dir="$DEPS/${lib%%:*}"
  if [ ! -f "$dir/.ferrari-parcheado" ]; then
    retry git -C "$dir" submodule update --init --recursive --depth 1 --jobs 4
    git -C "$dir" apply --whitespace=nowarn "$OUT/patches/${lib##*:}.patch"
    if [ "${lib%%:*}" = plume ] && [ -f "$ROOT/tools/patches/plume-android.patch" ]; then
      git -C "$dir" apply --whitespace=nowarn "$ROOT/tools/patches/plume-android.patch"
      echo "  plume: plume-android (Ferrari-Chic)"
    fi
    touch "$dir/.ferrari-parcheado"
    echo "  ${lib%%:*}: parche del port de PC"
  fi
done

# --- SDK ReXGlue --------------------------------------------------------------
SDK="$TP/rexglue-sdk"
fetch "$SDK" "$SDK_REPO" "$SDK_COMMIT"
if [ ! -f "$SDK/.ferrari-parcheado" ]; then
  retry git -C "$SDK" submodule update --init --depth 1 --jobs 4
  P="$OUT/patches"
  # Mismo orden que tools/Apply-SdkPatches.py y docs/LINUX.md del port de PC.
  for p in sdk-snapshot libmspack-real-sources frame-pacing ffmpeg-xmaframes-reset \
           sdl-controller-polling d3d12-fence-result timer-queue-wait async-query-ordering \
           async-query-fence-event query-pacing-diagnostics query-early-submission \
           query-clock-diagnostics host-present-policy spatial-filters video-aspect \
           sdk-linux xma-start-latency sdk-deck-freeze sdk-thread-start \
           sdk-timer-queue-linux sdk-procmap-query; do
    if [ "$p" = ffmpeg-xmaframes-reset ]; then
      git -C "$SDK/thirdparty/FFmpeg" apply -p3 "$P/$p.patch"
    else
      git -C "$SDK" apply "$P/$p.patch"
    fi
    echo "  SDK: $p"
  done
  git -C "$SDK" apply "$ROOT/tools/patches/sdk-android.patch"
  echo "  SDK: sdk-android (Ferrari-Chic)"
  touch "$SDK/.ferrari-parcheado"
fi

# --- libadrenotools: drivers de GPU personalizados (lanzador > Drivers) ---
# Abre Vulkan con un driver elegido por el usuario en lugar del del sistema (Adreno: Turnip de Mesa
# o uno de Qualcomm más nuevo; Mali: PanVK de Mesa o MaliSX2). BSD-2 (como liblinkernsbypass, su submódulo).
ADRENO="$TP/libadrenotools"
fetch "$ADRENO" https://github.com/bylaws/libadrenotools 8fae8ce254dfc1344527e05301e43f37dea2df80
retry git -C "$ADRENO" submodule update --init --depth 1
echo "Dependencias listas en third_party/"
