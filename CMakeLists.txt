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
# El renderizador nativo (Plume) necesita DXC al vuelo: segunda fase.
set(OUTRUN_NATIVE_RENDERER OFF CACHE BOOL "" FORCE)

if(NOT EXISTS "${REXSDK_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "Falta el SDK: sh tools/fetch_deps.sh")
endif()
if(NOT EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/third_party/outrun/generated/default/sources.cmake")
    message(FATAL_ERROR "Falta el código generado: python3 tools/preparar_juego.py <paquete> && sh tools/codegen.sh")
endif()

add_subdirectory(third_party/outrun)

# Puente con la app (mando táctil, vibración): native/ferrari_android.cpp.
target_sources(outrun PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/native/ferrari_android.cpp")
