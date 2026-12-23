# Ferrari-Chic: OutRun Online Arcade (recomp de Xbox 360) para Android arm64.
# El juego se compila como libmain.so; el SDK ReXGlue, desde el código fuente,
# en el mismo árbol (librexruntime.so, librexgpu-xenos.so y libSDL3.so).
cmake_minimum_required(VERSION 3.25)
project(ferrari_chic LANGUAGES C CXX)

if(NOT ANDROID)
    message(FATAL_ERROR "Este CMakeLists.txt es para Android (NDK). El código generado se hace con tools/codegen.sh.")
endif()

set(REXSDK_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/rexglue-sdk" CACHE PATH "ReXGlue SDK (tools/fetch_deps.sh)")
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(REXGLUE_ENABLE_TRACY OFF CACHE BOOL "" FORCE)
set(REXGLUE_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(REXGLUE_USE_VULKAN ON CACHE BOOL "" FORCE)
# Filtros de imagen del port de PC (nitidez CAS y FSR 1), como en su compilación de Linux.
set(REXGLUE_OUTRUN_SPATIAL_FILTERS ON CACHE BOOL "" FORCE)
# volk con las funciones de Android (Plume las enlaza a través de la copia del SDK).
set(VOLK_STATIC_DEFINES "VK_USE_PLATFORM_ANDROID_KHR" CACHE STRING "" FORCE)
# Renderizador nativo del port de PC (Plume, con XenosRecomp y DXC traduciendo los shaders
# en el móvil). Es el único renderizador del port: sin libdxcompiler.so para Android
# (tools/dxc_android.sh) no se compila.
set(OUTRUN_DXC_ANDROID_LIB "${CMAKE_CURRENT_SOURCE_DIR}/build/dxc-android/lib/libdxcompiler.so" CACHE FILEPATH "DXC arm64")
if(NOT EXISTS "${OUTRUN_DXC_ANDROID_LIB}")
    message(FATAL_ERROR "Falta DXC para Android (${OUTRUN_DXC_ANDROID_LIB}): sh tools/dxc_android.sh. "
                        "Plume es el único renderizador de Ferrari-Chic.")
endif()
set(OUTRUN_NATIVE_RENDERER ON CACHE BOOL "" FORCE)

if(NOT EXISTS "${REXSDK_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "Falta el SDK: sh tools/fetch_deps.sh")
endif()
if(NOT EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/third_party/outrun/generated/default/sources.cmake")
    message(FATAL_ERROR "Falta el código generado: python3 tools/preparar_juego.py <paquete> && sh tools/codegen.sh")
endif()

# libc++ del NDK frente a libstdc++ del port de PC: comprobar qué falta y completarlo
# con native/libcxx_compat.h (incluido en todo el C++).
include(CheckCXXSourceCompiles)
set(CMAKE_REQUIRED_FLAGS "-std=c++23")
check_cxx_source_compiles([=[
#include <chrono>
struct A { using duration = std::chrono::nanoseconds; using rep = long long; using period = std::nano;
  using time_point = std::chrono::time_point<A>; static constexpr bool is_steady = false; };
template <> struct std::chrono::clock_time_conversion<A, A> {};
int main() { return 0; }]=] FERRARI_HAS_CLOCK_CAST)
check_cxx_source_compiles([=[
#include <stop_token>
#include <thread>
int main() { std::jthread t([](std::stop_token s) { (void)s.stop_requested(); }); return 0; }]=] FERRARI_HAS_JTHREAD)
check_cxx_source_compiles([=[
#include <charconv>
int main() { double d; const char s[] = "1.5"; auto r = std::from_chars(s, s + 3, d, std::chars_format::general); return int(r.ec != std::errc()); }]=] FERRARI_HAS_FROM_CHARS_FLOAT)
unset(CMAKE_REQUIRED_FLAGS)
foreach(_f CLOCK_CAST JTHREAD FROM_CHARS_FLOAT)
    if(FERRARI_HAS_${_f})
        add_compile_definitions(FERRARI_NEED_${_f}=0)
    else()
        add_compile_definitions(FERRARI_NEED_${_f}=1)
        message(STATUS "libc++ sin ${_f}: se usa native/libcxx_compat.h")
    endif()
endforeach()
add_compile_options("$<$<COMPILE_LANGUAGE:CXX>:SHELL:-include ${CMAKE_CURRENT_SOURCE_DIR}/native/libcxx_compat.h>")

# ccache (si está) para el SDK y las bibliotecas; nunca para el juego (código generado de
# la xex): así la caché de Actions no guarda nada derivado del juego.
find_program(FERRARI_CCACHE ccache)
if(FERRARI_CCACHE)
    set(CMAKE_C_COMPILER_LAUNCHER "${FERRARI_CCACHE}")
    set(CMAKE_CXX_COMPILER_LAUNCHER "${FERRARI_CCACHE}")
endif()

add_subdirectory(third_party/outrun)
set_target_properties(outrun PROPERTIES C_COMPILER_LAUNCHER "" CXX_COMPILER_LAUNCHER "")

# Puente con la app (mando táctil, vibración, ajustes en partida): native/ferrari_android.cpp.
target_sources(outrun PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/native/ferrari_android.cpp")
# Cabeceras de imgui (en PC venían con el SDK instalado). Solo las cabeceras: el código de
# imgui ya está dentro de librexruntime.so y una segunda copia tendría otro contexto.
target_include_directories(outrun PRIVATE "${REXSDK_DIR}/thirdparty/imgui")

# libadrenotools (tools/fetch_deps.sh): drivers de GPU personalizados para Adreno (lanzador >
# Cargar drivers), en su propia libferrari_driver.so (native/driver_gpu.cpp), que el puente abre
# solo si hay un driver elegido: liblinkernsbypass hace trucos con el enlazador al cargarse y así no
# toca a nadie más. Sus bibliotecas de enganche libhook_impl.so y libmain_hook.so van sueltas en el
# APK (tools/compilar_nativo.sh), donde las busca.
set(FERRARI_ADRENOTOOLS_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libadrenotools")
if(NOT EXISTS "${FERRARI_ADRENOTOOLS_DIR}/lib/linkernsbypass/CMakeLists.txt")
    message(FATAL_ERROR "Falta libadrenotools: sh tools/fetch_deps.sh")
endif()
add_subdirectory("${FERRARI_ADRENOTOOLS_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/libadrenotools" EXCLUDE_FROM_ALL)
add_library(ferrari_driver SHARED "${CMAKE_CURRENT_SOURCE_DIR}/native/driver_gpu.cpp")
target_link_libraries(ferrari_driver PRIVATE adrenotools)

# Plume (renderizador nativo): en PC sus cabeceras de SDL3, imgui y RenderDoc venían del
# SDK instalado (OUTRUN_SDK_PREFIX); aquí salen del SDK del mismo árbol.
if(NOT TARGET outrun_native)
    message(FATAL_ERROR "El recomp no generó el renderizador nativo (outrun_native): Plume es obligatorio")
endif()
if(TARGET outrun_native)
    set(_fc_includes "${REXSDK_DIR}/thirdparty/imgui" "${REXSDK_DIR}/thirdparty/renderdoc"
        "${REXSDK_DIR}/thirdparty/sdl3/include")
    target_include_directories(outrun_native PRIVATE ${_fc_includes})
    target_include_directories(outrun_plume PRIVATE ${_fc_includes})
    target_include_directories(outrun_xenosrecomp PRIVATE ${_fc_includes})
endif()
