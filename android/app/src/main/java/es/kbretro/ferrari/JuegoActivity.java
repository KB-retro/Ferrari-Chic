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
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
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
    private AlertDialog ajustesDialog;
    private AlertDialog logrosDialog;
    private InputManager.InputDeviceListener oyenteMandos;
    private long menuCerradoEn;
    private long iniciadoEn;
    private boolean salidaVoluntaria;
    private boolean juegoPausado;
    private boolean arrastrandoBotonMenu;
    private android.os.PerformanceHintManager.Session adpf;
    private android.net.wifi.WifiManager.MulticastLock multicastLock;
    private android.net.wifi.WifiManager.WifiLock wifiLock;
    private final Handler adpfHandler = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        iniciadoEn = android.os.SystemClock.uptimeMillis();
        Ajustes.enPartida = true;
        // Antes de cargar las bibliotecas: dónde están el juego, las partidas y outrun.toml.
        try {
            android.system.Os.setenv("FERRARI_DATA", Ajustes.carpeta(this).getAbsolutePath(), true);
            android.system.Os.setenv("HOME", Ajustes.carpeta(this).getAbsolutePath(), true);
            detectarRedLan();
        } catch (android.system.ErrnoException e) {
            android.util.Log.e("Ferrari", "setenv", e);
        }
        // El driver de GPU elegido en Cargar drivers (o ninguno: el del sistema).
        try {
            Drivers.ponerEntorno(this);
        } catch (android.system.ErrnoException | RuntimeException e) {
            android.util.Log.e("Ferrari", "driver de GPU", e);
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
        Nativo.logroOyente = id -> runOnUiThread(() -> mostrarLogro(id));
        try {
            if (Ajustes.prefs(this).getBoolean("truco_gas", false)) Nativo.ajustar("outrun_cheat_gas", "true");
            int tv = Ajustes.prefs(this).getInt("truco_vel", 2);
            if (tv >= 0 && tv <= 5 && tv != 2) {
                Nativo.ajustar("outrun_cheat_speed", new String[] { "0.5", "0.75", "1.0", "1.25", "1.5", "2.0" }[tv]);
            }
        } catch (UnsatisfiedLinkError ignored) { }
        iniciarAdpf();
        adpfHandler.postDelayed(vigiaOnline, 1500);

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

    private void detectarRedLan() {
        try {
            android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) {
                android.net.LinkProperties lp = cm.getLinkProperties(cm.getActiveNetwork());
                if (lp != null) {
                    for (android.net.LinkAddress la : lp.getLinkAddresses()) {
                        java.net.InetAddress a = la.getAddress();
                        if (!(a instanceof java.net.Inet4Address) || a.isLoopbackAddress() || a.isLinkLocalAddress()) continue;
                        byte[] raw = a.getAddress();
                        int ip = ((raw[0] & 0xFF) << 24) | ((raw[1] & 0xFF) << 16) | ((raw[2] & 0xFF) << 8) | (raw[3] & 0xFF);
                        int p = la.getPrefixLength();
                        int mask = p <= 0 ? 0 : (p >= 32 ? 0xFFFFFFFF : (~0 << (32 - p)));
                        int bcast = ip | ~mask;
                        String bcastStr = ((bcast >>> 24) & 0xFF) + "." + ((bcast >>> 16) & 0xFF) + "." + ((bcast >>> 8) & 0xFF) + "." + (bcast & 0xFF);
                        android.system.Os.setenv("FERRARI_LAN_IP", a.getHostAddress(), true);
                        android.system.Os.setenv("FERRARI_LAN_BCAST", bcastStr, true);
                        break;
                    }
                }
            }
        } catch (Throwable t) {
            android.util.Log.w("Ferrari", "lan ip", t);
        }
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (wm != null) {
                multicastLock = wm.createMulticastLock("ferrari-lan");
                multicastLock.setReferenceCounted(false);
                multicastLock.acquire();
                wifiLock = wm.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "ferrari-wifi");
                wifiLock.setReferenceCounted(false);
                wifiLock.acquire();
            }
        } catch (Throwable t) {
            android.util.Log.w("Ferrari", "wifi lock", t);
        }
    }

    /** Usa la frecuencia más alta de la pantalla (p. ej. 120 Hz): evita que FramePolicy/DVFS
     *  recorte el reloj de la GPU y da una rejilla VSync de 8,3 ms en vez de caer a 30 fps. */
    void elegirFrecuencia() {
        try {
            android.view.Display d = getWindowManager().getDefaultDisplay();
            android.view.Display.Mode actual = d.getMode(), elegido = actual;
            for (android.view.Display.Mode m : d.getSupportedModes()) {
                if (m.getPhysicalWidth() != actual.getPhysicalWidth() || m.getPhysicalHeight() != actual.getPhysicalHeight()) continue;
                if (m.getRefreshRate() > elegido.getRefreshRate()) elegido = m;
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

    private long avisoOnlineEn = 0;
    private boolean onlineAntes, salioEnOnline;

    /** Al empezar una partida en red (online o LAN): salir de la app pausa el juego y los
     *  demás jugadores dejan de recibirlo (el relay lo da por perdido a los 20 s). */
    private final Runnable vigiaOnline = new Runnable() {
        @Override public void run() {
            final boolean online = enOnlineActivo();
            if (online && !onlineAntes && !isFinishing()) {
                android.widget.Toast.makeText(JuegoActivity.this,
                        "Partida en red: si sales de la app, tu juego se pausa y los demás te perderán.",
                        android.widget.Toast.LENGTH_LONG).show();
            }
            onlineAntes = online;
            adpfHandler.postDelayed(this, 1500);
        }
    };

    private boolean enOnlineActivo() {
        try { return Nativo.enPartidaMultijugador(); } catch (UnsatisfiedLinkError e) { return false; }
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

        final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        final float[] down = new float[4]; // rawX, rawY, startX, startY
        final Runnable activarArrastre = () -> {
            arrastrandoBotonMenu = true;
            botonMenu.setScaleX(1.15f);
            botonMenu.setScaleY(1.15f);
            botonMenu.setAlpha(1.0f);
            botonMenu.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        };
        botonMenu.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    arrastrandoBotonMenu = false;
                    down[0] = ev.getRawX();
                    down[1] = ev.getRawY();
                    down[2] = v.getX();
                    down[3] = v.getY();
                    adpfHandler.removeCallbacks(activarArrastre);
                    adpfHandler.postDelayed(activarArrastre, 250);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - down[0];
                    float dy = ev.getRawY() - down[1];
                    if (!arrastrandoBotonMenu && Math.hypot(dx, dy) > slop) {
                        adpfHandler.removeCallbacks(activarArrastre);
                        activarArrastre.run();
                    }
                    if (arrastrandoBotonMenu && mLayout != null) {
                        int maxX = Math.max(0, mLayout.getWidth() - v.getWidth());
                        int maxY = Math.max(0, mLayout.getHeight() - v.getHeight());
                        v.setX(Math.max(0f, Math.min(maxX, down[2] + dx)));
                        v.setY(Math.max(0f, Math.min(maxY, down[3] + dy)));
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    adpfHandler.removeCallbacks(activarArrastre);
                    if (arrastrandoBotonMenu) {
                        arrastrandoBotonMenu = false;
                        v.setScaleX(1f);
                        v.setScaleY(1f);
                        v.setAlpha(0.7f);
                        if (mLayout != null) {
                            int maxX = Math.max(1, mLayout.getWidth() - v.getWidth());
                            int maxY = Math.max(1, mLayout.getHeight() - v.getHeight());
                            Ajustes.prefs(this).edit()
                                    .putFloat("menu_boton_x", Math.max(0f, Math.min(1f, v.getX() / maxX)))
                                    .putFloat("menu_boton_y", Math.max(0f, Math.min(1f, v.getY() / maxY)))
                                    .apply();
                        }
                    } else if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                        abrirMenu();
                    }
                    return true;
            }
            return false;
        });

        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(lado, lado);
        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.topMargin = Estilo.dp(this, 46);
        mLayout.addView(botonMenu, lp);
        mLayout.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!arrastrandoBotonMenu) aplicarPosicionBotonMenu();
        });
    }

    private void aplicarPosicionBotonMenu() {
        if (botonMenu == null || mLayout == null) return;
        float fx = Ajustes.prefs(this).getFloat("menu_boton_x", -1f);
        float fy = Ajustes.prefs(this).getFloat("menu_boton_y", -1f);
        if (fx < 0f || fy < 0f) return;
        int w = mLayout.getWidth() - botonMenu.getWidth();
        int h = mLayout.getHeight() - botonMenu.getHeight();
        if (w <= 0 || h <= 0) return;
        botonMenu.setX(Math.max(0f, Math.min(w, fx * w)));
        botonMenu.setY(Math.max(0f, Math.min(h, fy * h)));
    }

    void aplicarTactilesEnVivo() {
        if (tactiles != null) {
            tactiles.pausar();
            tactiles.leerAjustes();
            tactiles.reanudar();
        }
        actualizarTactiles();
    }

    void reiniciarJuego() {
        salidaVoluntaria = true;
        Ajustes.limpiarTrucos(this);
        Errores.terminar(this);
        startActivity(new Intent(this, LanzadorActivity.class)
                .putExtra("auto_jugar", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        android.os.Process.killProcess(android.os.Process.myPid());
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
        if (isFinishing() || (menu != null && menu.isShowing())
                || (ajustesDialog != null && ajustesDialog.isShowing())
                || (logrosDialog != null && logrosDialog.isShowing())) return;
        if (enOnlineActivo()) {
            long ahora = android.os.SystemClock.uptimeMillis();
            if (ahora - avisoOnlineEn > 2000) {
                avisoOnlineEn = ahora;
                android.widget.Toast.makeText(this, "Menú rápido deshabilitado en partida online",
                        android.widget.Toast.LENGTH_SHORT).show();
            }
            return;
        }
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
        Button seguir = opcion(caja, "▶  Seguir jugando", true, () -> cerrarMenu(false));
        opcion(caja, "⚙  Ajustes", false, () -> {
            if (menu != null) {
                menu.setOnDismissListener(null);
                menu.dismiss();
                menu = null;
            }
            ajustesDialog = AjustesRapidos.mostrar(this, () -> {
                ajustesDialog = null;
                menuCerradoEn = 0;
                abrirMenu();
            });
        });
        opcion(caja, "🏆  Logros", false, () -> {
            if (menu != null) {
                menu.setOnDismissListener(null);
                menu.dismiss();
                menu = null;
            }
            logrosDialog = Logros.mostrarDialogo(this, () -> {
                logrosDialog = null;
                menuCerradoEn = 0;
                abrirMenu();
            });
        });
        opcion(caja, "⌂  Volver al lanzador", false, this::volverAlLanzador);
        opcion(caja, "✕  Salir del juego", false, () -> {
            salidaVoluntaria = true;
            Ajustes.limpiarTrucos(this);
            Errores.terminar(this);
            startActivity(new Intent(this, LanzadorActivity.class)
                    .putExtra("salir_app", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            android.os.Process.killProcess(android.os.Process.myPid());
        });
        menu = new AlertDialog.Builder(this).setView(caja).create();
        menu.setOnDismissListener(d -> {
            menu = null;
            menuCerradoEn = android.os.SystemClock.uptimeMillis();
            if (ajustesDialog == null && logrosDialog == null) pausarJuego(false);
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
        Ajustes.limpiarTrucos(this);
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

    @Override protected void onResume() {
        super.onResume();
        if (tactiles != null) { tactiles.leerAjustes(); tactiles.reanudar(); actualizarTactiles(); }
        if (menu == null && ajustesDialog == null && logrosDialog == null) pausarJuego(false);
        Estilo.pantallaCompleta(this);
        if (salioEnOnline) {
            salioEnOnline = false;
            android.widget.Toast.makeText(this, "Has salido durante la partida en red: si tardaste, "
                    + "puede que la partida siga sin ti.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override public void finish() {
        if (salidaVoluntaria || android.os.SystemClock.uptimeMillis() - iniciadoEn >= 5000) {
            Errores.terminar(this);
        }
        super.finish();
    }

    @Override protected void onPause() {
        if (isFinishing() && (salidaVoluntaria || android.os.SystemClock.uptimeMillis() - iniciadoEn >= 5000)) {
            Errores.terminar(this);
        }
        if (enOnlineActivo()) salioEnOnline = true;
        pausarJuego(true);
        if (tactiles != null) tactiles.pausar();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (logrosDialog != null) { logrosDialog.dismiss(); logrosDialog = null; }
        if (ajustesDialog != null) { ajustesDialog.dismiss(); ajustesDialog = null; }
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
        if (multicastLock != null && multicastLock.isHeld()) {
            try { multicastLock.release(); } catch (RuntimeException ignored) { }
            multicastLock = null;
        }
        if (wifiLock != null && wifiLock.isHeld()) {
            try { wifiLock.release(); } catch (RuntimeException ignored) { }
            wifiLock = null;
        }
        Nativo.vibracion = null;
        Nativo.logroOyente = null;
        boolean fin = isFinishing();
        if (fin && (salidaVoluntaria || android.os.SystemClock.uptimeMillis() - iniciadoEn >= 5000)) {
            Errores.terminar(this);
        }
        super.onDestroy();
        // El runtime y SDL no se pueden arrancar dos veces en el mismo proceso: al terminar
        // la partida (Salir del juego del propio OutRun incluido) se cierra el proceso :juego.
        if (fin) {
            Ajustes.limpiarTrucos(this);
            android.os.Process.killProcess(android.os.Process.myPid());
        }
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

    private void mostrarLogro(int id) {
        if (mLayout == null || isFinishing()) return;
        Logros.Logro l = Logros.buscar(id);
        if (l == null) return;
        LinearLayout toast = new LinearLayout(this);
        toast.setOrientation(LinearLayout.HORIZONTAL);
        toast.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(235, 16, 14, 34));
        bg.setCornerRadius(Estilo.dp(this, 18));
        bg.setStroke(Estilo.dp(this, 2), Estilo.CIAN);
        toast.setBackground(bg);
        int p = Estilo.dp(this, 10);
        toast.setPadding(p * 2, p, p * 2, p);

        android.widget.ImageView iv = new android.widget.ImageView(this);
        android.graphics.Bitmap bmp = Logros.iconoBitmap(this, l);
        if (bmp != null) iv.setImageBitmap(bmp);
        int tam = Estilo.dp(this, 36);
        LinearLayout.LayoutParams lpi = new LinearLayout.LayoutParams(tam, tam);
        lpi.rightMargin = Estilo.dp(this, 10);
        toast.addView(iv, lpi);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(Estilo.texto(this, "🏆 Logro desbloqueado", 12, Estilo.CIAN, true));
        col.addView(Estilo.texto(this, l.titulo, 14, Estilo.TEXTO, true));
        toast.addView(col);

        RelativeLayout.LayoutParams lp = new RelativeLayout.LayoutParams(-2, -2);
        lp.addRule(RelativeLayout.ALIGN_PARENT_TOP);
        lp.addRule(RelativeLayout.CENTER_HORIZONTAL);
        lp.topMargin = Estilo.dp(this, 20);
        toast.setAlpha(0f);
        toast.setTranslationY(-Estilo.dp(this, 24));
        mLayout.addView(toast, lp);
        toast.animate().alpha(1f).translationY(0f).setDuration(260).withEndAction(() ->
                adpfHandler.postDelayed(() -> toast.animate().alpha(0f).translationY(-Estilo.dp(this, 24))
                        .setDuration(300).withEndAction(() -> mLayout.removeView(toast)).start(), 3800)).start();
    }

    @Override public void onWindowFocusChanged(boolean tiene) {
        super.onWindowFocusChanged(tiene);
        if (tiene) Estilo.pantallaCompleta(this);
        else if (tactiles != null) tactiles.soltarTodo();
    }
}
