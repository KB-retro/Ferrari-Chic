package es.kbretro.ferrari;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Pantalla de inicio: la ilustración, la BSO y los cinco botones (Jugar, Opciones,
 *  Calidad gráfica, Backup y Salir). Todo se maneja también con el mando. */
public final class LanzadorActivity extends Activity {
    private static final int ELEGIR_PAQUETE = 1;
    private static final String[] ICONOS = { "icono_jugar", "icono_logros", "icono_opciones", "icono_graficos", "icono_backup", "icono_salir" };
    private static final String[] NOMBRES = { "Jugar", "Logros", "Opciones", "Calidad gráfica", "Backup de partidas", "Salir" };

    private MediaPlayer bso;
    private TextView estado;
    private final ImageButton[] botones = new ImageButton[ICONOS.length];
    private static int ultimo;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b == null) Ajustes.limpiarTrucos(this);
        FrameLayout raiz = new FrameLayout(this);
        raiz.setBackgroundColor(Estilo.FONDO);

        ImageView fondo = new ImageView(this);
        fondo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        android.graphics.Rect r = getWindowManager().getMaximumWindowMetrics().getBounds();
        float proporcion = (float) Math.max(r.width(), r.height()) / Math.max(1, Math.min(r.width(), r.height()));
        fondo.setImageResource(recurso(proporcion < 1.5f ? "fondo_cuadrado" : "fondo_panoramico"));
        raiz.addView(fondo, new FrameLayout.LayoutParams(-1, -1));

        // Degradado abajo para que los botones se lean sobre la carretera.
        View sombra = new View(this);
        sombra.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] { Color.argb(220, 8, 6, 20), Color.argb(0, 8, 6, 20) }));
        raiz.addView(sombra, new FrameLayout.LayoutParams(-1, Math.round(r.height() * 0.42f), Gravity.BOTTOM));

        LinearLayout fila = new LinearLayout(this);
        fila.setOrientation(LinearLayout.HORIZONTAL);
        fila.setGravity(Gravity.CENTER);
        fila.setClipChildren(false);
        fila.setClipToPadding(false);
        fila.setPadding(0, Estilo.dp(this, 12), 0, Estilo.dp(this, 10));
        int lado = Math.min(Estilo.dp(this, 96), Math.round(Math.min(r.width(), r.height()) * 0.22f));
        for (int i = 0; i < ICONOS.length; i++) {
            final int n = i;
            ImageButton boton = new ImageButton(this);
            boton.setImageResource(recurso(ICONOS[i]));
            boton.setScaleType(ImageView.ScaleType.FIT_CENTER);
            boton.setBackground(null);
            boton.setPadding(0, 0, 0, 0);
            boton.setContentDescription(NOMBRES[i]);
            boton.setFocusable(true);
            boton.setDefaultFocusHighlightEnabled(false);
            boton.setOnFocusChangeListener((v, tiene) -> {
                v.animate().scaleX(tiene ? 1.18f : 1f).scaleY(tiene ? 1.18f : 1f).setDuration(120).start();
                v.setAlpha(tiene ? 1f : 0.85f);
                if (tiene) { ultimo = n; estado.setText(NOMBRES[n]); }
            });
            boton.setAlpha(0.85f);
            boton.setOnClickListener(v -> pulsar(n));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(lado, lado);
            lp.setMargins(Estilo.dp(this, 10), 0, Estilo.dp(this, 10), 0);
            fila.addView(boton, lp);
            botones[i] = boton;
        }
        LinearLayout abajo = new LinearLayout(this);
        abajo.setOrientation(LinearLayout.VERTICAL);
        abajo.setGravity(Gravity.CENTER_HORIZONTAL);
        abajo.setClipChildren(false);
        abajo.setClipToPadding(false);
        raiz.setClipChildren(false);
        raiz.setClipToPadding(false);
        estado = Estilo.texto(this, "", 18, Estilo.TEXTO, true);
        estado.setShadowLayer(8, 0, 0, Estilo.MAGENTA);
        estado.setGravity(Gravity.CENTER);
        abajo.addView(fila);
        abajo.addView(estado, new LinearLayout.LayoutParams(-2, -2));
        FrameLayout.LayoutParams lpAbajo = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        lpAbajo.bottomMargin = Estilo.dp(this, 14);
        raiz.addView(abajo, lpAbajo);

        setContentView(raiz);
        Estilo.pantallaCompleta(this);
        botones[ultimo].requestFocus();
        Errores.avisar(this);
        // El APK lleva el juego: se deja copiado nada más abrir la primera vez.
        if (!Ajustes.juegoImportado(this) && apkTraeJuego()) copiarJuegoDelApk(false);
        // «Reiniciar» desde el menú rápido: una sola vez (si Android recrea el lanzador más
        // tarde con este mismo intent, no vuelve a arrancar el juego solo).
        if (b == null && getIntent().getBooleanExtra("auto_jugar", false)) {
            getIntent().removeExtra("auto_jugar");
            jugar();
        }
    }

    private int recurso(String nombre) {
        return getResources().getIdentifier(nombre, "drawable", getPackageName());
    }

    private void pulsar(int n) {
        switch (n) {
            case 0: jugar(); break;
            case 1: startActivity(new Intent(this, LogrosActivity.class)); break;
            case 2: startActivity(new Intent(this, OpcionesActivity.class)); break;
            case 3: startActivity(new Intent(this, OpcionesActivity.class).putExtra(OpcionesActivity.SECCION, 1)); break;
            case 4: startActivity(new Intent(this, BackupActivity.class)); break;
            default: finishAndRemoveTask(); break;
        }
    }

    // ------------------------------------------------------------------ jugar / importar
    private boolean copiando;

    /** ¿Lleva este APK los datos del juego (assets/juego)? */
    private boolean apkTraeJuego() {
        try (InputStream in = getAssets().open("juego/juego-lista.txt")) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private void jugar() {
        if (!Ajustes.juegoImportado(this) && apkTraeJuego()) {
            copiarJuegoDelApk(true);
            return;
        }
        if (!Ajustes.juegoImportado(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("Falta el juego")
                    .setMessage("Elige tu paquete XBLA de OutRun Online Arcade: el archivo de unos 370 MB "
                            + "de la carpeta 58410968/000D0000, o un .zip que lo contenga. Se importa una sola vez "
                            + "a la carpeta de la app; después ya no hace falta.")
                    .setPositiveButton("Elegir paquete", (d, w) -> elegirPaquete())
                    .setNegativeButton("Cancelar", null)
                    .show();
            return;
        }
        if (!Ajustes.hayPlume(this)) {
            new AlertDialog.Builder(this)
                    .setTitle("APK incompleto")
                    .setMessage("Este APK no trae Plume, el renderizador del juego (libdxcompiler.so y assets/nativo). "
                            + "Instala uno de los APK de Actions.")
                    .setPositiveButton("Vale", null)
                    .show();
            return;
        }
        try {
            Ajustes.prepararToml(this);
        } catch (IOException e) {
            Toast.makeText(this, "No se pudo preparar outrun.toml: " + e.getMessage(), Toast.LENGTH_LONG).show();
            return;
        }
        pararMusica();
        startActivity(new Intent(this, JuegoActivity.class));
    }

    /** Primera vez: copia los datos del juego que lleva el APK a la carpeta de la app. */
    private void copiarJuegoDelApk(final boolean jugarAlTerminar) {
        if (copiando) return;
        copiando = true;
        LinearLayout caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setPadding(Estilo.dp(this, 24), Estilo.dp(this, 16), Estilo.dp(this, 24), Estilo.dp(this, 8));
        final TextView texto = Estilo.texto(this, "Preparando OutRun Online Arcade (solo la primera vez)…", 15, Estilo.TEXTO, false);
        final ProgressBar barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barra.setMax(1000);
        caja.addView(texto);
        caja.addView(barra, new LinearLayout.LayoutParams(-1, -2));
        final AlertDialog dialogo = new AlertDialog.Builder(this).setTitle("Instalando el juego")
                .setView(caja).setCancelable(false).show();
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String error = null;
            File destino = Ajustes.juego(this);
            File marca = new File(Ajustes.carpeta(this), "importado.txt");
            try {
                java.util.List<String> rutas = new java.util.ArrayList<>();
                java.util.List<Long> tamanos = new java.util.ArrayList<>();
                long total = 0;
                try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                        getAssets().open("juego/juego-lista.txt"), java.nio.charset.StandardCharsets.UTF_8))) {
                    String l;
                    while ((l = r.readLine()) != null) {
                        int t = l.indexOf('\t');
                        if (t <= 0) continue;
                        String ruta = l.substring(0, t);
                        if (ruta.contains("..")) throw new IOException("Lista del juego no válida");
                        rutas.add(ruta);
                        long n = Long.parseLong(l.substring(t + 1).trim());
                        tamanos.add(n);
                        total += n;
                    }
                }
                long libre = Ajustes.carpeta(this).getUsableSpace();
                if (libre < total + 100L * 1024 * 1024)
                    throw new IOException("No hay espacio: hacen falta " + (total / 1048576 + 100)
                            + " MB libres y hay " + libre / 1048576 + " MB.");
                marca.delete();
                borrar(destino);
                byte[] buffer = new byte[1 << 16];
                long hecho = 0, ultimo = 0;
                for (int i = 0; i < rutas.size(); i++) {
                    File f = new File(destino, rutas.get(i));
                    f.getParentFile().mkdirs();
                    try (InputStream in = getAssets().open("juego/" + rutas.get(i), android.content.res.AssetManager.ACCESS_STREAMING);
                         OutputStream o = new FileOutputStream(f)) {
                        int n;
                        while ((n = in.read(buffer)) > 0) {
                            o.write(buffer, 0, n);
                            hecho += n;
                            long ahora = android.os.SystemClock.uptimeMillis();
                            if (ahora - ultimo > 150) {
                                ultimo = ahora;
                                final int p = (int) (hecho * 1000 / Math.max(1, total));
                                ui.post(() -> barra.setProgress(p));
                            }
                        }
                    }
                    if (f.length() != tamanos.get(i)) throw new IOException("Copia incompleta: " + rutas.get(i));
                }
                try (OutputStream o = new FileOutputStream(marca)) {
                    o.write("OutRun Online Arcade 58410968 (APK)\n".getBytes());
                }
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
                borrar(destino);
            }
            final String fallo = error;
            ui.post(() -> {
                copiando = false;
                dialogo.dismiss();
                if (fallo == null) {
                    if (jugarAlTerminar) jugar();
                } else {
                    new AlertDialog.Builder(this).setTitle("No se pudo instalar el juego").setMessage(fallo)
                            .setPositiveButton("Aceptar", null).show();
                }
            });
        }, "copiar-juego").start();
    }

    private void elegirPaquete() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        startActivityForResult(i, ELEGIR_PAQUETE);
    }

    @Override protected void onActivityResult(int pedido, int resultado, Intent datos) {
        super.onActivityResult(pedido, resultado, datos);
        if (pedido == ELEGIR_PAQUETE && resultado == RESULT_OK && datos != null && datos.getData() != null)
            importar(datos.getData());
    }

    private void importar(final Uri uri) {
        LinearLayout caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setPadding(Estilo.dp(this, 24), Estilo.dp(this, 16), Estilo.dp(this, 24), Estilo.dp(this, 8));
        final TextView texto = Estilo.texto(this, "Leyendo el paquete…", 15, Estilo.TEXTO, false);
        final ProgressBar barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barra.setMax(1000);
        caja.addView(texto);
        caja.addView(barra, new LinearLayout.LayoutParams(-1, -2));
        final AlertDialog dialogo = new AlertDialog.Builder(this).setTitle("Importando OutRun Online Arcade")
                .setView(caja).setCancelable(false).show();
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            String error = null;
            File temporal = new File(getCacheDir(), "paquete.stfs");
            File destino = Ajustes.juego(this);
            try {
                File marca = new File(Ajustes.carpeta(this), "importado.txt");
                marca.delete();
                borrar(destino);
                try (AssetFileDescriptor fd = getContentResolver().openAssetFileDescriptor(uri, "r")) {
                    if (fd == null) throw new IOException("No se puede abrir el archivo elegido.");
                    FileChannel canal;
                    FileInputStream entrada = fd.createInputStream();
                    boolean posicionable;
                    try {
                        posicionable = entrada.getChannel().size() > 0;
                    } catch (IOException e) {
                        posicionable = false;
                    }
                    // Mirar los 4 primeros bytes sin perderlos (vale también para flujos de la nube).
                    java.io.BufferedInputStream flujo = new java.io.BufferedInputStream(entrada, 1 << 16);
                    flujo.mark(8);
                    byte[] magia = new byte[4];
                    int leidos = flujo.read(magia, 0, 4);
                    flujo.reset();
                    if (leidos == 4 && magia[0] == 'P' && magia[1] == 'K') {
                        ui.post(() -> texto.setText("Buscando el paquete dentro del ZIP…"));
                        sacarDelZip(flujo, temporal, ui, texto);
                        canal = new FileInputStream(temporal).getChannel();
                    } else if (!posicionable) {
                        // Archivos de la nube (Drive…) llegan como flujo: se copian antes de leerlos.
                        ui.post(() -> texto.setText("Copiando el paquete al móvil…"));
                        try (OutputStream o = new FileOutputStream(temporal)) {
                            byte[] buf = new byte[1 << 16];
                            int n;
                            while ((n = flujo.read(buf)) > 0) o.write(buf, 0, n);
                        }
                        canal = new FileInputStream(temporal).getChannel();
                    } else {
                        canal = entrada.getChannel();   // lecturas por posición, no importa dónde quedó
                    }
                    try (FileChannel c = canal) {
                        Stfs paquete = new Stfs(c);
                        if (!paquete.tiene("default.xex")) throw new Stfs.Error("El paquete no tiene default.xex.");
                        long libre = Ajustes.carpeta(this).getUsableSpace();
                        if (libre < paquete.total + 200L * 1024 * 1024)
                            throw new Stfs.Error("No hay espacio: hacen falta " + (paquete.total / 1048576 + 200)
                                    + " MB libres y hay " + libre / 1048576 + " MB.");
                        ui.post(() -> texto.setText("Copiando los archivos del juego…"));
                        final long[] marcaTiempo = { 0 };
                        paquete.extraer(destino, (hecho, total) -> {
                            long ahora = android.os.SystemClock.uptimeMillis();
                            if (ahora - marcaTiempo[0] < 150 && hecho < total) return;
                            marcaTiempo[0] = ahora;
                            final int p = (int) (hecho * 1000 / Math.max(1, total));
                            ui.post(() -> barra.setProgress(p));
                        });
                    }
                }
                try (OutputStream o = new FileOutputStream(marca)) {
                    o.write(("OutRun Online Arcade 58410968\n").getBytes());
                }
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
                borrar(destino);
            } finally {
                temporal.delete();
            }
            final String fallo = error;
            ui.post(() -> {
                dialogo.dismiss();
                if (fallo == null) {
                    Toast.makeText(this, "Juego importado. ¡A correr!", Toast.LENGTH_LONG).show();
                    botones[0].requestFocus();
                } else {
                    new AlertDialog.Builder(this).setTitle("No se pudo importar").setMessage(fallo)
                            .setPositiveButton("Aceptar", null).show();
                }
            });
        }, "importar").start();
    }

    /** Copia a un temporal la primera entrada del ZIP que sea un paquete de Xbox 360. */
    private static void sacarDelZip(InputStream in, File destino, Handler ui, TextView texto) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new java.io.BufferedInputStream(in, 1 << 16))) {
            ZipEntry e;
            byte[] buffer = new byte[1 << 16];
            while ((e = zip.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                byte[] magia = new byte[4];
                int n = 0;
                while (n < 4) { int r = zip.read(magia, n, 4 - n); if (r < 0) break; n += r; }
                String m = n == 4 ? new String(magia, java.nio.charset.StandardCharsets.US_ASCII) : "";
                if (!m.equals("LIVE") && !m.equals("PIRS") && !m.equals("CON ")) continue;
                final String nombre = e.getName();
                ui.post(() -> texto.setText("Sacando " + nombre + "…"));
                try (OutputStream o = new FileOutputStream(destino)) {
                    o.write(magia);
                    int r;
                    while ((r = zip.read(buffer)) > 0) o.write(buffer, 0, r);
                }
                return;
            }
        }
        throw new Stfs.Error("El ZIP no contiene ningún paquete de Xbox 360.");
    }

    static void borrar(File f) {
        File[] hijos = f.listFiles();
        if (hijos != null) for (File h : hijos) borrar(h);
        f.delete();
    }

    // ------------------------------------------------------------------ BSO
    private static final String[] PISTAS_JUEGO = {
            "03_Passing_Breeze.xma",
            "01_Splash_wave.xma",
            "02_magical_sound_shower.xma",
            "04_Risky_Ride.xma",
            "05_Shiny_World.xma",
            "06_Night_Flight.xma",
            "07_Life_was_a_Bore.xma",
    };
    private int pistaIndice = 0;
    private volatile boolean bsoActiva = false;
    private volatile boolean xmaCargada = false;

    private void empezarMusica() {
        bsoActiva = true;
        if (bso != null || !Ajustes.musica(this)) return;
        File sonidoDir = new File(Ajustes.juego(this), "Sound");
        if (sonidoDir.isDirectory()) {
            File xma = new File(sonidoDir, PISTAS_JUEGO[pistaIndice % PISTAS_JUEGO.length]);
            if (xma.isFile()) {
                reproducirXma(xma);
                return;
            }
        }
        try {
            String archivo = null;
            for (String a : getAssets().list("")) if (a.startsWith("bso.")) archivo = a;
            if (archivo == null) return;
            AssetFileDescriptor fd = getAssets().openFd(archivo);
            bso = new MediaPlayer();
            bso.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            fd.close();
            bso.setLooping(true);
            bso.setVolume(0.7f, 0.7f);
            bso.prepare();
            bso.start();
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("Ferrari", "BSO", e);
            pararMusica();
        }
    }

    private void reproducirXma(File xma) {
        File cacheDir = new File(Ajustes.carpeta(this), "cache/bso_v2");
        File wav = new File(cacheDir, xma.getName().replace(".xma", ".wav"));
        if (wav.isFile() && wav.length() > 44) {
            iniciarWav(wav);
            return;
        }
        new Thread(() -> {
            try {
                cacheDir.mkdirs();
                if (!xmaCargada) {
                    System.loadLibrary("rexruntime");
                    System.loadLibrary("main");
                    xmaCargada = true;
                }
                if (Nativo.decodificarXma(xma.getAbsolutePath(), wav.getAbsolutePath())) {
                    runOnUiThread(() -> {
                        if (bsoActiva && Ajustes.musica(this) && bso == null) iniciarWav(wav);
                    });
                }
            } catch (Throwable t) {
                android.util.Log.w("Ferrari", "BSO XMA", t);
            }
        }, "bso-xma").start();
    }

    private void iniciarWav(File wav) {
        try {
            bso = new MediaPlayer();
            bso.setDataSource(wav.getAbsolutePath());
            bso.setLooping(true);
            bso.setVolume(0.45f, 0.45f);
            bso.prepare();
            bso.start();
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("Ferrari", "BSO WAV", e);
            pararMusica();
        }
    }

    private void pararMusica() {
        bsoActiva = false;
        if (bso != null) { bso.release(); bso = null; }
    }

    @Override protected void onResume() {
        super.onResume();
        Estilo.pantallaCompleta(this);
        empezarMusica();
        botones[ultimo].requestFocus();
        Errores.avisar(this);
    }

    @Override protected void onPause() {
        pararMusica();
        super.onPause();
    }

    // ------------------------------------------------------------------ mando
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_UP) {
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_BUTTON_A: {
                    View v = getCurrentFocus();
                    if (v != null) v.performClick();
                    return true;
                }
                case KeyEvent.KEYCODE_BUTTON_START: jugar(); return true;
                case KeyEvent.KEYCODE_BUTTON_B: return true;
                default: break;
            }
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_A || e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_START
                || e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_B) return true;
        return super.dispatchKeyEvent(e);
    }

    @Override public void onWindowFocusChanged(boolean tiene) {
        super.onWindowFocusChanged(tiene);
        if (tiene) Estilo.pantallaCompleta(this);
    }
}
