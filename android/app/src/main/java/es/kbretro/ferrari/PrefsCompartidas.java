package es.kbretro.ferrari;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Ajustes de la app compartidos por los dos procesos (el lanzador y «:juego»).
 *  SharedPreferences guarda una copia en memoria por proceso y MODE_MULTI_PROCESS está
 *  obsoleto (un proceso puede leer valores viejos o pisar los del otro). Aquí cada
 *  lectura comprueba si el archivo ha cambiado, y cada escritura relee, cambia y
 *  reescribe el archivo entero bajo un cerrojo de archivo, de forma atómica. */
final class PrefsCompartidas implements SharedPreferences {
    private static PrefsCompartidas unica;
    /** Un FileLock es de todo el proceso: dentro de él, un hilo cada vez. */
    private static final Object PROCESO = new Object();

    private final File archivo, cerrojo;
    private Map<String, Object> valores = new HashMap<>();
    private String sello = "";

    static synchronized PrefsCompartidas de(Context c) {
        if (unica == null) unica = new PrefsCompartidas(c.getApplicationContext());
        return unica;
    }

    private PrefsCompartidas(Context c) {
        archivo = new File(c.getFilesDir(), "ajustes.properties");
        cerrojo = new File(c.getFilesDir(), "ajustes.lock");
        if (!archivo.isFile()) migrar(c);
    }

    /** La primera vez: lo que hubiera en las SharedPreferences de antes. */
    @SuppressWarnings("deprecation")
    private void migrar(Context c) {
        Map<String, ?> antes = c.getSharedPreferences("ferrari", Context.MODE_MULTI_PROCESS).getAll();
        synchronized (PROCESO) {
            try (Cerrojo ignored = new Cerrojo()) {
                if (archivo.isFile()) return;  // (el otro proceso ya lo hizo)
                Map<String, Object> m = new HashMap<>();
                for (Map.Entry<String, ?> e : antes.entrySet())
                    if (e.getValue() instanceof Boolean || e.getValue() instanceof Integer || e.getValue() instanceof Long
                            || e.getValue() instanceof Float || e.getValue() instanceof String) m.put(e.getKey(), e.getValue());
                escribir(m);
            } catch (IOException e) {
                android.util.Log.w("Ferrari", "ajustes: migración", e);
            }
        }
    }

    /** Cambia con cada escritura (que crea un archivo nuevo y lo renombra encima). */
    private String selloArchivo() {
        try {
            android.system.StructStat st = android.system.Os.stat(archivo.getPath());
            return st.st_ino + ":" + st.st_mtim.tv_sec + "." + st.st_mtim.tv_nsec + ":" + st.st_size;
        } catch (android.system.ErrnoException e) {
            return "";
        }
    }

    // ------------------------------------------------------------------ lectura
    private synchronized Map<String, Object> actuales() {
        String s = selloArchivo();
        if (s.isEmpty() || !s.equals(sello)) {
            valores = leer();
            sello = s;
        }
        return valores;
    }

    private Map<String, Object> leer() {
        Map<String, Object> m = new HashMap<>();
        if (!archivo.isFile()) return m;
        Properties p = new Properties();
        try (FileInputStream in = new FileInputStream(archivo)) {
            p.load(in);
        } catch (IOException e) {
            android.util.Log.w("Ferrari", "ajustes: lectura", e);
            return m;
        }
        for (String k : p.stringPropertyNames()) {
            String v = p.getProperty(k);
            if (v == null || v.length() < 2 || v.charAt(1) != ':') continue;
            String d = v.substring(2);
            try {
                switch (v.charAt(0)) {
                    case 'b': m.put(k, Boolean.parseBoolean(d)); break;
                    case 'i': m.put(k, Integer.parseInt(d)); break;
                    case 'l': m.put(k, Long.parseLong(d)); break;
                    case 'f': m.put(k, Float.parseFloat(d)); break;
                    case 's': m.put(k, d); break;
                    default: break;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return m;
    }

    private void escribir(Map<String, Object> m) throws IOException {
        Properties p = new Properties();
        for (Map.Entry<String, Object> e : m.entrySet()) {
            Object v = e.getValue();
            char t = v instanceof Boolean ? 'b' : v instanceof Integer ? 'i' : v instanceof Long ? 'l'
                    : v instanceof Float ? 'f' : 's';
            p.setProperty(e.getKey(), t + ":" + v);
        }
        File tmp = new File(archivo.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            p.store(out, "Ferrari-Chic");
            out.getFD().sync();
        }
        if (!tmp.renameTo(archivo)) throw new IOException("no se pudo guardar " + archivo);
    }

    /** Cerrojo de archivo entre procesos (y un monitor dentro del proceso). */
    private final class Cerrojo implements AutoCloseable {
        private final RandomAccessFile raf;
        private final FileLock lock;

        Cerrojo() throws IOException {
            raf = new RandomAccessFile(cerrojo, "rw");
            FileChannel ch = raf.getChannel();
            FileLock l;
            try {
                l = ch.lock();
            } catch (IOException | RuntimeException e) {
                raf.close();
                throw e;
            }
            lock = l;
        }

        @Override public void close() throws IOException {
            try { lock.release(); } finally { raf.close(); }
        }
    }

    @Override public Map<String, ?> getAll() { return Collections.unmodifiableMap(new HashMap<>(actuales())); }

    @Override public String getString(String k, String def) {
        Object v = actuales().get(k);
        return v instanceof String ? (String) v : def;
    }

    @Override public Set<String> getStringSet(String k, Set<String> def) { return def; }

    @Override public int getInt(String k, int def) {
        Object v = actuales().get(k);
        return v instanceof Integer ? (Integer) v : def;
    }

    @Override public long getLong(String k, long def) {
        Object v = actuales().get(k);
        return v instanceof Long ? (Long) v : v instanceof Integer ? (Integer) v : def;
    }

    @Override public float getFloat(String k, float def) {
        Object v = actuales().get(k);
        return v instanceof Float ? (Float) v : def;
    }

    @Override public boolean getBoolean(String k, boolean def) {
        Object v = actuales().get(k);
        return v instanceof Boolean ? (Boolean) v : def;
    }

    @Override public boolean contains(String k) { return actuales().containsKey(k); }

    @Override public Editor edit() { return new Editor(); }

    // Nadie las usa: los cambios de otro proceso se ven al leer.
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }

    // ------------------------------------------------------------------ escritura
    final class Editor implements SharedPreferences.Editor {
        private final Map<String, Object> cambios = new HashMap<>();
        private final Set<String> quitar = new HashSet<>();
        private boolean vaciar;

        @Override public Editor putString(String k, String v) { if (v == null) return remove(k); cambios.put(k, v); return this; }
        @Override public Editor putStringSet(String k, Set<String> v) { return this; }
        @Override public Editor putInt(String k, int v) { cambios.put(k, v); return this; }
        @Override public Editor putLong(String k, long v) { cambios.put(k, v); return this; }
        @Override public Editor putFloat(String k, float v) { cambios.put(k, v); return this; }
        @Override public Editor putBoolean(String k, boolean v) { cambios.put(k, v); return this; }
        @Override public Editor remove(String k) { cambios.remove(k); quitar.add(k); return this; }
        @Override public Editor clear() { vaciar = true; return this; }

        @Override public boolean commit() {
            synchronized (PROCESO) {
                try (Cerrojo ignored = new Cerrojo()) {
                    Map<String, Object> m = vaciar ? new HashMap<>() : leer();
                    for (String k : quitar) m.remove(k);
                    m.putAll(cambios);
                    escribir(m);
                    synchronized (PrefsCompartidas.this) {
                        valores = m;
                        sello = selloArchivo();
                    }
                    return true;
                } catch (IOException e) {
                    android.util.Log.w("Ferrari", "ajustes: escritura", e);
                    return false;
                }
            }
        }

        /** Como commit(): el archivo es pequeño y así el otro proceso lo ve al momento. */
        @Override public void apply() { commit(); }
    }
}
