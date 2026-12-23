// Ferrari-Chic: puente entre la app Android (Java) y el recomp de OutRun.
//
// - Mando táctil: un InputDriver de ReXGlue para el jugador 1 cuyo estado
//   rellena la app (botones XInput, dirección analógica y gatillos). El
//   InputSystem lo mezcla con el mando físico y el teclado.
// - Vibración del juego hacia la app (Nativo.vibrar) y avisos de logros.
// - Ajustes rápidos de la partida (Nativo.ajustar / recargarAjustesPc): el cvar
//   se cambia al momento y, si el menú de ajustes de PC lo aplica en vivo
//   (filtro de imagen, FPS), igual que ese menú; pc-settings.toml lo escribe la
//   app y la sesión del menú lo vuelve a leer.
// - Plume (el renderizador nativo del port de PC) es el único renderizador.
// - Driver de GPU personalizado (lanzador > Drivers): Vulkan se abre con
//   libadrenotools y el driver elegido, para el presentador del SDK y para Plume.

#include <jni.h>
#include <android/log.h>
#include <dlfcn.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>

// Solo los tipos (las funciones se piden al driver): así no choca con volk.
#ifndef VK_NO_PROTOTYPES
#define VK_NO_PROTOTYPES
#endif
#include <vulkan/vulkan.h>

#include <rex/audio/audio_system.h>
#include <rex/chrono/clock.h>
#include <rex/cvar.h>
#include <rex/input/input.h>
#include <rex/input/input_driver.h>
#include <rex/kernel/xam/netplay.h>
#include <rex/logging.h>
#include <rex/runtime.h>
#include <rex/system/kernel_state.h>

#include "../third_party/outrun/src/pc_menu.h"  // (ajustes de PC: ApplyLive, ReloadSettingsFromFile)

#if !OUTRUN_HAS_NATIVE
#error "Ferrari-Chic necesita el renderizador nativo (Plume): falta DXC para Android (tools/dxc_android.sh)"
#endif

namespace {

using rex::X_RESULT;
using rex::X_STATUS;
using rex::input::X_INPUT_CAPABILITIES;
using rex::input::X_INPUT_KEYSTROKE;
using rex::input::X_INPUT_STATE;
using rex::input::X_INPUT_VIBRATION;

std::atomic<uint32_t> g_buttons{0};
std::atomic<int32_t> g_steer{0};      // -32767..32767
std::atomic<uint32_t> g_gas{0};       // 0..255
std::atomic<uint32_t> g_brake{0};     // 0..255
std::atomic<uint32_t> g_pulse{0};     // botones que se sueltan solos
std::atomic<int64_t> g_pulse_until{0};
std::atomic<uint32_t> g_packet{0};
std::atomic<bool> g_auto_gas{false};
std::atomic<double> g_cheat_speed{1.0};
std::atomic<double> g_applied_speed{1.0};

bool EnPartidaMultijugador() {
  return rex::kernel::xam::netplay::IsHostingSession() ||
         rex::kernel::xam::netplay::IsJoinedSession();
}

void SincronizarVelocidadOnline() {
  const double target =
      EnPartidaMultijugador() ? 1.0 : g_cheat_speed.load(std::memory_order_relaxed);
  if (target != g_applied_speed.load(std::memory_order_relaxed)) {
    g_applied_speed.store(target, std::memory_order_relaxed);
    rex::chrono::Clock::set_guest_time_scalar(target);
  }
}

JavaVM* g_vm = nullptr;
jclass g_nativo = nullptr;
jmethodID g_vibrar = nullptr;
jmethodID g_logro = nullptr;

int64_t NowMs() {
  return std::chrono::duration_cast<std::chrono::milliseconds>(
             std::chrono::steady_clock::now().time_since_epoch())
      .count();
}

void Vibrar(int left, int right) {
  if (!g_vm || !g_nativo || !g_vibrar) return;
  JNIEnv* env = nullptr;
  bool attached = false;
  if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
    if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
    attached = true;
  }
  env->CallStaticVoidMethod(g_nativo, g_vibrar, left, right);
  if (env->ExceptionCheck()) env->ExceptionClear();
  if (attached) g_vm->DetachCurrentThread();
}

extern "C" void ferrari_notify_achievement(uint32_t id) {
  if (!g_vm || !g_nativo || !g_logro) return;
  JNIEnv* env = nullptr;
  bool attached = false;
  if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
    if (g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
    attached = true;
  }
  env->CallStaticVoidMethod(g_nativo, g_logro, static_cast<jint>(id));
  if (env->ExceptionCheck()) env->ExceptionClear();
  if (attached) g_vm->DetachCurrentThread();
}

class TouchInput final : public rex::input::InputDriver {
 public:
  TouchInput() : InputDriver(nullptr, 0) {}
  X_STATUS Setup() override { return X_STATUS_SUCCESS; }

  X_RESULT GetCapabilities(uint32_t user, uint32_t, X_INPUT_CAPABILITIES* caps) override {
    if (user != 0) return X_ERROR_DEVICE_NOT_CONNECTED;
    if (caps) {
      std::memset(caps, 0, sizeof(*caps));
      caps->type = 0x01;
      caps->sub_type = 0x01;
      caps->gamepad.buttons = 0xFFFF;
      caps->gamepad.left_trigger = 0xFF;
      caps->gamepad.right_trigger = 0xFF;
      caps->gamepad.thumb_lx = static_cast<int16_t>(0x7FFF);
      caps->gamepad.thumb_ly = static_cast<int16_t>(0x7FFF);
      caps->vibration.left_motor_speed = 0xFFFF;
      caps->vibration.right_motor_speed = 0xFFFF;
    }
    return X_ERROR_SUCCESS;
  }

  X_RESULT GetState(uint32_t user, X_INPUT_STATE* state) override {
    if (user != 0) return X_ERROR_DEVICE_NOT_CONNECTED;
    if (!state) return X_ERROR_BAD_ARGUMENTS;
    uint32_t buttons = g_buttons.load(std::memory_order_relaxed);
    const uint32_t pulse = g_pulse.load(std::memory_order_acquire);
    if (pulse) {
      if (NowMs() < g_pulse_until.load(std::memory_order_relaxed)) {
        buttons |= pulse;
      } else {
        g_pulse.store(0, std::memory_order_relaxed);
      }
    }
    std::memset(state, 0, sizeof(*state));
    state->packet_number = g_packet.load(std::memory_order_relaxed);
    state->gamepad.buttons = static_cast<uint16_t>(buttons);
    SincronizarVelocidadOnline();
    const uint32_t brake = g_brake.load(std::memory_order_relaxed);
    uint32_t gas = g_gas.load(std::memory_order_relaxed);
    if (!EnPartidaMultijugador() && g_auto_gas.load(std::memory_order_relaxed) && brake < 20) {
      gas = 255;
    }
    state->gamepad.left_trigger = static_cast<uint8_t>(brake);
    state->gamepad.right_trigger = static_cast<uint8_t>(gas);
    state->gamepad.thumb_lx = static_cast<int16_t>(g_steer.load(std::memory_order_relaxed));
    return X_ERROR_SUCCESS;
  }

  X_RESULT SetState(uint32_t user, X_INPUT_VIBRATION* vibration) override {
    if (user != 0) return X_ERROR_DEVICE_NOT_CONNECTED;
    if (vibration) {
      const int left = static_cast<uint16_t>(vibration->left_motor_speed);
      const int right = static_cast<uint16_t>(vibration->right_motor_speed);
      if (left != last_left_ || right != last_right_) {
        last_left_ = left;
        last_right_ = right;
        Vibrar(left, right);
      }
    }
    return X_ERROR_SUCCESS;
  }

  X_RESULT GetKeystroke(uint32_t, uint32_t, X_INPUT_KEYSTROKE*) override {
    return X_ERROR_EMPTY;
  }

 private:
  int last_left_ = -1, last_right_ = -1;
};

}  // namespace

namespace ferrari {
std::unique_ptr<rex::input::InputDriver> CreateTouchInput() {
  return std::make_unique<TouchInput>();
}
}  // namespace ferrari

extern "C" void rex_set_paused(bool paused);

// SDK (parche sdk-android): la biblioteca de Vulkan que usan su presentador y Plume en lugar del
// cargador del sistema. `open` se llama la primera vez que alguien pide Vulkan.
extern "C" void rex_vulkan_set_loader_override(void* (*open)());

namespace ferrari {
// ¿Ve el driver alguna GPU? Uno que no es para esta (un Turnip en una Mali, un PanVK en una Adreno,
// o uno sin soporte para ese modelo) no ve ninguna, y el juego no arrancaría: entonces se usa el del
// sistema. `gpu`: el nombre que da.
bool DriverVeGpu(void* lib, std::string& gpu) {
  const auto gipa = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(lib, "vkGetInstanceProcAddr"));
  const auto crear = gipa ? reinterpret_cast<PFN_vkCreateInstance>(gipa(nullptr, "vkCreateInstance")) : nullptr;
  if (!crear) return false;
  VkApplicationInfo app{};
  app.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
  app.pApplicationName = "Ferrari-Chic";
  app.apiVersion = VK_API_VERSION_1_1;
  VkInstanceCreateInfo ci{};
  ci.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
  ci.pApplicationInfo = &app;
  VkInstance inst = VK_NULL_HANDLE;
  if (crear(&ci, nullptr, &inst) != VK_SUCCESS || inst == VK_NULL_HANDLE) return false;
  const auto destruir = reinterpret_cast<PFN_vkDestroyInstance>(gipa(inst, "vkDestroyInstance"));
  const auto enumerar = reinterpret_cast<PFN_vkEnumeratePhysicalDevices>(gipa(inst, "vkEnumeratePhysicalDevices"));
  const auto propiedades =
      reinterpret_cast<PFN_vkGetPhysicalDeviceProperties>(gipa(inst, "vkGetPhysicalDeviceProperties"));
  uint32_t n = 1;
  VkPhysicalDevice dev = VK_NULL_HANDLE;
  if (!enumerar || enumerar(inst, &n, &dev) < 0) n = 0;  // (VK_INCOMPLETE con más de una: vale)
  if (n > 0 && dev != VK_NULL_HANDLE && propiedades) {
    VkPhysicalDeviceProperties p{};
    propiedades(dev, &p);
    gpu = p.deviceName;
  }
  if (destruir) destruir(inst, nullptr);
  return n > 0 && dev != VK_NULL_HANDLE;
}

// Driver de GPU personalizado (lanzador > Drivers; Drivers.java). La app deja en el entorno,
// antes de arrancar el juego: FERRARI_DRIVER_DIR (la carpeta del driver en el almacenamiento interno,
// con «/» al final), FERRARI_DRIVER_LIB (su biblioteca), FERRARI_DRIVER_NOMBRE (para el registro) y
// FERRARI_HOOK_DIR (nativeLibraryDir, con las bibliotecas de enganche de libadrenotools:
// libhook_impl.so y libmain_hook.so). libadrenotools abre una copia del cargador de Vulkan del
// sistema que carga ese driver en lugar del vulkan.*.so del móvil (Adreno, Mali o la que sea: esa
// parte de libadrenotools no depende de la GPU). libadrenotools está en libferrari_driver.so
// (native/driver_gpu.cpp), que solo se abre aquí. Una sola vez; si no se puede, el del sistema.
void* AbrirVulkan() {
  static void* lib = nullptr;
  static std::once_flag una_vez;
  std::call_once(una_vez, [] {
    const char* dir = std::getenv("FERRARI_DRIVER_DIR");
    const char* so = std::getenv("FERRARI_DRIVER_LIB");
    const char* enganches = std::getenv("FERRARI_HOOK_DIR");
    if (!dir || !*dir || !so || !*so || !enganches || !*enganches) return;
    const char* nombre = std::getenv("FERRARI_DRIVER_NOMBRE");
    if (!nombre || !*nombre) nombre = so;
    void* h = nullptr;
    if (void* m = dlopen("libferrari_driver.so", RTLD_NOW | RTLD_LOCAL)) {
      using Abrir = void* (*)(const char*, const char*, const char*);
      if (const auto abrir = reinterpret_cast<Abrir>(dlsym(m, "ferrari_abrir_driver"))) h = abrir(enganches, dir, so);
    } else {
      const char* e = dlerror();
      REXLOG_WARN("Driver de GPU: no se pudo abrir libferrari_driver.so: {}", e ? e : "?");
    }
    std::string gpu;
    if (h && !DriverVeGpu(h, gpu)) {
      // (Se queda abierto sin usar: cerrar un driver que ya creó una instancia no es seguro.)
      REXLOG_WARN("Driver de GPU: {} no ve ninguna GPU en este móvil: se usa el del sistema", nombre);
      __android_log_print(ANDROID_LOG_WARN, "Ferrari", "Driver de GPU: %s no ve ninguna GPU", nombre);
      return;
    }
    if (h) {
      REXLOG_INFO("Driver de GPU: {} ({}{}), con libadrenotools: {}", nombre, dir, so, gpu);
      __android_log_print(ANDROID_LOG_INFO, "Ferrari", "Driver de GPU: %s (%s%s): %s", nombre, dir, so,
                          gpu.c_str());
    } else {
      REXLOG_WARN("Driver de GPU: no se pudo cargar {} ({}{}): se usa el del sistema", nombre, dir, so);
      __android_log_print(ANDROID_LOG_WARN, "Ferrari", "Driver de GPU: no se pudo cargar %s (%s%s)", nombre,
                          dir, so);
    }
    lib = h;
  });
  return lib;
}
}  // namespace ferrari

extern "C" int rex_decode_xma_to_wav(const char* xma_path, const char* wav_path);

extern "C" {

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*) {
  g_vm = vm;
  JNIEnv* env = nullptr;
  if (vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
  jclass local = env->FindClass("es/kbretro/ferrari/Nativo");
  if (local) {
    g_nativo = static_cast<jclass>(env->NewGlobalRef(local));
    g_vibrar = env->GetStaticMethodID(g_nativo, "vibrar", "(II)V");
    g_logro = env->GetStaticMethodID(g_nativo, "logro", "(I)V");
    env->DeleteLocalRef(local);
  }
  if (env->ExceptionCheck()) env->ExceptionClear();
  // Antes de que nadie abra Vulkan (el juego arranca después, en el hilo de SDL).
  rex_vulkan_set_loader_override(&ferrari::AbrirVulkan);
  __android_log_print(ANDROID_LOG_INFO, "Ferrari", "libmain cargada");
  return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL Java_es_kbretro_ferrari_Nativo_tactil(JNIEnv*, jclass, jint buttons,
                                                            jfloat steer, jfloat gas,
                                                            jfloat brake) {
  g_buttons.store(static_cast<uint32_t>(buttons) & 0xFFFF, std::memory_order_relaxed);
  g_steer.store(static_cast<int32_t>(std::clamp(steer, -1.0f, 1.0f) * 32767.0f),
                std::memory_order_relaxed);
  g_gas.store(static_cast<uint32_t>(std::clamp(gas, 0.0f, 1.0f) * 255.0f),
              std::memory_order_relaxed);
  g_brake.store(static_cast<uint32_t>(std::clamp(brake, 0.0f, 1.0f) * 255.0f),
                std::memory_order_relaxed);
  g_packet.fetch_add(1, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL Java_es_kbretro_ferrari_Nativo_pulsar(JNIEnv*, jclass, jint buttons,
                                                            jint ms) {
  g_pulse_until.store(NowMs() + std::max(ms, 30), std::memory_order_relaxed);
  g_pulse.store(static_cast<uint32_t>(buttons) & 0xFFFF, std::memory_order_release);
  g_packet.fetch_add(1, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL Java_es_kbretro_ferrari_Nativo_pausar(JNIEnv*, jclass,
                                                            jboolean pausar) {
  const bool p = (pausar == JNI_TRUE);
  if (p) {
    g_buttons.store(0, std::memory_order_relaxed);
    g_pulse.store(0, std::memory_order_relaxed);
    g_gas.store(0, std::memory_order_relaxed);
    g_brake.store(0, std::memory_order_relaxed);
    g_steer.store(0, std::memory_order_relaxed);
    Vibrar(0, 0);
  }
  rex_set_paused(p);
  if (auto* ks = rex::system::kernel_state()) {
    if (auto* emu = ks->emulator()) {
      if (auto* audio = static_cast<rex::audio::AudioSystem*>(emu->audio_system())) {
        if (p) audio->Pause();
        else audio->Resume();
      }
    }
  }
}

JNIEXPORT void JNICALL Java_es_kbretro_ferrari_Nativo_ajustar(JNIEnv* env, jclass, jstring clave,
                                                             jstring valor) {
  if (!clave || !valor) return;
  const char* k = env->GetStringUTFChars(clave, nullptr);
  const char* v = env->GetStringUTFChars(valor, nullptr);
  if (k && v) {
    if (std::strcmp(k, "outrun_cheat_gas") == 0) {
      g_auto_gas.store(std::strcmp(v, "true") == 0, std::memory_order_relaxed);
    } else if (std::strcmp(k, "outrun_cheat_speed") == 0) {
      const double spd = std::clamp(std::atof(v), 0.5, 2.0);
      g_cheat_speed.store(spd, std::memory_order_relaxed);
      SincronizarVelocidadOnline();
    } else if (std::strcmp(k, "gpu_native") == 0 || std::strcmp(k, "gpu") == 0) {
      // Plume en Vulkan siempre: no se cambia de renderizador desde la app.
    } else {
      rex::cvar::SetFlagByName(k, v);
      // Lo que el menú de ajustes de PC aplica en vivo (p. ej. el filtro de imagen,
      // que el presentador recoge en su hilo), se aplica igual que allí.
      outrun::pc_menu::ApplyLive(k, v);
    }
  }
  if (k) env->ReleaseStringUTFChars(clave, k);
  if (v) env->ReleaseStringUTFChars(valor, v);
}

// La app ha escrito pc-settings.toml durante la partida: la sesión del menú de
// ajustes de PC lo vuelve a leer, para que un «Aceptar» en ese menú no lo pise.
JNIEXPORT void JNICALL Java_es_kbretro_ferrari_Nativo_recargarAjustesPc(JNIEnv*, jclass) {
  outrun::pc_menu::ReloadSettingsFromFile();
}

JNIEXPORT jboolean JNICALL Java_es_kbretro_ferrari_Nativo_decodificarXma(
    JNIEnv* env, jclass, jstring xma, jstring wav) {
  if (!xma || !wav) return JNI_FALSE;
  const char* x = env->GetStringUTFChars(xma, nullptr);
  const char* w = env->GetStringUTFChars(wav, nullptr);
  const int rc = (x && w) ? rex_decode_xma_to_wav(x, w) : -1;
  if (x) env->ReleaseStringUTFChars(xma, x);
  if (w) env->ReleaseStringUTFChars(wav, w);
  return rc == 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_es_kbretro_ferrari_Nativo_enPartidaMultijugador(JNIEnv*, jclass) {
  const bool activo = rex::kernel::xam::netplay::IsHostingSession() ||
                      rex::kernel::xam::netplay::IsJoinedSession();
  return activo ? JNI_TRUE : JNI_FALSE;
}

}  // extern "C"
