package es.kbretro.ferrari;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Si la partida anterior se cerró de golpe (sin pasar por el menú), el lanzador lo dice
 *  al abrirse, enseña las líneas clave del fallo y deja compartir un informe completo:
 *  el logcat de la app (sus propios mensajes, incluido «Fatal signal» o la excepción de
 *  Java), los registros del juego y el fallo de Java si lo hubo. */
final class Errores {
    private Errores() {}

    private static File marca(Context c) { return new File(Ajustes.carpeta(c), "jugando.txt"); }
    private static File fallaJava(Context c) { return new File(new File(Ajustes.carpeta(c), "logs"), "java_fallo.log"); }

    static void empezar(Context c) {
        try (FileOutputStream o = new FileOutputStream(marca(c))) {
            o.write(String.valueOf(System.currentTimeMillis()).getBytes());
        } catch (IOException ignored) {
        }
    }

    static void terminar(Context c) { marca(c).delete(); }

    /** Fallos de Java del proceso del juego, a logs/java_fallo.log antes de morir. */
    static void vigilar(final Context c) {
        final Thread.UncaughtExceptionHandler anterior = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((hilo, e) -> {
            try {
                File f = fallaJava(c);
                f.getParentFile().mkdirs();
                StringWriter s = new StringWriter();
                e.printStackTrace(new PrintWriter(s));
                Files.write(f.toPath(), ("Hilo " + hilo.getName() + "\n" + s).getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) {
            }
            if (anterior != null) anterior.uncaughtException(hilo, e);
        });
    }

    static void anotar(Context c, String texto) {
        try {
            File f = fallaJava(c);
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), texto.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {
        }
    }

    private static boolean cierreLimpio(Context c, long cuando) {
        try {
            File dir = new File(Ajustes.carpeta(c), "logs");
            File[] lista = dir.listFiles((d, n) -> n.startsWith("outrun_") && n.endsWith(".log"));
            if (lista == null || lista.length == 0) return false;
            File ultimo = null;
            for (File f : lista) {
                if (ultimo == null || f.lastModified() > ultimo.lastModified()) ultimo = f;
            }
            if (ultimo == null || ultimo.lastModified() + 5000L < cuando) return false;
            long len = ultimo.length();
            try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(ultimo, "r")) {
                long inicio = Math.max(0L, len - 8192L);
                raf.seek(inicio);
                byte[] buf = new byte[(int) (len - inicio)];
                raf.readFully(buf);
                String cola = new String(buf, java.nio.charset.StandardCharsets.UTF_8);
                return cola.contains("Title terminated")
                    || cola.contains("Window closing, shutting down")
                    || cola.contains("Exit Game: confirmed");
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void avisar(Activity a) {
        File m = marca(a);
        if (!m.isFile()) return;
        long cuando = m.lastModified();
        m.delete();
        if (cierreLimpio(a, cuando)) return;
        final File informe = new File(new File(a.getCacheDir(), "registros"), "OutRun-informe-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".txt");
        String resumen;
        try {
            resumen = montarInforme(a, informe, cuando);
        } catch (IOException e) {
            resumen = "No se pudo montar el informe: " + e.getMessage();
        }
        final Drivers.Info driver = Drivers.actual(a);
        if (driver != null) {
            resumen = "Con el driver de GPU " + driver.titulo() + " cargado: si el juego se cierra con él, "
                    + "quítalo (botón «Quitar driver» o Cargar drivers).\n\n" + resumen;
        }
        TextView t = Estilo.texto(a, "La última partida se cerró de golpe.\n\n" + resumen, 13, Estilo.TEXTO, false);
        t.setTextIsSelectable(true);
        int p = Estilo.dp(a, 18);
        t.setPadding(p, p / 2, p, 0);
        ScrollView sv = new ScrollView(a);
        sv.addView(t);
        AlertDialog.Builder aviso = new AlertDialog.Builder(a)
                .setTitle("El juego se cerró")
                .setView(sv)
                .setPositiveButton("Compartir informe", (x, y) -> compartir(a, informe))
                .setNegativeButton("Cerrar", null);
        if (driver != null) {
            aviso.setNeutralButton("Quitar driver", (x, y) -> {
                Drivers.eliminar(a);
                android.widget.Toast.makeText(a, "Driver quitado: el juego usará el del sistema",
                        android.widget.Toast.LENGTH_LONG).show();
            });
        }
        aviso.show();
    }

    /** Desde Opciones: el registro de la última partida (se cerrara bien o no), para
     *  compartirlo y ver qué pasó (p. ej. un fallo de imagen). Las IP van tapadas. */
    static void compartirUltimaPartida(final Activity a) {
        final File informe = new File(new File(a.getCacheDir(), "registros"), "OutRun-registro-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".txt");
        android.widget.Toast.makeText(a, "Preparando el registro…", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                montarInforme(a, informe, 0, true);
                a.runOnUiThread(() -> compartir(a, informe));
            } catch (IOException | RuntimeException e) {
                a.runOnUiThread(() -> android.widget.Toast.makeText(a, "No se pudo preparar el registro: " + e.getMessage(),
                        android.widget.Toast.LENGTH_LONG).show());
            }
        }, "registro").start();
    }

    private static final java.util.regex.Pattern IP = java.util.regex.Pattern.compile(
            "\\b(?:(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1?\\d?\\d)\\b");

    private static String sinIp(String l) { return IP.matcher(l).replaceAll("x.x.x.x"); }

    private static String montarInforme(Context c, File informe, long desde) throws IOException {
        return montarInforme(c, informe, desde, false);
    }

    /** Escribe el informe completo y devuelve las líneas clave para enseñarlas. `completo`:
     *  los registros del juego enteros (hasta 20000 líneas cada uno) y las IP tapadas. */
    private static String montarInforme(Context c, File informe, long desde, boolean completo) throws IOException {
        informe.getParentFile().mkdirs();
        List<String> logcat = new ArrayList<>();
        try {
            Process proc = Runtime.getRuntime().exec(new String[] { "logcat", "-d", "-v", "threadtime", "-t", "6000" });
            try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String l;
                while ((l = r.readLine()) != null) logcat.add(l);
            }
        } catch (IOException e) {
            logcat.add("(logcat no disponible: " + e.getMessage() + ")");
        }
        StringBuilder clave = new StringBuilder();
        int n = 0;
        for (String l : logcat) {
            if (n >= 14) break;
            if (l.contains("FATAL EXCEPTION") || l.contains("UnsatisfiedLinkError") || l.contains("Fatal signal")
                    || l.contains("Abort message") || l.contains(" F libc") || l.contains("dlopen failed")
                    || l.contains("cannot locate symbol") || l.contains("library \"") || l.contains("Exception:")
                    || l.contains(" E SDL") || l.contains(" F DEBUG") || l.contains("Caused by")) {
                clave.append(l.length() > 220 ? l.substring(0, 220) : l).append('\n');
                n++;
            }
        }
        File java = fallaJava(c);
        String fJava = java.isFile() && java.lastModified() >= desde - 60_000
                ? new String(Files.readAllBytes(java.toPath()), StandardCharsets.UTF_8) : null;
        try (Writer w = new OutputStreamWriter(new FileOutputStream(informe), StandardCharsets.UTF_8)) {
            w.write("OutRun Online Arcade - Android (Ferrari-Chic)\n");
            try {
                w.write("Versión " + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName + "\n");
            } catch (Exception ignored) {
            }
            w.write("Móvil: " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + ", Android "
                    + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + "), "
                    + (android.os.Build.VERSION.SDK_INT >= 31 ? android.os.Build.SOC_MODEL : android.os.Build.HARDWARE) + "\n");
            Drivers.Info driver = Drivers.actual(c);
            w.write("Driver de GPU: " + (driver == null ? "el del sistema" : driver.titulo() + " (Cargar drivers)") + "\n\n");
            if (fJava != null) w.write("==== Fallo de Java ====\n" + fJava + "\n\n");
            final int max = completo ? 20000 : 400;
            for (File f : registros(Ajustes.carpeta(c), desde)) {
                w.write("==== " + f.getName() + (completo ? "" : " (últimas líneas)") + " ====\n");
                List<String> lineas = leerLineas(f);
                for (String l : lineas.subList(Math.max(0, lineas.size() - max), lineas.size()))
                    w.write((completo ? sinIp(l) : l) + "\n");
                w.write("\n");
            }
            w.write("==== logcat ====\n");
            for (String l : logcat) w.write((completo ? sinIp(l) : l) + "\n");
        }
        if (fJava != null) {
            String primera = fJava.split("\n", 3).length > 1 ? fJava.split("\n", 3)[1] : fJava;
            clave.insert(0, primera + "\n");
        }
        return clave.length() > 0 ? clave.toString().trim() : "No hay líneas de error en el registro; comparte el informe.";
    }

    /** Las líneas de un registro, aunque traiga bytes que no son UTF-8 válido. */
    private static List<String> leerLineas(File f) throws IOException {
        java.nio.charset.CharsetDecoder d = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPLACE)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPLACE);
        List<String> lineas = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(f), d))) {
            String l;
            while ((l = r.readLine()) != null) lineas.add(l);
        }
        return lineas;
    }

    private static List<File> registros(File carpeta, long desde) {
        List<File> salida = new ArrayList<>();
        buscar(carpeta, desde - 60_000, salida, 0);
        salida.sort((x, y) -> Long.compare(y.lastModified(), x.lastModified()));
        return salida.size() > 3 ? salida.subList(0, 3) : salida;
    }

    private static void buscar(File f, long desde, List<File> salida, int nivel) {
        File[] hijos = f.listFiles();
        if (hijos == null || nivel > 4) return;
        for (File h : hijos) {
            if (h.isDirectory()) {
                if (!h.getName().equals("assets") && !h.getName().equals("cache")) buscar(h, desde, salida, nivel + 1);
            } else if ((h.getName().endsWith(".log") || h.getName().endsWith(".txt")) && h.lastModified() >= desde
                    && !h.getName().equals("importado.txt") && !h.getName().equals("jugando.txt")) {
                salida.add(h);
            }
        }
    }

    private static void compartir(Activity a, File informe) {
        try {
            Uri uri = Uri.parse("content://" + a.getPackageName() + ".registros/" + Uri.encode(informe.getName()));
            Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            i.setClipData(android.content.ClipData.newRawUri("informe", uri));
            a.startActivity(Intent.createChooser(i, "Compartir informe"));
        } catch (RuntimeException e) {
            android.widget.Toast.makeText(a, "No se pudo compartir: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
