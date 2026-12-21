package es.kbretro.ferrari;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;

/** Mantiene la BSO del lanzador sonando de forma continua entre sus pantallas
 *  (lanzador, opciones, logros y backup) y la detiene al salir de la app o al jugar. */
final class MusicaLanzador {
    private static final String[] PISTAS_JUEGO = {
            "03_Passing_Breeze.xma",
            "01_Splash_wave.xma",
            "02_magical_sound_shower.xma",
            "04_Risky_Ride.xma",
            "05_Shiny_World.xma",
            "06_Night_Flight.xma",
            "07_Life_was_a_Bore.xma",
    };

    private static final Handler UI = new Handler(Looper.getMainLooper());
    private static final Runnable PARAR_DIFERIDO = MusicaLanzador::parar;
    private static int pantallasActivas;
    private static MediaPlayer bso;
    private static boolean activa;
    private static boolean xmaCargada;

    private MusicaLanzador() {}

    static void entrar(Context c) {
        UI.removeCallbacks(PARAR_DIFERIDO);
        pantallasActivas++;
        empezar(c.getApplicationContext());
    }

    static void salir() {
        pantallasActivas = Math.max(0, pantallasActivas - 1);
        if (pantallasActivas == 0) {
            UI.removeCallbacks(PARAR_DIFERIDO);
            UI.postDelayed(PARAR_DIFERIDO, 350);
        }
    }

    static void actualizar(Context c) {
        if (Ajustes.musica(c)) {
            if (pantallasActivas > 0) empezar(c.getApplicationContext());
        } else {
            parar();
        }
    }

    static void parar() {
        UI.removeCallbacks(PARAR_DIFERIDO);
        activa = false;
        if (bso != null) {
            bso.release();
            bso = null;
        }
    }

    private static void empezar(Context c) {
        activa = true;
        if (bso != null || !Ajustes.musica(c)) return;
        File sonidoDir = new File(Ajustes.juego(c), "Sound");
        if (sonidoDir.isDirectory()) {
            File xma = new File(sonidoDir, PISTAS_JUEGO[0]);
            if (xma.isFile()) {
                reproducirXma(c, xma);
                return;
            }
        }
        try {
            String archivo = null;
            for (String a : c.getAssets().list("")) if (a.startsWith("bso.")) archivo = a;
            if (archivo == null) return;
            AssetFileDescriptor fd = c.getAssets().openFd(archivo);
            bso = new MediaPlayer();
            bso.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
            fd.close();
            bso.setLooping(true);
            bso.setVolume(0.7f, 0.7f);
            bso.prepare();
            bso.start();
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("Ferrari", "BSO", e);
            parar();
        }
    }

    private static void reproducirXma(Context c, File xma) {
        File cacheDir = new File(Ajustes.carpeta(c), "cache/bso_v2");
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
                    UI.post(() -> {
                        if (activa && Ajustes.musica(c) && bso == null) iniciarWav(wav);
                    });
                }
            } catch (Throwable t) {
                android.util.Log.w("Ferrari", "BSO XMA", t);
            }
        }, "bso-xma").start();
    }

    private static void iniciarWav(File wav) {
        try {
            bso = new MediaPlayer();
            bso.setDataSource(wav.getAbsolutePath());
            bso.setLooping(true);
            bso.setVolume(0.45f, 0.45f);
            bso.prepare();
            bso.start();
        } catch (IOException | RuntimeException e) {
            android.util.Log.w("Ferrari", "BSO WAV", e);
            parar();
        }
    }
}
