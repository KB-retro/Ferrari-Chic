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

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("ferrari", Context.MODE_MULTI_PROCESS);
    }

    /** Carpeta de la app (Android/data/es.kbretro.ferrari/files): juego, partidas, registros. */
    static File carpeta(Context c) {
        File d = c.getExternalFilesDir(null);
        return d != null ? d : c.getFilesDir();
    }

    static File juego(Context c) { return new File(carpeta(c), "assets"); }

    static boolean juegoImportado(Context c) {
        return new File(juego(c), "default.xex").isFile() && new File(carpeta(c), "importado.txt").isFile();
    }

    static File toml(Context c) { return new File(carpeta(c), "outrun.toml"); }

    /** Crea outrun.toml desde la plantilla del port de PC y fija lo que Android necesita. */
    static void prepararToml(Context c) throws IOException {
        File f = toml(c);
        if (!f.isFile()) {
            try (InputStream in = c.getAssets().open("outrun.toml")) {
                Files.copy(in, f.toPath());
            }
            // Valores iniciales pensados para GPU móvil (Mali/Adreno).
            poner(c, "gpu_native_msaa", "1");
            poner(c, "gpu_native_texture_filtering", "0");
            poner(c, "occlusion_query_enable", "false");
        }
        // Renderizador: usar siempre Plume (el nativo del port de PC) cuando el APK lo trae.
        boolean plume = hayPlume(c);
        if (plume) copiarNativo(c);
        poner(c, "gpu_native", plume ? "true" : "false");
        poner(c, "gpu", "\"vulkan\"");
        poner(c, "fullscreen", "true");
        poner(c, "license_mask", "1");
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
        long version;
        try {
            version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).getLongVersionCode();
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            version = -1;
        }
        File marca = new File(carpeta(c), "nativo.version");
        if (marca.isFile() && new String(Files.readAllBytes(marca.toPath()), StandardCharsets.UTF_8).trim()
                .equals(String.valueOf(version))) return;
        copiarAsset(c, "nativo/native_pipelines.bin", new File(carpeta(c), "native_pipelines.bin"));
        String[] hud = c.getAssets().list("nativo/hud");
        if (hud != null) for (String h : hud) copiarAsset(c, "nativo/hud/" + h, new File(new File(carpeta(c), "hud"), h));
        // Una versión nueva puede traer shaders traducidos de otra forma: la caché se rehace sola
        // (va por versión de traducción), así que no se borra.
        Files.write(marca.toPath(), String.valueOf(version).getBytes(StandardCharsets.UTF_8));
    }

    private static void copiarAsset(Context c, String asset, File destino) throws IOException {
        destino.getParentFile().mkdirs();
        try (InputStream in = c.getAssets().open(asset)) {
            Files.copy(in, destino.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static String leer(Context c, String clave, String porDefecto) {
        try {
            for (String l : Files.readAllLines(toml(c).toPath(), StandardCharsets.UTF_8)) {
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
        return porDefecto;
    }

    /** valor tal cual va en TOML: true, 2, "texto". */
    static void poner(Context c, String clave, String valor) {
        File f = toml(c);
        try {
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
            if (!hecho) lineas.add(clave + " = " + valor);
            File tmp = new File(f.getPath() + ".tmp");
            Files.write(tmp.toPath(), lineas, StandardCharsets.UTF_8);
            if (!tmp.renameTo(f)) throw new IOException("rename");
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
    static boolean rendimientoSostenido(Context c) { return prefs(c).getBoolean("sostenido", false); }
}
