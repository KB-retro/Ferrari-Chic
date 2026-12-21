package es.kbretro.ferrari;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Ajustes: los del juego van a outrun.toml (el mismo archivo que el port de PC,
 *  editado por clave, nunca reescrito entero) y los del port, a preferencias. */
final class Ajustes {
    private Ajustes() {}

    /** Ajustes del port, los mismos en el lanzador y en el proceso del juego (PrefsCompartidas). */
    static SharedPreferences prefs(Context c) {
        return PrefsCompartidas.de(c);
    }

    /** true en el proceso «:juego» (JuegoActivity): el juego nativo está en marcha. */
    static volatile boolean enPartida;

    /** Carpeta de la app (Android/data/es.kbretro.ferrari/files): juego, partidas, registros. */
    static File carpeta(Context c) {
        File d = c.getExternalFilesDir(null);
        return d != null ? d : c.getFilesDir();
    }

    static File juego(Context c) { return new File(carpeta(c), "assets"); }

    static boolean juegoImportado(Context c) {
        return new File(juego(c), "default.xex").isFile() && new File(carpeta(c), "importado.txt").isFile();
    }

    static final String RELAY_ONLINE_DEFECTO = "51.170.39.110:30760";

    static File toml(Context c) { return new File(carpeta(c), "outrun.toml"); }
    static File pcSettings(Context c) { return new File(carpeta(c), "pc-settings.toml"); }
    static File mpSettings(Context c) { return new File(carpeta(c), "multiplayer-settings.toml"); }

    /** Crea outrun.toml desde la plantilla del port de PC y fija lo que Android necesita. */
    static void prepararToml(Context c) throws IOException {
        File f = toml(c);
        if (!f.isFile()) {
            try (InputStream in = c.getAssets().open("outrun.toml")) {
                Files.copy(in, f.toPath());
            }
            aplicarPerfilRecomendado(c);
        } else if (!prefs(c).getString("perfil_soc", "").equals(perfilSoC())
                || ("sd865_d8300".equals(perfilSoC()) && !prefs(c).getBoolean("perfil_d8300_v3", false))) {
            aplicarPerfilRecomendado(c);
        }
        if (!prefs(c).getBoolean("aspecto_auto_v1", false)) {
            poner(c, "outrun_aspect_ratio", aspectoRecomendado(c));
            prefs(c).edit().putBoolean("aspecto_auto_v1", true).apply();
        }
        if (!prefs(c).getBoolean("online_relay_v1", false)) {
            String actualRelay = leerEn(f, "net_relay_server");
            if (actualRelay == null || actualRelay.isEmpty()) {
                poner(c, "net_relay_server", "\"" + RELAY_ONLINE_DEFECTO + "\"");
            }
            poner(c, "net_private_match", "true");
            poner(c, "outrun_local_sessions", "true");
            File mp = mpSettings(c);
            if (mp.isFile() && "".equals(leerEn(mp, "relay_server"))) {
                ponerEn(mp, "relay_server", "\"" + RELAY_ONLINE_DEFECTO + "\"", true);
            }
            prefs(c).edit().putBoolean("online_relay_v1", true).apply();
        }
        // Plume (el renderizador nativo del port de PC) en Vulkan: el único renderizador.
        if (!hayPlume(c)) throw new IOException("este APK no trae Plume (libdxcompiler.so y assets/nativo)");
        copiarNativo(c);
        poner(c, "gpu_native", "true");
        poner(c, "gpu", "\"vulkan\"");
        poner(c, "fullscreen", "true");
        poner(c, "license_mask", "1");
        // Castellano la primera vez; luego, el idioma que se elija en el juego.
        if (!prefs(c).getBoolean("idioma_v1", false)) {
            poner(c, "user_language", "5");
            prefs(c).edit().putBoolean("idioma_v1", true).apply();
        }
    }

    static String perfilSoC() {
        String soc = "";
        if (android.os.Build.VERSION.SDK_INT >= 31 && android.os.Build.SOC_MODEL != null) {
            soc = android.os.Build.SOC_MODEL.toUpperCase(java.util.Locale.ROOT);
        }
        String hw = (android.os.Build.BOARD + " " + android.os.Build.HARDWARE + " " + android.os.Build.MODEL)
                .toLowerCase(java.util.Locale.ROOT);
        // Nombres de plataforma completos, no trozos: «sun» (Snapdragon 8 Elite) no es «sunfish»
        // (Pixel 4a, gama media), ni «taro» es «tarot».
        if (soc.contains("SM8550") || soc.contains("QCS8550") || soc.contains("SM8650") || soc.contains("SM8750")
                || tieneNombre(hw, "kalama", "pineapple", "sun")) {
            return "sd8g2";
        }
        if (soc.contains("SM8250") || soc.contains("SM8350") || soc.contains("SM8450") || soc.contains("SM8475")
                || soc.contains("MT6897") || soc.contains("MT6983") || soc.contains("MT6985")
                || tieneNombre(hw, "kona", "lahaina", "taro", "mt6897")) {
            return "sd865_d8300";
        }
        return "medio";
    }

    /** ¿Alguna palabra entera de `texto` (separadas por lo que no sea letra o cifra) es uno de `nombres`? */
    static boolean tieneNombre(String texto, String... nombres) {
        for (String palabra : texto.split("[^a-z0-9]+")) {
            for (String n : nombres) if (palabra.equals(n)) return true;
        }
        return false;
    }

    static String nombrePerfilDetectado() {
        switch (perfilSoC()) {
            case "sd8g2": return "Gama alta (SD 8 Gen 2+): 1.5x 1080p, CAS, AF 4x, HUD HD";
            case "sd865_d8300": return "Equilibrado (Dimensity 8300 / SD 865+): 1x, CAS, AF 4x, HUD HD";
            default: return "Rendimiento (gama media): 0.75x, FSR, HUD HD";
        }
    }

    /** Ajustes visuales y de rendimiento recomendados según el SoC detectado. */
    static void aplicarPerfilRecomendado(Context c) {
        File pc = pcSettings(c);
        if (pc.isFile()) pc.delete();
        String perfil = perfilSoC();
        if ("sd8g2".equals(perfil)) {
            poner(c, "resolution_scale", "1");
            poner(c, "gpu_native_scale_pct", "150");
            poner(c, "gpu_native_texture_filtering", "2");
            poner(c, "outrun_present_filter", "1");
        } else if ("sd865_d8300".equals(perfil)) {
            poner(c, "resolution_scale", "1");
            poner(c, "gpu_native_scale_pct", "100");
            poner(c, "gpu_native_texture_filtering", "2");
            poner(c, "outrun_present_filter", "1");
        } else {
            poner(c, "resolution_scale", "1");
            poner(c, "gpu_native_scale_pct", "75");
            poner(c, "gpu_native_texture_filtering", "0");
            poner(c, "outrun_present_filter", "2");
        }
        poner(c, "gpu_native_msaa", "1");
        poner(c, "outrun_hud", "2");
        poner(c, "occlusion_query_enable",
                ("sd8g2".equals(perfil) || "sd865_d8300".equals(perfil)) ? "true" : "false");
        poner(c, "outrun_aspect_ratio", aspectoRecomendado(c));
        poner(c, "vsync", "true");
        poner(c, "show_fps", "false");
        poner(c, "outrun_frame_rate", "60");
        prefs(c).edit().putString("perfil_soc", perfil)
                .putBoolean("aspecto_auto_v1", true)
                .putBoolean("perfil_d8300_v3", true)
                .apply();
    }

    /** Devuelve "1" (4:3) si la pantalla es ~4:3 o 3:2, o "0" (16:9) si es panorámica. */
    static String aspectoRecomendado(Context c) {
        android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
        android.view.WindowManager wm = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        if (wm != null && wm.getDefaultDisplay() != null) {
            wm.getDefaultDisplay().getRealMetrics(dm);
        } else {
            dm = c.getResources().getDisplayMetrics();
        }
        int w = Math.max(dm.widthPixels, dm.heightPixels);
        int h = Math.min(dm.widthPixels, dm.heightPixels);
        return h > 0 && ((double) w / h) <= 1.55 ? "1" : "0";
    }

    /** ¿Este APK trae Plume (libdxcompiler.so y la lista de pipelines)? */
    static boolean hayPlume(Context c) {
        try {
            String[] a = c.getAssets().list("nativo");
            return a != null && a.length > 0
                    && new File(c.getApplicationInfo().nativeLibraryDir, "libdxcompiler.so").isFile();
        } catch (IOException e) {
            return false;
        }
    }

    /** native_pipelines.bin y hud/ junto a outrun.toml, donde Plume los busca (una vez por versión). */
    static void copiarNativo(Context c) throws IOException {
        String sello;
        try {
            android.content.pm.PackageInfo info = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            sello = info.getLongVersionCode() + "-" + info.lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            sello = "-1";
        }
        File marca = new File(carpeta(c), "nativo.version");
        if (marca.isFile() && new String(Files.readAllBytes(marca.toPath()), StandardCharsets.UTF_8).trim()
                .equals(sello)) return;
        copiarAsset(c, "nativo/native_pipelines.bin", new File(carpeta(c), "native_pipelines.bin"));
        String[] hud = c.getAssets().list("nativo/hud");
        if (hud != null) for (String h : hud) copiarAsset(c, "nativo/hud/" + h, new File(new File(carpeta(c), "hud"), h));
        // Una versión nueva puede traer shaders traducidos de otra forma: la caché se rehace sola
        // (va por versión de traducción), así que no se borra.
        Files.write(marca.toPath(), sello.getBytes(StandardCharsets.UTF_8));
    }

    private static void copiarAsset(Context c, String asset, File destino) throws IOException {
        destino.getParentFile().mkdirs();
        try (InputStream in = c.getAssets().open(asset)) {
            Files.copy(in, destino.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String leerEn(File f, String clave) {
        if (!f.isFile()) return null;
        try {
            for (String l : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String t = l.trim();
                if (t.startsWith("#")) continue;
                int i = t.indexOf('=');
                if (i > 0 && t.substring(0, i).trim().equals(clave)) {
                    String v = t.substring(i + 1).trim();
                    int com = v.indexOf(" #");
                    if (com >= 0) v = v.substring(0, com).trim();
                    return v.replace("\"", "");
                }
            }
        } catch (IOException ignored) {
        }
        return null;
    }

    static String leer(Context c, String clave, String porDefecto) {
        String v = leerEn(pcSettings(c), clave);
        if (v != null) return v;
        v = leerEn(toml(c), clave);
        return v != null ? v : porDefecto;
    }

    /** true si el archivo cambió. */
    private static boolean ponerEn(File f, String clave, String valor, boolean crearSiFalta) throws IOException {
        List<String> lineas = f.isFile() ? new ArrayList<>(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8))
                : new ArrayList<>();
        boolean hecho = false;
        for (int n = 0; n < lineas.size(); n++) {
            String t = lineas.get(n).trim();
            if (t.startsWith("#")) continue;
            int i = t.indexOf('=');
            if (i > 0 && t.substring(0, i).trim().equals(clave)) {
                lineas.set(n, clave + " = " + valor);
                hecho = true;
                break;
            }
        }
        if (!hecho) {
            if (!crearSiFalta) return false;
            lineas.add(clave + " = " + valor);
        }
        File tmp = new File(f.getPath() + ".tmp");
        Files.write(tmp.toPath(), lineas, StandardCharsets.UTF_8);
        if (!tmp.renameTo(f)) throw new IOException("rename");
        return true;
    }

    static void limpiarTrucos(Context c) {
        prefs(c).edit().putBoolean("truco_gas", false).putInt("truco_vel", 2).apply();
        if (toml(c).isFile()) poner(c, "gpu_native_test_timer", "0");
    }

    /** valor tal cual va en TOML: true, 2, "texto". Con el juego en marcha, el menú de
     *  ajustes de PC del juego vuelve a leer pc-settings.toml (si no, al aceptar en él
     *  guardaría los valores que cargó al empezar y pisaría este). */
    static void poner(Context c, String clave, String valor) {
        try {
            ponerEn(toml(c), clave, valor, true);
            File pc = pcSettings(c);
            if (pc.isFile() && ponerEn(pc, clave, valor, false) && enPartida) {
                try { Nativo.recargarAjustesPc(); } catch (UnsatisfiedLinkError ignored) { }
            }
        } catch (IOException e) {
            android.util.Log.w("Ferrari", "No se pudo guardar " + clave, e);
        }
    }

    // ---- del port (preferencias)
    static int vibracion(Context c) { return prefs(c).getInt("vibracion", 2); }
    static int vibracionTactil(Context c) { return prefs(c).getInt("vibracion_tactil", 1); }
    /** 0 = sin mando, 1 = siempre, 2 = nunca. */
    static int controlesTactiles(Context c) { return prefs(c).getInt("tactiles", 0); }
    static int opacidad(Context c) { return prefs(c).getInt("opacidad", 60); }
    /** 0 = botones (izquierda/derecha), 1 = inclinar el móvil. */
    static int direccion(Context c) { return prefs(c).getInt("direccion", 0); }
    static boolean musica(Context c) { return prefs(c).getBoolean("musica", true); }
    /** 0 = Retro (A, por defecto), 1 = Clásico (B), 2 = Moderno (C). */
    static int fondoLanzador(Context c) {
        int v = prefs(c).getInt("fondo_lanzador", 0);
        return v >= 0 && v <= 2 ? v : 0;
    }
    static String nombreFondo(Context c, boolean cuadrado) {
        String sufijo = cuadrado ? "cuadrado" : "panoramico";
        switch (fondoLanzador(c)) {
            case 1: return "fondo_clasico_" + sufijo;
            case 2: return "fondo_moderno_" + sufijo;
            default: return "fondo_" + sufijo;
        }
    }
    static boolean rendimientoSostenido(Context c) { return prefs(c).getBoolean("sostenido", false); }
}
