package es.kbretro.ferrari;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.OpenableColumns;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Driver de GPU personalizado (sección «Cargar drivers»): un driver de Vulkan para las GPU Adreno de
 *  Snapdragon (Turnip de Mesa, o uno de Qualcomm más nuevo que el del móvil) en el formato de
 *  libadrenotools: un .zip con meta.json y la biblioteca (a veces con otras que necesita), o la .so
 *  sola. Va al almacenamiento interno (files/driver_gpu/: libadrenotools no carga uno de la memoria
 *  compartida) y el juego abre Vulkan con él, para su presentador y para Plume
 *  (native/ferrari_android.cpp). Uno cargado a la vez; sin él, el driver del sistema. */
final class Drivers {
    private Drivers() {}

    /** Un driver de Qualcomm con sus bibliotecas ronda los 60-100 MB; Turnip, unos 15. */
    private static final long MAXIMO = 300L << 20;

    /** El driver cargado, según su meta.json. */
    static final class Info {
        final String nombre, version, autor, descripcion, biblioteca;

        Info(String nombre, String version, String autor, String descripcion, String biblioteca) {
            this.nombre = nombre;
            this.version = version;
            this.autor = autor;
            this.descripcion = descripcion;
            this.biblioteca = biblioteca;
        }

        /** Nombre y versión, para enseñarlo y para el registro del juego. */
        String titulo() { return version.isEmpty() || nombre.contains(version) ? nombre : nombre + " " + version; }
    }

    static File carpeta(Context c) { return new File(c.getFilesDir(), "driver_gpu"); }

    private static File temporal(Context c) { return new File(c.getFilesDir(), "driver_gpu.nuevo"); }

    /** El driver cargado, o null si se usa el del sistema. */
    static Info actual(Context c) {
        File dir = carpeta(c);
        File meta = new File(dir, "meta.json");
        if (!meta.isFile()) return null;
        try {
            JSONObject j = new JSONObject(new String(Files.readAllBytes(meta.toPath()), StandardCharsets.UTF_8));
            String lib = j.optString("libraryName", "");
            if (!nombreValido(lib) || !new File(dir, lib).isFile()) return null;
            return new Info(j.optString("name", lib).trim(), j.optString("driverVersion", "").trim(),
                    j.optString("author", "").trim(), j.optString("description", "").trim(), lib);
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    /** ¿Snapdragon (GPU Adreno)? Los drivers de libadrenotools son solo para esas GPU. */
    static boolean esAdreno() {
        if (Build.VERSION.SDK_INT >= 31) {
            String f = Build.SOC_MANUFACTURER;
            if (f != null && !f.isEmpty() && !Build.UNKNOWN.equals(f)) {
                return f.equalsIgnoreCase("QTI") || f.toLowerCase(Locale.ROOT).contains("qualcomm");
            }
        }
        return (Build.HARDWARE + " " + Build.BOARD).toLowerCase(Locale.ROOT).contains("qcom");
    }

    /** El chip, para enseñarlo (p. ej. SM8750 en un Snapdragon 8 Elite). */
    static String chip() {
        if (Build.VERSION.SDK_INT >= 31 && Build.SOC_MODEL != null && !Build.UNKNOWN.equals(Build.SOC_MODEL)) {
            return Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL;
        }
        return Build.HARDWARE;
    }

    /** Antes de cargar las bibliotecas del juego (JuegoActivity, su proceso): el driver que debe usar. */
    static void ponerEntorno(Context c) throws android.system.ErrnoException {
        Info i = actual(c);
        if (i == null) {
            for (String v : new String[] { "FERRARI_DRIVER_DIR", "FERRARI_DRIVER_LIB", "FERRARI_DRIVER_NOMBRE", "FERRARI_HOOK_DIR" }) {
                android.system.Os.unsetenv(v);
            }
            return;
        }
        android.system.Os.setenv("FERRARI_DRIVER_DIR", carpeta(c).getAbsolutePath() + "/", true);
        android.system.Os.setenv("FERRARI_DRIVER_LIB", i.biblioteca, true);
        android.system.Os.setenv("FERRARI_DRIVER_NOMBRE", i.titulo(), true);
        android.system.Os.setenv("FERRARI_HOOK_DIR", c.getApplicationInfo().nativeLibraryDir, true);
    }

    static void eliminar(Context c) {
        LanzadorActivity.borrar(carpeta(c));
        LanzadorActivity.borrar(temporal(c));
    }

    /** Instala el driver de `uri` (.zip o .so) en lugar del que hubiera. Primero se saca entero a una
     *  carpeta aparte y se comprueba; solo entonces sustituye al anterior. Devuelve el nuevo. */
    static Info instalar(Context c, Uri uri) throws IOException {
        File nuevo = temporal(c);
        LanzadorActivity.borrar(nuevo);
        if (!nuevo.mkdirs()) throw new IOException("no se pudo crear " + nuevo.getName());
        String nombreArchivo = nombreDe(c, uri);
        try {
            try (InputStream crudo = c.getContentResolver().openInputStream(uri)) {
                if (crudo == null) throw new IOException("no se pudo abrir el archivo");
                BufferedInputStream in = new BufferedInputStream(crudo, 1 << 16);
                in.mark(4);
                byte[] cab = new byte[4];
                int n = 0, r;
                while (n < 4 && (r = in.read(cab, n, 4 - n)) > 0) n += r;
                in.reset();
                if (n == 4 && cab[0] == 'P' && cab[1] == 'K' && cab[2] == 3 && cab[3] == 4) {
                    sacarZip(in, nuevo);
                } else if (n == 4 && cab[0] == 0x7F && cab[1] == 'E' && cab[2] == 'L' && cab[3] == 'F') {
                    String so = nombreArchivo.toLowerCase(Locale.ROOT).endsWith(".so") ? nombreArchivo : "vulkan.custom.so";
                    if (!nombreValido(so)) so = "vulkan.custom.so";
                    copiar(in, new File(nuevo, so), MAXIMO);
                } else {
                    throw new IOException("no es un .zip ni una biblioteca .so");
                }
            }
            File meta = new File(nuevo, "meta.json");
            String lib;
            if (meta.isFile()) {
                JSONObject j;
                try {
                    j = new JSONObject(new String(Files.readAllBytes(meta.toPath()), StandardCharsets.UTF_8));
                } catch (JSONException e) {
                    throw new IOException("su meta.json está mal: " + e.getMessage());
                }
                lib = j.optString("libraryName", "");
                if (!nombreValido(lib) || !new File(nuevo, lib).isFile()) {
                    throw new IOException("su meta.json nombra una biblioteca que no trae (" + lib + ")");
                }
                int minApi = j.optInt("minApi", 0);
                if (minApi > Build.VERSION.SDK_INT) {
                    throw new IOException("pide Android con API " + minApi + " o más nuevo (este es " + Build.VERSION.SDK_INT + ")");
                }
            } else {
                // Sin meta.json: la única .so que traiga es el driver.
                File[] sos = nuevo.listFiles((d, nombre) -> nombre.toLowerCase(Locale.ROOT).endsWith(".so"));
                if (sos == null || sos.length == 0) throw new IOException("no trae ningún driver (.so)");
                if (sos.length > 1) throw new IOException("trae varias .so y ningún meta.json que diga cuál es el driver");
                lib = sos[0].getName();
                String nombre = nombreArchivo.replaceAll("(?i)\\.(zip|adpkg|so)$", "");
                JSONObject j = new JSONObject();
                try {
                    j.put("schemaVersion", 1);
                    j.put("name", nombre.isEmpty() ? lib : nombre);
                    j.put("libraryName", lib);
                } catch (JSONException e) {
                    throw new IOException(e.getMessage());
                }
                Files.write(meta.toPath(), j.toString().getBytes(StandardCharsets.UTF_8));
            }
            comprobarArm64(new File(nuevo, lib));
            // Solo lectura: código que se carga (Android lo pide desde la API 34 para lo que carga Java).
            File[] todos = nuevo.listFiles();
            if (todos != null) for (File f : todos) f.setReadOnly();
            LanzadorActivity.borrar(carpeta(c));
            if (!nuevo.renameTo(carpeta(c))) throw new IOException("no se pudo colocar el driver");
        } finally {
            LanzadorActivity.borrar(nuevo);
        }
        Info i = actual(c);
        if (i == null) throw new IOException("no quedó bien instalado");
        return i;
    }

    /** Todos los archivos del .zip a `dir`, sin sus carpetas (los paquetes de drivers los traen sueltos). */
    private static void sacarZip(InputStream in, File dir) throws IOException {
        long total = 0;
        int archivos = 0;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                String n = e.getName().replace('\\', '/');
                if (e.isDirectory() || n.startsWith("__MACOSX/")) continue;
                String base = n.substring(n.lastIndexOf('/') + 1);
                if (!nombreValido(base) || base.startsWith(".")) continue;
                File destino = new File(dir, base);
                if (destino.exists()) throw new IOException("trae dos archivos llamados " + base);
                total += copiar(zip, destino, MAXIMO - total);
                archivos++;
            }
        }
        if (archivos == 0) throw new IOException("el .zip está vacío");
    }

    /** Copia como mucho `max` bytes; más, y el archivo no es un driver. */
    private static long copiar(InputStream in, File destino, long max) throws IOException {
        long n = 0;
        try (OutputStream o = new FileOutputStream(destino)) {
            byte[] b = new byte[1 << 16];
            int r;
            while ((r = in.read(b)) > 0) {
                n += r;
                if (n > max) throw new IOException("es demasiado grande para ser un driver");
                o.write(b, 0, r);
            }
        }
        return n;
    }

    /** Una biblioteca ELF de 64 bits para ARM (arm64-v8a), como el juego. */
    private static void comprobarArm64(File f) throws IOException {
        byte[] h = new byte[20];
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            r.readFully(h);
        } catch (IOException e) {
            throw new IOException("el archivo " + f.getName() + " no es una biblioteca (.so)");
        }
        boolean elf = h[0] == 0x7F && h[1] == 'E' && h[2] == 'L' && h[3] == 'F';
        int maquina = (h[18] & 0xFF) | ((h[19] & 0xFF) << 8);
        if (!elf) throw new IOException("el archivo " + f.getName() + " no es una biblioteca (.so)");
        if (h[4] != 2 || maquina != 183) throw new IOException("la biblioteca " + f.getName() + " no es para arm64 (64 bits)");
    }

    /** Un nombre de archivo suelto, sin rutas. */
    private static boolean nombreValido(String n) {
        return n != null && !n.isEmpty() && n.length() <= 128 && !n.contains("/") && !n.contains("\\")
                && !n.equals(".") && !n.equals("..") && n.indexOf('\0') < 0;
    }

    private static String nombreDe(Context c, Uri uri) {
        try (Cursor k = c.getContentResolver().query(uri, new String[] { OpenableColumns.DISPLAY_NAME }, null, null, null)) {
            if (k != null && k.moveToFirst() && !k.isNull(0)) return k.getString(0);
        } catch (RuntimeException ignored) {
        }
        String s = uri.getLastPathSegment();
        return s == null ? "" : s.substring(s.lastIndexOf('/') + 1);
    }
}
