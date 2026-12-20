package es.kbretro.ferrari;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.input.InputManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import org.libsdl.app.SDLActivity;

/** El juego: SDL3 lleva la ventana Vulkan, el mando y el audio; encima van los
 *  controles táctiles y el botón ☰ del menú rápido. Corre en su propio proceso
 *  (:juego) para que volver al lanzador lo cierre limpio. */
public final class JuegoActivity extends SDLActivity {
    private ControlesTactiles tactiles;
    private TextView botonMenu;
    private AlertDialog menu;
    private InputManager.InputDeviceListener oyenteMandos;
    private long menuCerradoEn;
    private long iniciadoEn;
    private boolean salidaVoluntaria;
    private boolean enOpciones;
    private boolean juegoPausado;
    private static final int REQ_OPCIONES = 100;
    private android.os.PerformanceHintManager.Session adpf;
    private final Handler adpfHandler = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        iniciadoEn = android.os.SystemClock.uptimeMillis();
        // Antes de cargar las bibliotecas: dónde están el juego, las partidas y outrun.toml.
        try {
            android.system.Os.setenv("FERRARI_DATA", Ajustes.carpeta(this).getAbsolutePath(), true);
            android.system.Os.setenv("HOME", Ajustes.carpeta(this).getAbsolutePath(), true);
        } catch (android.system.ErrnoException e) {
            android.util.Log.e("Ferrari", "setenv", e);
        }
        Errores.empezar(this);
        Errores.vigilar(this);
        super.onCreate(b);
        if (mBrokenLibraries || mLayout == null) {
            // SDL enseña su propio aviso con el error de carga de las bibliotecas; se guarda también
            // para el informe del lanzador. Sin ventana del juego no hay controles que añadir.
            Errores.anotar(this, "SDL no pudo cargar las bibliotecas del juego (mira el logcat del informe).");
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::abrirMenu);
        }
        if (Ajustes.rendimientoSostenido(this)) {
            try { getWindow().setSustainedPerformanceMode(true); } catch (RuntimeException ignored) { }
        }
        elegirFrecuencia();
        Nativo.vibracion = new Vibracion(this);
        Nativo.vibracion.nivel(Ajustes.vibracion(this));
        iniciarAdpf();

        tactiles = new ControlesTactiles(this);
        mLayout.addView(tactiles, new ViewGroup.LayoutParams(-1, -1));
        crearBotonMenu();
        InputManager im = (InputManager) getSystemService(INPUT_SERVICE);
        if (im != null) {
            oyenteMandos = new InputManager.InputDeviceListener() {
                @Override public void onInputDeviceAdded(int id) { actualizarTactiles(); }
                @Override public void onInputDeviceRemoved(int id) { actualizarTactiles(); }
                @Override public void onInputDeviceChanged(int id) { actualizarTactiles(); }
            };
            im.registerInputDeviceListener(oyenteMandos, new Handler(Looper.getMainLooper()));
        }
        actualizarTactiles();
        Estilo.pantallaCompleta(this);
    }

    /** 60 Hz para los 60 fotogramas del juego (menos batería y calor); la frecuencia más alta
     *  de la pantalla si «Fotogramas por segundo» pide más (Plume intercala los de en medio). */
    private void elegirFrecuencia() {
        try {
            String fps = Ajustes.leer(this, "outrun_frame_rate", "60");
            boolean alta = !fps.equals("60") && Ajustes.leer(this, "gpu_native", "true").equals("true");
            android.view.Display d = getWindowManager().getDefaultDisplay();
            android.view.Display.Mode actual = d.getMode(), elegido = actual;
            for (android.view.Display.Mode m : d.getSupportedModes()) {
                if (m.getPhysicalWidth() != actual.getPhysicalWidth() || m.getPhysicalHeight() != actual.getPhysicalHeight()) continue;
                float r = m.getRefreshRate(), e = elegido.getRefreshRate();
                if (alta ? r > e : Math.abs(r - 60f) < Math.abs(e - 60f)) elegido = m;
            }
            android.view.WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.preferredDisplayModeId = elegido.getModeId();
            getWindow().setAttributes(lp);
        } catch (RuntimeException e) {
            android.util.Log.w("Ferrari", "frecuencia", e);
        }
    }

    @Override protected String[] getLibraries() {
        return new String[] { "c++_shared", "SDL3", "rexruntime", "main" };
    }

    @Override protected String[] getArguments() { return new String[0]; }

    @Override public void setRequestedOrientation(int requestedOrientation) {
        super.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    @Override public void setOrientationBis(int w, int h, boolean resizable, String hint) {
        super.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private void pausarJuego(boolean p) {
        if (juegoPausado == p) return;
        juegoPausado = p;
        try { Nativo.pausar(p); } catch (UnsatisfiedLinkError ignored) { }
    }

    private void crearBotonMenu() {
        int lado = Estilo.dp(this, 42);
        botonMenu = new TextView(this);
        botonMenu.setText("☰");
        botonMenu.setGravity(Gravity.CENTER);
        botonMenu.setTextColor(Estilo.TEXTO);
        botonMenu.setTextSize(19);
        GradientDrawable redondo = new GradientDrawable();
        redondo.setShape(GradientDrawable.OVAL);
        redondo.setColor(Color.argb(150, 12, 10, 26));
        redondo.setStroke(Estilo.dp(this, 1.5f), Estilo.MAGENTA);
        botonMenu.setBackground(redondo);
        botonMenu.setAlpha(0.7f);
        botonMenu.setOnClickListener(v -> abrirMenu());
        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(lado, lado);
        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.topMargin = Estilo.dp(this, 46);
        mLayout.addView(botonMenu, lp);
    }

    /** Controles táctiles según el ajuste: sin mando / siempre / nunca. */
    private void actualizarTactiles() {
        int modo = Ajustes.controlesTactiles(this);
        boolean ver = modo == 1 || (modo == 0 && !Estilo.hayMando());
        tactiles.mostrar(ver);
        botonMenu.setVisibility(ver ? View.VISIBLE : View.GONE);
        if (ver) { tactiles.bringToFront(); botonMenu.bringToFront(); }
    }

    // ------------------------------------------------------------------ menú rápido
    private void abrirMenu() {
        if (tactiles == null) return;
        if (isFinishing() || (menu != null && menu.isShowing())) return;
        if (android.os.SystemClock.uptimeMillis() - menuCerradoEn < 400) return;
        if (tactiles != null) tactiles.soltarTodo();
        pausarJuego(true);

        LinearLayout caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setClipChildren(false);
        caja.setClipToPadding(false);
        caja.setBackground(Estilo.panel(this));
        int p = Estilo.dp(this, 16);
        caja.setPadding(p, p, p, p);
        TextView titulo = Estilo.texto(this, "Menú rápido", 20, Estilo.TEXTO, true);
        titulo.setShadowLayer(8, 0, 0, Estilo.MAGENTA);
        titulo.setGravity(Gravity.CENTER);
        caja.addView(titulo);
        int modo = Ajustes.controlesTactiles(this);
        String[] modos = { "Sin mando", "Siempre", "Nunca" };
        Button seguir = opcion(caja, "▶  Seguir jugando", true, () -> cerrarMenu(false));
        opcion(caja, "⚙  Ajustes", false, () -> {
            enOpciones = true;
            if (menu != null) {
                menu.setOnDismissListener(null);
                menu.dismiss();
                menu = null;
            }
            startActivityForResult(new Intent(this, OpcionesActivity.class)
                    .putExtra(OpcionesActivity.EN_JUEGO, true), REQ_OPCIONES);
        });
        opcion(caja, "Controles táctiles: " + modos[modo], false, () -> {
            Ajustes.prefs(this).edit().putInt("tactiles", (modo + 1) % 3).apply();
            actualizarTactiles();
            reabrirMenu();
        });
        int dir = Ajustes.direccion(this);
        opcion(caja, "Dirección: " + (dir == 0 ? "botones" : "inclinar el móvil"), false, () -> {
            Ajustes.prefs(this).edit().putInt("direccion", 1 - dir).apply();
            tactiles.pausar();
            tactiles.leerAjustes();
            tactiles.reanudar();
            reabrirMenu();
        });
        opcion(caja, "⌂  Volver al lanzador", false, this::volverAlLanzador);
        opcion(caja, "✕  Salir del juego", false, () -> {
            salidaVoluntaria = true;
            Errores.terminar(this);
            finishAndRemoveTask();
            android.os.Process.killProcess(android.os.Process.myPid());
        });
        menu = new AlertDialog.Builder(this).setView(caja).create();
        menu.setOnDismissListener(d -> {
            menu = null;
            menuCerradoEn = android.os.SystemClock.uptimeMillis();
            if (!enOpciones) pausarJuego(false);
            Estilo.pantallaCompleta(this);
        });
        if (menu.getWindow() != null) menu.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        menu.show();
        seguir.requestFocus();
    }

    private Button opcion(LinearLayout caja, String texto, boolean principal, Runnable accion) {
        Button b = Estilo.boton(this, texto, principal);
        b.setOnClickListener(v -> accion.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Estilo.dp(this, 8);
        caja.addView(b, lp);
        return b;
    }

    private void cerrarMenu(boolean ignorado) {
        if (menu != null) menu.dismiss();
    }

    private void reabrirMenu() {
        if (menu != null) {
            menu.setOnDismissListener(null);
            menu.dismiss();
            menu = null;
        }
        menuCerradoEn = 0;
        abrirMenu();
    }

    private void volverAlLanzador() {
        salidaVoluntaria = true;
        Errores.terminar(this);
        startActivity(new Intent(this, LanzadorActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        android.os.Process.killProcess(android.os.Process.myPid());
    }

    @Override public void onBackPressed() { abrirMenu(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        // Atrás desde cualquier sitio (botón Select/Back de una consola, gesto): menú rápido.
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) abrirMenu();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != REQ_OPCIONES) return;
        enOpciones = false;
        if (res == RESULT_OK && data != null) {
            Ajustes.prefs(this).edit()
                    .putInt("vibracion", data.getIntExtra("vibracion", 2))
                    .putInt("tactiles", data.getIntExtra("tactiles", 0))
                    .putInt("direccion", data.getIntExtra("direccion", 0))
                    .putInt("opacidad", data.getIntExtra("opacidad", 60))
                    .putInt("vibracion_tactil", data.getIntExtra("vibracion_tactil", 1))
                    .putBoolean("sostenido", data.getBooleanExtra("sostenido", false))
                    .apply();
            if (Nativo.vibracion != null) Nativo.vibracion.nivel(Ajustes.vibracion(this));
            if (tactiles != null) { tactiles.leerAjustes(); actualizarTactiles(); }
            try { getWindow().setSustainedPerformanceMode(Ajustes.rendimientoSostenido(this)); }
            catch (RuntimeException ignored) { }
            if (data.getBooleanExtra("reiniciar", false)) {
                salidaVoluntaria = true;
                Errores.terminar(this);
                startActivity(new Intent(this, LanzadorActivity.class)
                        .putExtra("auto_jugar", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                android.os.Process.killProcess(android.os.Process.myPid());
                return;
            }
        }
        menuCerradoEn = 0;
        abrirMenu();
    }

    @Override protected void onResume() {
        super.onResume();
        if (tactiles != null) { tactiles.leerAjustes(); tactiles.reanudar(); actualizarTactiles(); }
        if (menu == null && !enOpciones) pausarJuego(false);
        Estilo.pantallaCompleta(this);
    }

    @Override protected void onPause() {
        pausarJuego(true);
        if (tactiles != null) tactiles.pausar();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (menu != null) { menu.dismiss(); menu = null; }
        if (oyenteMandos != null) {
            InputManager im = (InputManager) getSystemService(INPUT_SERVICE);
            if (im != null) im.unregisterInputDeviceListener(oyenteMandos);
        }
        adpfHandler.removeCallbacksAndMessages(null);
        if (adpf != null && android.os.Build.VERSION.SDK_INT >= 31) {
            try { adpf.close(); } catch (RuntimeException ignored) { }
            adpf = null;
        }
        Nativo.vibracion = null;
        boolean fin = isFinishing();
        if (fin && (salidaVoluntaria || android.os.SystemClock.uptimeMillis() - iniciadoEn >= 5000)) {
            Errores.terminar(this);
        }
        super.onDestroy();
        // El runtime y SDL no se pueden arrancar dos veces en el mismo proceso: al terminar
        // la partida (Salir del juego del propio OutRun incluido) se cierra el proceso :juego.
        if (fin) android.os.Process.killProcess(android.os.Process.myPid());
    }

    private void iniciarAdpf() {
        if (android.os.Build.VERSION.SDK_INT < 31) return;
        try {
            android.os.PerformanceHintManager pm = getSystemService(android.os.PerformanceHintManager.class);
            if (pm == null) return;
            int[] tids = hilosProceso();
            if (tids.length == 0) return;
            adpf = pm.createHintSession(tids, 16_666_667L);
            if (adpf != null) {
                adpfHandler.postDelayed(() -> {
                    if (adpf != null && android.os.Build.VERSION.SDK_INT >= 34) {
                        int[] nuevos = hilosProceso();
                        if (nuevos.length > 0) {
                            try { adpf.setThreads(nuevos); } catch (RuntimeException ignored) { }
                        }
                    }
                }, 3500);
                adpfHandler.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (adpf == null) return;
                        try { adpf.reportActualWorkDuration(15_500_000L); } catch (RuntimeException ignored) { }
                        adpfHandler.postDelayed(this, 500);
                    }
                }, 500);
            }
        } catch (RuntimeException e) {
            android.util.Log.w("Ferrari", "ADPF", e);
        }
    }

    private static int[] hilosProceso() {
        java.io.File[] tareas = new java.io.File("/proc/self/task").listFiles();
        if (tareas == null) return new int[0];
        java.util.List<Integer> lista = new java.util.ArrayList<>();
        for (java.io.File t : tareas) {
            try {
                lista.add(Integer.parseInt(t.getName()));
            } catch (NumberFormatException ignored) {
            }
        }
        int[] r = new int[Math.min(lista.size(), 24)];
        for (int i = 0; i < r.length; i++) r[i] = lista.get(i);
        return r;
    }

    @Override public void onWindowFocusChanged(boolean tiene) {
        super.onWindowFocusChanged(tiene);
        if (tiene) Estilo.pantallaCompleta(this);
        else if (tactiles != null) tactiles.soltarTodo();
    }
}
