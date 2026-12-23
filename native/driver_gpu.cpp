// Ferrari-Chic: libferrari_driver.so, lo único que usa libadrenotools (lanzador > Cargar drivers).
//
// Va aparte de libmain.so a propósito: liblinkernsbypass (dentro de libadrenotools) tiene un
// constructor que, al cargarse, desprotege y recorre el dlopen de Bionic para dar con el del
// enlazador. Aquí solo corre cuando hay un driver elegido (ferrari::AbrirVulkan la abre con
// dlopen); sin driver, el juego no la carga y arranca como siempre en todos los móviles.

#include <dlfcn.h>

#include <adrenotools/driver.h>

// Vulkan con el driver `dir` + `so` (dir con «/» al final, en el almacenamiento interno), con las
// bibliotecas de enganche (libhook_impl.so, libmain_hook.so) de `enganches`. Devuelve el handle de
// una copia del cargador de Vulkan del sistema que carga ese driver, o null.
extern "C" __attribute__((visibility("default"))) void* ferrari_abrir_driver(const char* enganches,
                                                                           const char* dir,
                                                                           const char* so) {
  return adrenotools_open_libvulkan(RTLD_NOW, ADRENOTOOLS_DRIVER_CUSTOM, nullptr, enganches, dir, so,
                                    nullptr, nullptr);
}
