package es.kbretro.ferrari;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Opciones por secciones (Juego, Imagen, Controles, Rendimiento, Créditos), guardadas al
 *  momento. Con mando: arriba/abajo elige, izquierda/derecha o Ⓐ cambia, L1/R1 cambia de
 *  sección y Ⓑ vuelve. «Calidad gráfica» abre directamente la sección Imagen. */
public final class OpcionesActivity extends Activity {
    static final String SECCION = "seccion";
    static final String EN_JUEGO = "en_juego";
    private static final String[] SECCIONES = { "Juego", "Imagen", "Controles", "Rendimiento", "Trucos", "Créditos" };

    private int seccion;
    private boolean enJuego, necesitaReinicio, reiniciarAlSalir;
    private LinearLayout pestanas, filas, barraReinicio;
    private ImageView fondo;
    private TextView avisoReinicio;

    /** Una fila «nombre  ◀ valor ▶». */
    private interface Valor { int leer(); void poner(int v); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { Ajustes.prepararToml(this); } catch (java.io.IOException ignored) { }
        seccion = getIntent().getIntExtra(SECCION, 0);
        enJuego = getIntent().getBooleanExtra(EN_JUEGO, false);

        FrameLayout raiz = new FrameLayout(this);
        fondo = new ImageView(this);
        fondo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fondo.setImageResource(getResources().getIdentifier(
                Ajustes.nombreFondo(this, false), "drawable", getPackageName()));
        fondo.setAlpha(0.35f);
        raiz.setBackgroundColor(Estilo.FONDO);
        raiz.addView(fondo, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Estilo.panel(this));
        int p = Estilo.dp(this, 14);
        panel.setPadding(p, p, p, p);
        pestanas = new LinearLayout(this);
        pestanas.setGravity(Gravity.CENTER_HORIZONTAL);
        pestanas.setClipChildren(false);
        pestanas.setClipToPadding(false);
        pestanas.setPadding(0, Estilo.dp(this, 6), 0, Estilo.dp(this, 6));
        panel.addView(pestanas);
        ScrollView desplazar = new ScrollView(this);
        desplazar.setFocusable(false);
        filas = new LinearLayout(this);
        filas.setOrientation(LinearLayout.VERTICAL);
        filas.setClipChildren(false);
        filas.setClipToPadding(false);
        int fp = Estilo.dp(this, 12);
        filas.setPadding(fp, Estilo.dp(this, 8), fp, Estilo.dp(this, 8));
        desplazar.addView(filas);
        LinearLayout.LayoutParams lpd = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpd.topMargin = Estilo.dp(this, 10);
        panel.addView(desplazar, lpd);
        if (enJuego) {
            barraReinicio = new LinearLayout(this);
            barraReinicio.setOrientation(LinearLayout.HORIZONTAL);
            barraReinicio.setGravity(Gravity.CENTER_VERTICAL);
            barraReinicio.setBackground(Estilo.fondo(this, Color.argb(170, 90, 40, 20), 10));
            int bp = Estilo.dp(this, 8);
            barraReinicio.setPadding(bp * 2, bp, bp, bp);
            avisoReinicio = Estilo.texto(this, "⚠ Para aplicar los cambios hace falta reiniciar el juego.", 13, Estilo.NARANJA, true);
            barraReinicio.addView(avisoReinicio, new LinearLayout.LayoutParams(0, -2, 1f));
            android.widget.Button btnR = Estilo.boton(this, "↻ Reiniciar ahora", true);
            btnR.setOnClickListener(v -> {
                reiniciarAlSalir = true;
                finish();
            });
            barraReinicio.addView(btnR);
            barraReinicio.setVisibility(View.GONE);
            LinearLayout.LayoutParams lpb = new LinearLayout.LayoutParams(-1, -2);
            lpb.topMargin = Estilo.dp(this, 6);
            lpb.bottomMargin = Estilo.dp(this, 6);
            panel.addView(barraReinicio, lpb);
        }
        TextView ayuda = Estilo.texto(this, "Ⓐ / ◀ ▶ cambiar  ·  L1 / R1 sección  ·  Ⓑ volver", 12, Estilo.TENUE, false);
        ayuda.setGravity(Gravity.CENTER);
        panel.addView(ayuda);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -1);
        int m = Estilo.dp(this, 22);
        lp.setMargins(m * 2, m, m * 2, m);
        raiz.addView(panel, lp);
        setContentView(raiz);
        Estilo.pantallaCompleta(this);
        mostrar();
    }

    private void mostrar() {
        pestanas.removeAllViews();
        for (int i = 0; i < SECCIONES.length; i++) {
            final int n = i;
            TextView t = Estilo.texto(this, SECCIONES[i], 15, i == seccion ? Estilo.TEXTO : Estilo.TENUE, true);
            t.setPadding(Estilo.dp(this, 12), Estilo.dp(this, 6), Estilo.dp(this, 12), Estilo.dp(this, 6));
            if (i == seccion) t.setBackground(Estilo.fondo(this, Color.argb(160, 255, 64, 160), 12));
            t.setOnClickListener(v -> { seccion = n; mostrar(); });
            Estilo.foco(t, 12);
            pestanas.addView(t);
        }
        filas.removeAllViews();
        Context c = this;
        switch (seccion) {
            case 0:
                fila("Contador de FPS", new String[] { "No", "Sí" }, new Valor() {
                    public int leer() { return Ajustes.leer(c, "show_fps", "false").equals("true") ? 1 : 0; }
                    public void poner(int v) { Ajustes.poner(c, "show_fps", v == 1 ? "true" : "false"); }
                });
                fila("Música del lanzador", new String[] { "No", "Sí" }, new Valor() {
                    public int leer() { return Ajustes.musica(c) ? 1 : 0; }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putBoolean("musica", v == 1).apply();
                        MusicaLanzador.actualizar(c);
                    }
                });
                fila("Fondo del lanzador", new String[] { "Retro", "Clásico", "Moderno" }, new Valor() {
                    public int leer() { return Ajustes.fondoLanzador(c); }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putInt("fondo_lanzador", v).apply();
                        if (fondo != null) fondo.setImageResource(getResources().getIdentifier(
                                Ajustes.nombreFondo(c, false), "drawable", getPackageName()));
                    }
                });
                fila("Vibración del juego", new String[] { "No", "Suave", "Media", "Fuerte" }, pref("vibracion", 2));
                toml("Volumen inicial del juego corregido", "outrun_audio_initial_volume", new String[] { "No", "Sí" },
                        new String[] { "false", "true" });
                restablecer();
                break;
            case 1:
                toml("Antialiasing (MSAA)", "gpu_native_msaa", new String[] { "No", "2x", "4x", "8x" },
                        new String[] { "1", "2", "4", "8" });
                toml("Filtro de texturas", "gpu_native_texture_filtering",
                        new String[] { "Sin anisotrópico", "Anisotrópico 2x", "Anisotrópico 4x", "Anisotrópico 8x", "Anisotrópico 16x" },
                        new String[] { "0", "1", "2", "3", "4" });
                toml("Fotogramas por segundo", "outrun_frame_rate",
                        new String[] { "60 (los del juego)", "90 (intercalados)", "120 (intercalados)", "Los de la pantalla" },
                        new String[] { "60", "90", "120", "1" });
                toml("Filtro de imagen", "outrun_present_filter", new String[] { "No", "Nitidez (AMD CAS)", "AMD FSR 1" },
                        new String[] { "0", "1", "2" });
                fila("Escala de resolución", new String[] { "0.5x (rápido)", "0.75x (equilibrado)", "1x", "1.5x (1080p)", "2x", "3x" }, new Valor() {
                    public int leer() {
                        String s = Ajustes.leer(c, "resolution_scale", "1");
                        if (s.equals("2")) return 4;
                        if (s.equals("3")) return 5;
                        String pct = Ajustes.leer(c, "gpu_native_scale_pct", "100");
                        if (pct.equals("50")) return 0;
                        if (pct.equals("75")) return 1;
                        if (pct.equals("150")) return 3;
                        if (pct.equals("200")) return 4;
                        if (pct.equals("300")) return 5;
                        return 2;
                    }
                    public void poner(int v) {
                        String[] pcts = { "50", "75", "100", "150", "200", "300" };
                        String[] scales = { "1", "1", "1", "1", "2", "3" };
                        Ajustes.poner(c, "gpu_native_scale_pct", pcts[v]);
                        Ajustes.poner(c, "resolution_scale", scales[v]);
                        marcarReinicio();
                    }
                });
                toml("Relación de aspecto", "outrun_aspect_ratio", new String[] { "16:9", "4:3" },
                        new String[] { "0", "1" });
                toml("Sincronización vertical", "vsync", new String[] { "No", "Sí" }, new String[] { "false", "true" });
                toml("Consultas de oclusión (destello solar)", "occlusion_query_enable", new String[] { "No", "Sí" },
                        new String[] { "false", "true" });
                toml("HUD", "outrun_hud", new String[] { "Original", "Nítido", "HD", "Sin HUD" },
                        new String[] { "0", "1", "2", "3" });
                nota("Perfil detectado: " + Ajustes.nombrePerfilDetectado() + ".\n"
                        + "Renderizador: Plume (el nativo del port de PC). La primera carrera traduce los shaders "
                        + "y puede dar tirones; luego quedan guardados.");
                restablecer();
                break;
            case 2:
                fila("Controles táctiles", new String[] { "Sin mando", "Siempre", "Nunca" }, pref("tactiles", 0));
                fila("Dirección", new String[] { "Botones", "Inclinar el móvil" }, pref("direccion", 0));
                fila("Opacidad de los botones", new String[] { "30 %", "45 %", "60 %", "75 %", "90 %" }, new Valor() {
                    public int leer() { return Math.max(0, Math.min(4, (Ajustes.opacidad(c) - 30) / 15)); }
                    public void poner(int v) { Ajustes.prefs(c).edit().putInt("opacidad", 30 + v * 15).apply(); }
                });
                fila("Vibración al tocar", new String[] { "No", "Suave", "Media", "Fuerte" }, pref("vibracion_tactil", 1));
                nota("Teclado físico: W acelera, S frena, A/D giran, Intro = Start, Espacio = Ⓐ.");
                restablecer();
                break;
            case 3:
                fila("Rendimiento sostenido", new String[] { "No", "Sí" }, new Valor() {
                    public int leer() { return Ajustes.rendimientoSostenido(c) ? 1 : 0; }
                    public void poner(int v) { Ajustes.prefs(c).edit().putBoolean("sostenido", v == 1).apply(); }
                });
                nota("Evita bajones por calor en sesiones largas, a cambio de algo menos de potencia máxima.");
                accion("Compartir el registro de la última partida", () -> Errores.compartirUltimaPartida(this));
                nota("Si ves algo raro en la imagen, juega hasta que salga, vuelve aquí y compártelo: lleva "
                        + "el registro del juego y el del sistema, sin nada de tus partidas.");
                restablecer();
                break;
            case 4:
                toml("Tiempo infinito", "gpu_native_test_timer", new String[] { "No", "Sí" },
                        new String[] { "0", "1" });
                fila("Acelerador automático", new String[] { "No", "Sí" }, new Valor() {
                    public int leer() { return Ajustes.prefs(OpcionesActivity.this).getBoolean("truco_gas", false) ? 1 : 0; }
                    public void poner(int v) { Ajustes.prefs(OpcionesActivity.this).edit().putBoolean("truco_gas", v == 1).apply(); }
                });
                fila("Velocidad del juego", new String[] { "0.5x (Lento)", "0.75x", "1x (Normal)", "1.25x", "1.5x", "2x (Turbo)" }, pref("truco_vel", 2));
                nota("Los trucos se desactivan al cerrar el juego y no funcionan en modo online.");
                restablecer();
                break;
            default:
                nota("OutRun Online Arcade · Android Edition · versión " + version() + "\n@Cerebrosolido · KB-retro\n\n"
                        + "Recomp de PC: CaiusCodes (OutRun Online Arcade XBLA PC Recomp)\n"
                        + "ReXGlue: Tom Clay y colaboradores, basado en Xenia\n"
                        + "SDL3\n\nOutRun es una marca de SEGA. Proyecto de fans sin relación con SEGA.");
                break;
        }
        if (filas.getChildCount() > 0) filas.getChildAt(0).requestFocus();
    }

    private Valor pref(final String clave, final int porDefecto) {
        final Context c = this;
        return new Valor() {
            public int leer() { return Ajustes.prefs(c).getInt(clave, porDefecto); }
            public void poner(int v) { Ajustes.prefs(c).edit().putInt(clave, v).apply(); }
        };
    }

    private void toml(String nombre, final String clave, String[] textos, final String[] valores) {
        final Context c = this;
        fila(nombre, textos, new Valor() {
            public int leer() {
                String v = Ajustes.leer(c, clave, valores[0]);
                for (int i = 0; i < valores.length; i++) if (valores[i].equals(v)) return i;
                return 0;
            }
            public void poner(int v) {
                Ajustes.poner(c, clave, valores[v]);
                marcarReinicio();
            }
        });
    }

    private void fila(String nombre, final String[] textos, final Valor valor) {
        LinearLayout f = new LinearLayout(this);
        f.setGravity(Gravity.CENTER_VERTICAL);
        int p = Estilo.dp(this, 10);
        f.setPadding(p * 2, p, p * 2, p);
        f.setBackground(Estilo.fondo(this, Color.argb(120, 40, 30, 72), 12));
        TextView t = Estilo.texto(this, nombre, 15, Estilo.TEXTO, false);
        f.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView v = Estilo.texto(this, "", 15, Estilo.CIAN, true);
        f.addView(v);
        final Runnable pintar = () -> v.setText("◀  " + textos[Math.max(0, Math.min(textos.length - 1, valor.leer()))] + "  ▶");
        pintar.run();
        f.setTag(new Object[] { textos, valor, pintar });
        f.setOnClickListener(view -> cambiar(view, 1));
        Estilo.foco(f, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Estilo.dp(this, 6);
        filas.addView(f, lp);
    }

    private static void cambiar(View fila, int paso) {
        Object tag = fila.getTag();
        if (!(tag instanceof Object[])) return;
        Object[] o = (Object[]) tag;
        String[] textos = (String[]) o[0];
        Valor valor = (Valor) o[1];
        int n = textos.length;
        valor.poner(((valor.leer() + paso) % n + n) % n);
        ((Runnable) o[2]).run();
    }

    private String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    private void accion(String texto, Runnable hacer) {
        android.widget.Button b = Estilo.boton(this, texto, false);
        b.setOnClickListener(v -> hacer.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Estilo.dp(this, 6);
        filas.addView(b, lp);
    }

    private void nota(String texto) {
        TextView t = Estilo.texto(this, texto, 13, Estilo.TENUE, false);
        t.setPadding(Estilo.dp(this, 20), Estilo.dp(this, 8), Estilo.dp(this, 20), Estilo.dp(this, 8));
        filas.addView(t);
    }

    private void restablecer() {
        android.widget.Button b = Estilo.boton(this, "Restablecer esta sección", false);
        b.setOnClickListener(v -> {
            android.content.SharedPreferences.Editor e = Ajustes.prefs(this).edit();
            switch (seccion) {
                case 0:
                    e.remove("musica").remove("vibracion");
                    Ajustes.poner(this, "outrun_audio_initial_volume", "true");
                    marcarReinicio();
                    break;
                case 1:
                    e.remove("renderizador");
                    Ajustes.aplicarPerfilRecomendado(this);
                    marcarReinicio();
                    break;
                case 2: e.remove("tactiles").remove("direccion").remove("opacidad").remove("vibracion_tactil"); break;
                case 3: e.remove("sostenido"); break;
                case 4:
                    e.remove("truco_gas").remove("truco_vel");
                    Ajustes.poner(this, "gpu_native_test_timer", "0");
                    break;
                default: break;
            }
            e.apply();
            mostrar();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Estilo.dp(this, 8);
        filas.addView(b, lp);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean abajo = e.getAction() == KeyEvent.ACTION_DOWN;
        View foco = getCurrentFocus();
        if (k == KeyEvent.KEYCODE_BUTTON_L1 || k == KeyEvent.KEYCODE_BUTTON_R1) {
            if (abajo) {
                seccion = (seccion + (k == KeyEvent.KEYCODE_BUTTON_R1 ? 1 : SECCIONES.length - 1)) % SECCIONES.length;
                mostrar();
            }
            return true;
        }
        if ((k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) && foco != null
                && foco.getTag() instanceof Object[]) {
            if (abajo) cambiar(foco, k == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
            return true;
        }
        if (k == KeyEvent.KEYCODE_BUTTON_A) {
            if (!abajo && foco != null) foco.performClick();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BUTTON_B) {
            if (!abajo) finish();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private void marcarReinicio() {
        necesitaReinicio = true;
        if (barraReinicio != null) barraReinicio.setVisibility(View.VISIBLE);
    }

    private void prepararResultado(boolean reiniciar) {
        android.content.Intent res = new android.content.Intent();
        res.putExtra("reiniciar", reiniciar);
        res.putExtra("vibracion", Ajustes.vibracion(this));
        res.putExtra("tactiles", Ajustes.controlesTactiles(this));
        res.putExtra("direccion", Ajustes.direccion(this));
        res.putExtra("opacidad", Ajustes.opacidad(this));
        res.putExtra("vibracion_tactil", Ajustes.vibracionTactil(this));
        res.putExtra("sostenido", Ajustes.rendimientoSostenido(this));
        setResult(RESULT_OK, res);
    }

    @Override public void finish() {
        if (enJuego) prepararResultado(reiniciarAlSalir);
        super.finish();
    }

    @Override protected void onStart() {
        super.onStart();
        MusicaLanzador.entrar(this);
    }

    @Override protected void onStop() {
        MusicaLanzador.salir();
        super.onStop();
    }

    @Override public void onWindowFocusChanged(boolean tiene) {
        super.onWindowFocusChanged(tiene);
        if (tiene) Estilo.pantallaCompleta(this);
    }
}
