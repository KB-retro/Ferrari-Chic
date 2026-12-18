package es.kbretro.ferrari;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Si la partida anterior se cerró de golpe (sin pasar por el menú), el lanzador lo
 *  dice al abrirse y deja compartir el registro del juego para mandarlo. */
final class Errores {
    private Errores() {}

    private static File marca(Context c) { return new File(Ajustes.carpeta(c), "jugando.txt"); }

    static void empezar(Context c) {
        try (FileOutputStream o = new FileOutputStream(marca(c))) {
            o.write(String.valueOf(System.currentTimeMillis()).getBytes());
        } catch (IOException ignored) {
        }
    }

    static void terminar(Context c) { marca(c).delete(); }

    static void avisar(Activity a) {
        File m = marca(a);
        if (!m.isFile()) return;
        long cuando = m.lastModified();
        m.delete();
        final File registro = ultimoRegistro(Ajustes.carpeta(a), cuando);
        AlertDialog.Builder d = new AlertDialog.Builder(a)
                .setTitle("El juego se cerró de golpe")
                .setMessage(registro != null
                        ? "Puedes compartir el registro (" + registro.getName() + ") para ver qué pasó."
                        : "No se encontró ningún registro del juego.")
                .setNegativeButton("Cerrar", null);
        if (registro != null) d.setPositiveButton("Compartir registro", (x, y) -> compartir(a, registro));
        d.show();
    }

    private static File ultimoRegistro(File carpeta, long desde) {
        File[] mejor = { null };
        buscar(carpeta, desde - 60_000, mejor, 0);
        return mejor[0];
    }

    private static void buscar(File f, long desde, File[] mejor, int nivel) {
        File[] hijos = f.listFiles();
        if (hijos == null || nivel > 4) return;
        for (File h : hijos) {
            if (h.isDirectory()) {
                if (!h.getName().equals("assets")) buscar(h, desde, mejor, nivel + 1);
            } else if (h.getName().endsWith(".log") && h.lastModified() >= desde
                    && (mejor[0] == null || h.lastModified() > mejor[0].lastModified())) {
                mejor[0] = h;
            }
        }
    }

    private static void compartir(Activity a, File registro) {
        try {
            File copia = new File(a.getCacheDir(), "registros");
            copia.mkdirs();
            File destino = new File(copia, registro.getName());
            java.nio.file.Files.copy(registro.toPath(), destino.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            Uri uri = Uri.parse("content://" + a.getPackageName() + ".registros/" + Uri.encode(destino.getName()));
            a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartir registro"));
        } catch (IOException | RuntimeException e) {
            android.widget.Toast.makeText(a, "No se pudo compartir: " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
