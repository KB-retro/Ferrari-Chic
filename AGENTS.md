# Proyecto: Ferrari-Chic

Port Android (arm64) del recomp de PC de OutRun Online Arcade (XBLA, Title ID 58410968):
CaiusCodes/Outrun-Online-Arcade-XBLA-PC-Recomp 0.9.3a (`7666910`) sobre ReXGlue v0.9.0 (`3eb9b51`).

## Frontera legal
- Nunca versionar el paquete, la `default.xex`, los datos del juego, `third_party/` (incluye
  `generated/`), `build/` ni APKs (ver `.gitignore`).
- Repo público: en Actions nada del juego va a la caché ni a los artefactos. El APK saldrá en un
  ZIP cifrado (`FERRARI_ZIP_PASSWORD`). El paquete se baja de Drive con `FERRARI_JUEGO_URL`.
- No escribir nunca el enlace de Drive ni contraseñas en archivos o registros.

## Planteamiento (pedido por el usuario)
- Igual que su port de NFSU (`KB-retro/nfsux-android`): lanzador por secciones, menú rápido ☰,
  controles táctiles de carrera personalizables, ADPF, aviso de cierre por error.
- El APK no lleva el juego: en el móvil se elige el paquete XBLA una vez y la app lo importa
  a su carpeta (`FERRARI_DATA` = getExternalFilesDir).
- Lanzador con BSO y botones del usuario: `arte/iconos/icono_{jugar,opciones,graficos,backup,salir}.png`
  (recortados de `hoja_original.jpg`), fondos `arte/fondo_{panoramico,cuadrado}.jpg`.

## Compilación
- `sh tools/fetch_deps.sh` → `python3 tools/preparar_juego.py <paquete|zip>` → `sh tools/codegen.sh`
  (host, Ubuntu 24.04: clang 18, dev de X11/Wayland/ALSA/Pulse/PipeWire para configurar SDL)
  → `ANDROID_NDK_HOME=… sh tools/compilar_nativo.sh [-k]`.
- Parche del SDK: hacer los cambios en un clon con la cadena de parches del port de PC aplicada y
  commiteada, y regenerar `tools/patches/sdk-android.patch` con `git diff` (sin `thirdparty/FFmpeg`).
- Parche del recomp: `git -C third_party/outrun diff > tools/patches/outrun-android.patch`.
- `comprobar.yml`: al subir a `desarrollo` compila lo nativo y deja los errores en la rama
  `registros` (`git fetch origin registros`). Usa el secreto del paquete pero no publica nada.

## Decisiones técnicas
- Android = `REX_PLATFORM_LINUX` + `REX_PLATFORM_ANDROID` en ReXGlue (heredado de Xenia):
  memoria con ASharedMemory, señales en vez de pthread_cancel.
- Fibras: Bionic no tiene getcontext/swapcontext → `src/core/fiber_android.cpp` (asm aarch64).
- `GetExecutablePath` en Android = la .so (dladdr), porque los plugins GPU se cargan de su
  carpeta: el APK debe extraer las .so (`useLegacyPackaging = true`).
- SDL3 compartido (`libSDL3.so`): el runtime y el juego usan la misma copia.
- Primera fase con el renderizador clásico Vulkan del SDK (`OUTRUN_NATIVE_RENDERER=OFF`);
  Plume necesita DXC al vuelo (pendiente: shaders precompilados).
