<div align="center">

<img src="arte/fondo_panoramico.jpg" alt="Ferrari-Chic" width="100%">

# Ferrari-Chic

### OutRun Online Arcade (Xbox 360) para Android

El [recomp de PC de OutRun Online Arcade](https://github.com/CaiusCodes/Outrun-Online-Arcade-XBLA-PC-Recomp)
llevado a Android arm64: la `default.xex` de Xbox 360 traducida a C++ con
[ReXGlue](https://github.com/rexglue/rexglue-sdk) y ejecutada de forma nativa, sin emulador.

</div>

> Proyecto de fans sin relación con SEGA. *OutRun* y *OutRun Online Arcade* son marcas de
> SEGA. El repositorio no incluye datos ni ejecutables del juego: necesitas tu propio paquete
> XBLA de OutRun Online Arcade (Title ID `58410968`, juego base).

## Funciones

### Lanzador

- Ilustración a pantalla completa (16:9 en pantallas panorámicas, 4:3 en el resto) con la BSO
  del lanzador y siete botones: **Jugar**, **Logros**, **Opciones**, **Calidad gráfica**,
  **Drivers**, **Backup de partidas** y **Salir**. Todo se maneja con el mando (cruceta,
  Ⓐ, Ⓑ, START = jugar).
- El APK lleva el juego: la primera vez que se abre lo copia a la carpeta de la app (una barra
  de progreso, un minuto o dos) y ya está listo para jugar.
- **Opciones** por secciones (Juego, Imagen, Controles, Rendimiento, Créditos), guardadas al
  momento en el mismo `outrun.toml` que el port de PC; L1/R1 cambian de sección.
- **Drivers**: un driver de Vulkan propio para la GPU, en el formato de
  [libadrenotools](https://github.com/bylaws/libadrenotools): el `.zip` con `meta.json` (o la `.so`
  sola), elegido con el explorador de archivos de Android. Para Adreno (Snapdragon), Turnip (Mesa)
  o uno de Qualcomm más nuevo que el del móvil; para Mali (MediaTek, Exynos, Tensor), PanVK (Mesa)
  o [MaliSX2](https://github.com/bmdhacks/malisx2), los dos sobre el controlador `mali_kbase` que
  traen los móviles. El juego lo usa al abrirse; **Eliminar
  driver** vuelve al del sistema. Si el driver no vale para la GPU, el juego usa el del sistema; si
  el juego se cierra con uno cargado, el aviso deja quitarlo. El registro dice qué driver se usó.
- **Backup**: copia de tus partidas y ajustes en un `.zip` y restauración.
- Si el juego se cerró de golpe, lo avisa al volver y deja compartir el registro.

### En partida

- **Plume**, el renderizador nativo del port de PC: MSAA, filtrado anisotrópico, nitidez AMD
  CAS o FSR 1 y la imagen fiel al original. El HUD, a elegir: Original, **Nítido** (todo el HUD
  ampliado con bordes limpios, sin tocar los degradados), HD (el del port de PC) o sin HUD. Los shaders se traducen en el móvil
  la primera vez (la primera carrera puede dar tirones) y se guardan. El renderizador clásico
  (Xenos emulado) sigue disponible en **Calidad gráfica**.
- **Controles táctiles de carrera**: ◀ ▶ (o inclinar el móvil), GAS, FRENO, Ⓐ, Ⓑ, START,
  LB y RB, con la opacidad que elijas. Se esconden solos con un mando conectado. Tocar fuera
  de los botones toca los menús del juego, como el ratón en el PC.
- **Menú rápido ☰** (o Atrás): seguir, pausa, controles táctiles, dirección, volver al
  lanzador o salir.
- Vibración del juego al mando (si tiene motor) o al móvil.
- Todo lo del port de PC: arreglos de audio, ritmo de fotogramas, multijugador LAN (Wi-Fi),
  avisos de botones de Xbox.

Requisitos: Android 11 o superior, arm64, Vulkan con *buffer device address* para Plume (la
mayoría de Snapdragon 8xx y Dimensity/Exynos recientes).

## Cómo se compila (GitHub Actions)

1. Sube tu paquete XBLA de OutRun Online Arcade a Google Drive: el archivo de ~370 MB de
   `58410968/000D0000/` tal cual, o el `.zip` que lo contiene. Compártelo como
   «Cualquier persona con el enlace».
2. En **Settings → Secrets and variables → Actions** crea:

   | Secreto | Valor |
   |---|---|
   | `FERRARI_JUEGO_URL` | el enlace de Drive del paquete |
   | `FERRARI_ZIP_PASSWORD` | la contraseña del ZIP cifrado en el que sale el APK |
   | `FERRARI_SIGN_PASSWORD` | la contraseña de la clave de firma (`android/signing/ferrari.jks.enc`) |

3. **Actions → APK → Run workflow**. Al terminar, en **Artifacts** está
   `OutRun-Android-<n>-cifrado`: ábrelo con tu `FERRARI_ZIP_PASSWORD` e instala el APK.
   Se guarda 14 días. Todas las compilaciones se firman con la misma clave, así que cada APK
   se instala encima del anterior y conserva tus partidas.

Al compilar, de tu paquete sale la `default.xex` (que se recompila a C++) y los datos del juego,
que van dentro del APK. Por eso el APK solo sale en el ZIP cifrado. Ni el paquete ni el código
generado se guardan en el repositorio ni en la caché de Actions.

## Cómo está hecho

| Ruta | Qué es |
|---|---|
| `tools/fetch_deps.sh` | Descarga el recomp (CaiusCodes, 0.9.3a), ReXGlue v0.9.0 y libadrenotools en commits fijos y aplica los parches del port de PC y los de Android |
| `tools/patches/sdk-android.patch` | ReXGlue en Android: superficie `ANativeWindow`, fibras aarch64 sin `ucontext`, `SDL_main`, SDL3 compartido, rutas de la app, barreras de memoria de ARM en el código traducido (`sync`, `lwsync`, `eieio` e `isync` como `dmb`) y Vulkan con el driver elegido en Drivers |
| `tools/patches/outrun-android.patch` | El recomp como `libmain.so`, carpetas de la app, fuente Roboto y el HUD Nítido del renderizador nativo |
| `tools/patches/plume-android.patch` | Plume en GPU de móvil: borrados dentro del render pass (TBDR), caché de estado en la lista de comandos y Vulkan con el driver elegido en Drivers |
| `tools/descargar.sh`, `tools/preparar_juego.py` | Descargan el paquete de Drive y sacan la `default.xex` (con el extractor STFS del port de PC) |
| `tools/codegen.sh` | Compila `rexglue` para el PC que compila y traduce la xex a C++ |
| `tools/compilar_nativo.sh` | Compila con el NDK `libmain.so`, `librexruntime.so`, `librexgpu-xenos.so`, `libSDL3.so` (y Plume si hay DXC) y libadrenotools (`libferrari_driver.so` y sus enganches `libhook_impl.so` y `libmain_hook.so`) |
| `tools/dxc_android.sh` | Compila DXC de Microsoft para Android (`libdxcompiler.so`), que Plume usa para los shaders |
| `native/ferrari_android.cpp` | Mando táctil como un mando de Xbox más, vibración hacia la app y el driver de GPU elegido en Drivers |
| `native/driver_gpu.cpp` | `libferrari_driver.so`: libadrenotools, que solo se abre si hay un driver elegido |
| `native/libcxx_compat.h` | Lo de C++20 que la libc++ del NDK aún no trae (`clock_cast`, `jthread`, `from_chars`) |
| `android/app` | Lanzador, opciones, drivers, backup, importación del paquete STFS y la partida (SDL3) |
| `arte/` | Fondos (16:9 y 4:3) e iconos del lanzador, de @Cerebrosolido |

## Créditos

- [OutRun Online Arcade XBLA PC Recomp](https://github.com/CaiusCodes/Outrun-Online-Arcade-XBLA-PC-Recomp)
  de CaiusCodes (The Unlicense).
- [ReXGlue](https://github.com/rexglue/rexglue-sdk) de Tom Clay y colaboradores (BSD-3-Clause),
  basado en [Xenia](https://github.com/xenia-project/xenia).
- [Plume](https://github.com/zolaware/plume) y [XenosRecomp](https://github.com/hedge-dev/XenosRecomp) (MIT).
- [DirectXShaderCompiler](https://github.com/microsoft/DirectXShaderCompiler) de Microsoft (NCSA/MIT).
- [SDL3](https://libsdl.org) (zlib).
- [libadrenotools](https://github.com/bylaws/libadrenotools) y
  [liblinkernsbypass](https://github.com/bylaws/liblinkernsbypass) de Billy Laws (BSD-2-Clause),
  para los drivers de GPU personalizados.
- Port para Android: [KB-retro](https://github.com/KB-retro).
