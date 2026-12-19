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

    static void avisar(Activity a) {
        File m = marca(a);
        if (!m.isFile()) return;
        long cuando = m.lastModified();
        m.delete();
        final File informe = new File(new File(a.getCacheDir(), "registros"), "OutRun-informe-"
                + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date()) + ".txt");
        String resumen;
        try {
            resumen = montarInforme(a, informe, cuando);
        } catch (IOException e) {
            resumen = "No se pudo montar el informe: " + e.getMessage();
        }
        TextView t = Estilo.texto(a, "La última partida se cerró de golpe.\n\n" + resumen, 13, Estilo.TEXTO, false);
        t.setTextIsSelectable(true);
        int p = Estilo.dp(a, 18);
        t.setPadding(p, p / 2, p, 0);
        ScrollView sv = new ScrollView(a);
        sv.addView(t);
        new AlertDialog.Builder(a)
                .setTitle("El juego se cerró")
                .setView(sv)
                .setPositiveButton("Compartir informe", (x, y) -> compartir(a, informe))
                .setNegativeButton("Cerrar", null)
                .show();
    }

    /** Escribe el informe completo y devuelve las líneas clave para enseñarlas. */
    private static String montarInforme(Context c, File informe, long desde) throws IOException {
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
                    + (android.os.Build.VERSION.SDK_INT >= 31 ? android.os.Build.SOC_MODEL : android.os.Build.HARDWARE) + "\n\n");
            if (fJava != null) w.write("==== Fallo de Java ====\n" + fJava + "\n\n");
            for (File f : registros(Ajustes.carpeta(c), desde)) {
                w.write("==== " + f.getName() + " (últimas líneas) ====\n");
                List<String> lineas = Files.readAllLines(f.toPath(), StandardCharsets.UTF_8);
                for (String l : lineas.subList(Math.max(0, lineas.size() - 400), lineas.size())) w.write(l + "\n");
                w.write("\n");
            }
            w.write("==== logcat ====\n");
            for (String l : logcat) w.write(l + "\n");
        }
        if (fJava != null) {
            String primera = fJava.split("\n", 3).length > 1 ? fJava.split("\n", 3)[1] : fJava;
            clave.insert(0, primera + "\n");
        }
        return clave.length() > 0 ? clave.toString().trim() : "No hay líneas de error en el registro; comparte el informe.";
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
