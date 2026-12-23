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
- El APK lleva SIEMPRE el juego (lo pidió el usuario): `preparar_juego.py` deja los datos en
  `build/juego` + `build/juego-lista.txt`, Gradle los mete en `assets/juego` y la app los copia a
  `FERRARI_DATA/assets` la primera vez. «Elegir paquete» queda solo de reserva (APK sin datos).
  Nunca listar nombres de archivos del juego en la rama pública `registros`.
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
- Plume (renderizador nativo del port de PC) es el ÚNICO renderizador (lo pidió el usuario: nada del
  clásico). Sin `build/dxc-android/lib/libdxcompiler.so` (`tools/dxc_android.sh`, DXC v1.8.2505.1 con
  el NDK; en la caché de Actions con clave = hash del script, y cada workflow lo compila si falta) no
  compila ni CMake ni `compilar_nativo.sh`, y `auditar_apk.sh` rechaza el APK. En el juego, el menú de
  ajustes de PC tiene Plume y Vulkan fijos y `gpu_native`/`gpu` de pc-settings.toml se ignoran. Sin `PLUME_SDL_VULKAN_ENABLED` en Android (camino
  ANativeWindow de Plume; dibuja fuera de pantalla y pasa la imagen al presentador del SDK).
  volk del SDK con `VOLK_STATIC_DEFINES=VK_USE_PLATFORM_ANDROID_KHR`. La app copia
  `native_pipelines.bin` y `hud/` (assets/nativo) junto a outrun.toml (`Ajustes.copiarNativo`).
- "Carpeta del exe" del port = `FERRARI_DATA` (win32_compat `GetModuleFileNameW` en Android): ahí
  van outrun.toml, assets/ (juego importado), userdata/, cache/ (shaders traducidos), logs/, hud/.
- NDK = `$ANDROID_NDK_ROOT` del runner (r27, libc++ 18): `native/libcxx_compat.h` completa
  clock_cast, jthread/stop_token y from_chars de coma flotante (comprobado con try-compile).
  En local se reproduce con clang-18 + libc++-18-dev.
- `native/ferrari_android.cpp` exige `OUTRUN_HAS_NATIVE` (#error si no). Los ajustes rápidos de la
  partida (Java) cambian el cvar con `Nativo.ajustar` (y lo que el menú de PC aplica en vivo, con
  `pc_menu::ApplyLive`) y, tras escribir pc-settings.toml, `Nativo.recargarAjustesPc` hace que la
  sesión del menú lo relea (si no, un «Aceptar» en ese menú lo pisaría).
- Preferencias de la app: `PrefsCompartidas` (archivo con cerrojo, releído cuando cambia) en vez de
  SharedPreferences con MODE_MULTI_PROCESS, porque las usan el lanzador y `:juego` a la vez.
- Mali (RG 477M, Dimensity 8300): la memoria de los búferes de lectura de Plume (host-cached) NO es
  coherente: antes de copiar cada imagen a la CPU se invalida la caché (`invalidate_for_cpu` en
  native_gpu.cpp, vmaInvalidateAllocation). Sin eso la CPU leía líneas de imágenes viejas (la barra
  que destellaba arriba a la derecha). Además, las texturas de color nuevas se ponen a cero al
  crearlas (`zero_new_texture`): Vulkan las deja indefinidas y Mali enseña basura.
- Huecos de textura (native_gpu.cpp: 4096 en un conjunto de descriptores sin límites, por fotograma
  desde 815237c): el hueco 0 es siempre la textura blanca. Antes, sin huecos libres, cada textura nueva
  se escribía en el 0, y todas (y todo lo que debía salir blanco) enseñaban la última escrita: el HUD
  de carrera parpadeaba con otras texturas (Odin 3). Ahora una textura sin hueco sale blanca hasta
  que se libera uno; los libres se reutilizan del más antiguo al más nuevo; con menos de 512 libres
  se sueltan antes las texturas que no se dibujan; una resolución rehecha a otro tamaño estrena hueco
  (antes reapuntaba el suyo con fotogramas en vuelo y perdía los de sus vistas), y una textura DXT
  nunca se toma por una resolución. En el registro: «ORNATIVE pools» (cada minuto: huecos usados y
  libres, peticiones sin hueco, texturas creadas, resoluciones) y «ORNATIVE Vulkan» (límites del driver).
- HUD Nítido (`hud::enlarge` en native_gpu.cpp): las hojas del HUD se amplían al cargarlas (k = 3, 4
  u 8, `scale_for`). Base: bicúbica + máscara de enfoque con bordes de alfa duros (el Nítido de
  antes). Encima, un «ajuste a paleta»: donde un vecindario de 4×4 téxeles tiene dos o tres colores
  distintos (letras, números, contornos, marcas del velocímetro) cada píxel se lleva a su lado del
  borde entre los dos que lo explican, con una transición de ~1 píxel de pantalla, solo donde la
  bicúbica cruza de un color al otro en ~1 téxel (un borde). Los degradados del relleno y los brillos
  no se tocan (si se tocan, salen manchas en el relleno de los números); fuera de los bordes solo se
  quita el halo de la máscara de enfoque. Medido con el arte HD reducido y vuelto a ampliar, visto a
  1080p, con y sin DXT: un tercio menos de error que el Nítido anterior y mejor en las seis hojas.
  Tarda menos que el Nítido anterior (el desenfoque vertical de la máscara va por filas, no por
  columnas: era la mitad del tiempo) y sin un búfer más. Cada hoja se hace en su hilo, pero
  `BuildGate` deja como mucho dos a la vez: cada una pica en ~200 MB (2048×2048) y un núcleo, y todas
  las de un circuito juntas pasaban del giga y ocupaban todos los núcleos, el del juego también, al
  empezar la carrera. El modo HD usa lo mismo en lo que no tiene arte. Un algoritmo no inventa el detalle del arte
  HD: lo que da es bordes limpios.
- Barreras de memoria del juego (parche del SDK, codegen): el recompilador traducía `sync`, `lwsync`
  y `eieio` del PowerPC como nada («x86 ya ordena la memoria») y no conocía `isync`. ARM reordena
  lecturas y escrituras como el PowerPC: sin barreras, otro hilo puede ver un cerrojo del juego
  liberado antes que lo escrito dentro, o una marca antes que los datos que anuncia (listas de dibujo
  leídas a medio hacer durante un fotograma). Ahora el código generado llama a `REX_SYNC()`,
  `REX_LWSYNC()`, `REX_EIEIO()` y `REX_ISYNC()` (definidas en `init_h.inja`): `dmb ish`, `dmb ish`,
  `dmb ish` y `dmb ishld` en arm64; nada en x86. (`eieio` ordena también las lecturas de E/S y de la
  memoria de la GPU, no solo las escrituras: `dmb ishst` se quedaba corto; es rara, no cuesta.) Los accesos a memoria del juego ya eran `volatile`
  (eso solo frena al compilador, no al procesador). Las atómicas del kernel del SDK (cerrojos,
  secciones críticas) ya estaban bien en ARM.
- Relay online (`tools/relay/outrun_relay.py`): límites por IP y de difusiones, datos solo desde la
  dirección registrada con PDRH. `net_relay_server` admite varios servidores separados por comas.
- Versión: `apk.yml` fija `FERRARI_VERSION_NAME=0.1.<run_number>` (y `_CODE`); el APK sale como
  `OutRun-Android-v0.1.N.apk` dentro de `OutRun-Android-v0.1.N-cifrado.zip` (artefacto del mismo nombre).
- Mando táctil = InputDriver más (se mezcla con el mando y el teclado); avisos de botones de Xbox
  siempre (`controller_presence.h`); toques fuera de los botones llegan a SDL (ratón en menús).
- El proceso `:juego` se cierra al terminar la partida (el runtime no se reinicia en el mismo proceso).
- Drivers (lanzador; `Drivers.java`, `DriversActivity.java`): un driver de Vulkan propio, para
  Adreno o Mali, con libadrenotools (BSD-2, de bylaws; commit fijo en `fetch_deps.sh`, con su
  submódulo liblinkernsbypass). Su carga (`ADRENOTOOLS_DRIVER_CUSTOM`) no depende de la GPU: cambia
  el `vulkan.*.so` que pide el cargador de Vulkan de Android; lo de Adreno (libgsl, `/dev/kgsl-3d0`)
  son otras opciones que no se usan. Mali: PanVK de Mesa con `mali_kbase` o MaliSX2 (paquetes de
  adrenotools; uno de PanVK 26.3 pasa el instalador). `Drivers.gpu()` (por `/dev/kgsl-3d0`,
  `/dev/mali0` o el fabricante) solo orienta: no se bloquea ninguna GPU. El `.zip` (formato de libadrenotools: `meta.json` con `libraryName`) o la `.so`
  se sacan planos a `files/driver_gpu/` (interno: no carga de la memoria compartida), de solo
  lectura, comprobando arm64 y `minApi`. `JuegoActivity` pasa `FERRARI_DRIVER_DIR` (con «/» final:
  se concatena con el nombre), `FERRARI_DRIVER_LIB`, `FERRARI_DRIVER_NOMBRE` y `FERRARI_HOOK_DIR`
  (`nativeLibraryDir`: ahí deben estar `libhook_impl.so` y `libmain_hook.so`, por eso
  `useLegacyPackaging`). `ferrari::AbrirVulkan` (ferrari_android.cpp) abre una vez
  `libferrari_driver.so` (`native/driver_gpu.cpp`, `ferrari_abrir_driver` →
  `adrenotools_open_libvulkan`) y prueba que el driver ve alguna GPU (crea y destruye una instancia);
  si no, el del sistema. libadrenotools va SOLO en esa .so, nunca en libmain.so (el auditor lo
  comprueba): el constructor de liblinkernsbypass desprotege y recorre el `dlopen` de Bionic al
  cargarse, y así solo corre cuando hay un driver elegido. Los dos que crean Vulkan usan esa misma biblioteca: el presentador del SDK
  (`rex_vulkan_set_loader_override`/`rex_vulkan_loader_override`, exportadas de librexruntime;
  parche sdk-android en `vulkan_instance.cpp`) y Plume (`volkInitializeCustom`, parche
  plume-android). El registro saca «Driver de GPU: …» y «ORNATIVE GPU …: driver …»
  (`VkPhysicalDeviceDriverProperties`); el informe de cierre, la línea «Driver de GPU», y su aviso,
  el botón «Quitar driver». Licencias en `assets/licencias/` (build.gradle.kts).
- `apk.yml` se lanza a mano o con `[apk]` en el mensaje del commit subido a `desarrollo` (así usa la
  caché de DXC de esa rama). `comprobar.yml` usa ccache para el SDK, nunca para `outrun` (código generado).
- Gradle baja lo de Maven Central del espejo de Google (`settings.gradle.kts`, antes que
  `mavenCentral()`): Maven Central responde 429 (Too Many Requests) a los runners de GitHub a ratos y
  tumbaba el paso «APK (Gradle)» aun con sus tres intentos.

## Estado (23-12-2026)
- APK completo (~354 MB con el juego) probado por el usuario en Pixel 11, AYN Odin 2 Portal y
  Anbernic RG 477M. En la RG 477M (Mali-G615, pantalla 4:3) salía una barra que destellaba arriba a la
  derecha con las luces: corregido (probablemente) con la invalidación de la memoria de lectura; si
  sigue, pedir el registro (Opciones > Rendimiento > Compartir el registro: lleva la línea
  «ORNATIVE readback memory» que dice si esa memoria es coherente).
- AYN Odin 3 (Snapdragon 8 Elite: núcleos Oryon y Adreno 830): el HUD de carrera parpadeaba en todos
  los modos (más en HD), enseñando a ratos otras texturas (copia borrosa de la escena, el coche, un
  rectángulo rojo) o nada, y las nubes bajas aparecían y desaparecían de un fotograma a otro: piezas
  sueltas de 1-2 fotogramas, solo en la Odin 3 (no en la Odin 2 Portal, 8 Gen 2, ni en la RG 477M,
  Dimensity 8300, ni en el Pixel 11: todos con núcleos Cortex de ARM). Los huecos de textura NO eran la
  causa (registro de v0.1.79: 514-530 de 4096 usados, ninguna petición sin hueco). Revisado sin
  encontrar fallo: descriptores por fotograma, barreras de Plume, copia de constantes, retiro de
  texturas, resolución de profundidad (0 copias), interpolación (estaba en 60). Causa más probable: las
  barreras de memoria que faltaban (arriba): los Oryon reordenan mucho más que los Cortex, como los
  chips M de Apple. Si sigue con las barreras, el siguiente sospechoso es el driver de la Adreno 830:
  para probarlo sin tocar el juego está Drivers (v0.1.87: un Qualcomm más nuevo o Turnip).
