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

## Estado

**En desarrollo.** Esta primera fase lleva el SDK y el recomp a Android (Vulkan, SDL3) y
monta la compilación en GitHub Actions. Lo siguiente es el lanzador y los controles táctiles,
con el mismo planteamiento que el port de *Need for Speed: Underground* (`nfsux-android`).

## Cómo se compila (GitHub Actions)

1. Sube tu paquete XBLA de OutRun Online Arcade a Google Drive: el archivo de ~370 MB de
   `58410968/000D0000/` tal cual, o el `.zip` que lo contiene. Compártelo como
   «Cualquier persona con el enlace».
2. En **Settings → Secrets and variables → Actions** crea:

   | Secreto | Valor |
   |---|---|
   | `FERRARI_JUEGO_URL` | el enlace de Drive del paquete |
   | `FERRARI_ZIP_PASSWORD` | la contraseña del ZIP cifrado en el que sale el APK |

3. **Actions → APK → Run workflow** (cuando esté listo el APK).

El paquete solo se usa al compilar: de él sale la `default.xex`, que se recompila a C++. Ni el
paquete ni el código generado se guardan en el repositorio, en la caché ni en los artefactos.

## Cómo está hecho

| Ruta | Qué es |
|---|---|
| `tools/fetch_deps.sh` | Descarga el recomp (CaiusCodes, 0.9.3a) y ReXGlue v0.9.0 en commits fijos y aplica los parches del port de PC y los de Android |
| `tools/patches/sdk-android.patch` | ReXGlue en Android: superficie `ANativeWindow`, fibras aarch64 sin `ucontext`, `SDL_main`, SDL3 compartido, rutas de la app |
| `tools/patches/outrun-android.patch` | El recomp como `libmain.so`, carpetas de la app y fuente Roboto |
| `tools/descargar.sh`, `tools/preparar_juego.py` | Descargan el paquete de Drive y sacan la `default.xex` (con el extractor STFS del port de PC) |
| `tools/codegen.sh` | Compila `rexglue` para el PC que compila y traduce la xex a C++ |
| `tools/compilar_nativo.sh` | Compila con el NDK `libmain.so`, `librexruntime.so`, `librexgpu-xenos.so` y `libSDL3.so` |
| `arte/` | Fondos (16:9 y 4:3) e iconos del lanzador, de @Cerebrosolido |

## Créditos

- [OutRun Online Arcade XBLA PC Recomp](https://github.com/CaiusCodes/Outrun-Online-Arcade-XBLA-PC-Recomp)
  de CaiusCodes (The Unlicense).
- [ReXGlue](https://github.com/rexglue/rexglue-sdk) de Tom Clay y colaboradores (BSD-3-Clause),
  basado en [Xenia](https://github.com/xenia-project/xenia).
- [SDL3](https://libsdl.org) (zlib).
- Port para Android: [KB-retro](https://github.com/KB-retro).
