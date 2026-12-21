package es.kbretro.ferrari;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Ajustes compactos dentro de la partida: los cambios en vivo se aplican al instante
 *  mediante Nativo.ajustar y solo se avisa de reiniciar en los que realmente lo exigen. */
final class AjustesRapidos {
    private static final String[] SECCIONES = { "Juego", "Imagen", "Controles", "Rendimiento", "Trucos" };

    private interface Valor { int leer(); void poner(int v); }

    private final JuegoActivity act;
    private final Runnable alVolver;
    private int seccion;
    private LinearLayout pestanas, filas, barraReinicio;
    private AlertDialog dialogo;

    private AjustesRapidos(JuegoActivity act, Runnable alVolver) {
        this.act = act;
        this.alVolver = alVolver;
    }

    static AlertDialog mostrar(JuegoActivity act, Runnable alVolver) {
        return new AjustesRapidos(act, alVolver).abrir();
    }

    private AlertDialog abrir() {
        LinearLayout panel = new LinearLayout(act);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Estilo.panel(act));
        int p = Estilo.dp(act, 12);
        panel.setPadding(p, p, p, p);

        pestanas = new LinearLayout(act);
        pestanas.setGravity(Gravity.CENTER_HORIZONTAL);
        pestanas.setClipChildren(false);
        pestanas.setClipToPadding(false);
        pestanas.setPadding(0, Estilo.dp(act, 4), 0, Estilo.dp(act, 4));
        panel.addView(pestanas);

        ScrollView desplazar = new ScrollView(act);
        desplazar.setFocusable(false);
        filas = new LinearLayout(act);
        filas.setOrientation(LinearLayout.VERTICAL);
        filas.setClipChildren(false);
        filas.setClipToPadding(false);
        int fp = Estilo.dp(act, 8);
        filas.setPadding(fp, Estilo.dp(act, 4), fp, Estilo.dp(act, 4));
        desplazar.addView(filas);
        LinearLayout.LayoutParams lpd = new LinearLayout.LayoutParams(-1, 0, 1f);
        lpd.topMargin = Estilo.dp(act, 6);
        panel.addView(desplazar, lpd);

        barraReinicio = new LinearLayout(act);
        barraReinicio.setOrientation(LinearLayout.HORIZONTAL);
        barraReinicio.setGravity(Gravity.CENTER_VERTICAL);
        barraReinicio.setBackground(Estilo.fondo(act, Color.argb(170, 90, 40, 20), 10));
        int bp = Estilo.dp(act, 6);
        barraReinicio.setPadding(bp * 2, bp, bp, bp);
        TextView aviso = Estilo.texto(act, "⚠ Este ajuste requiere reiniciar el juego.", 12, Estilo.NARANJA, true);
        barraReinicio.addView(aviso, new LinearLayout.LayoutParams(0, -2, 1f));
        Button btnR = Estilo.boton(act, "↻ Reiniciar", true);
        btnR.setOnClickListener(v -> {
            if (dialogo != null) {
                dialogo.setOnDismissListener(null);
                dialogo.dismiss();
            }
            act.reiniciarJuego();
        });
        barraReinicio.addView(btnR);
        barraReinicio.setVisibility(View.GONE);
        LinearLayout.LayoutParams lpb = new LinearLayout.LayoutParams(-1, -2);
        lpb.topMargin = Estilo.dp(act, 6);
        panel.addView(barraReinicio, lpb);

        TextView ayuda = Estilo.texto(act, "Ⓐ / ◀ ▶ cambiar  ·  L1 / R1 sección  ·  Ⓑ volver", 11, Estilo.TENUE, false);
        ayuda.setGravity(Gravity.CENTER);
        ayuda.setPadding(0, Estilo.dp(act, 4), 0, 0);
        panel.addView(ayuda);

        dialogo = new AlertDialog.Builder(act).setView(panel).create();
        dialogo.setOnDismissListener(d -> {
            Estilo.pantallaCompleta(act);
            if (alVolver != null) alVolver.run();
        });
        dialogo.setOnKeyListener((d, keyCode, e) -> manejarTecla(e));
        Window w = dialogo.getWindow();
        if (w != null) w.setBackgroundDrawableResource(android.R.color.transparent);
        dialogo.show();
        if (w != null) {
            android.graphics.Rect r = act.getWindowManager().getMaximumWindowMetrics().getBounds();
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = Math.min((int) (r.width() * 0.84f), Estilo.dp(act, 580));
            lp.height = Math.min((int) (r.height() * 0.86f), Estilo.dp(act, 420));
            w.setAttributes(lp);
        }
        mostrar();
        return dialogo;
    }

    private void mostrar() {
        pestanas.removeAllViews();
        for (int i = 0; i < SECCIONES.length; i++) {
            final int n = i;
            TextView t = Estilo.texto(act, SECCIONES[i], 14, i == seccion ? Estilo.TEXTO : Estilo.TENUE, true);
            t.setPadding(Estilo.dp(act, 10), Estilo.dp(act, 5), Estilo.dp(act, 10), Estilo.dp(act, 5));
            if (i == seccion) t.setBackground(Estilo.fondo(act, Color.argb(160, 255, 64, 160), 12));
            t.setOnClickListener(v -> { seccion = n; mostrar(); });
            Estilo.foco(t, 12);
            pestanas.addView(t);
        }
        filas.removeAllViews();
        Context c = act;
        switch (seccion) {
            case 0:
                toml("Contador de FPS", "show_fps", new String[] { "No", "Sí" },
                        new String[] { "false", "true" }, false);
                fila("Vibración del juego", new String[] { "No", "Suave", "Media", "Fuerte" }, new Valor() {
                    public int leer() { return Ajustes.vibracion(c); }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putInt("vibracion", v).apply();
                        if (Nativo.vibracion != null) Nativo.vibracion.nivel(v);
                    }
                });
                toml("Volumen inicial corregido", "outrun_audio_initial_volume", new String[] { "No", "Sí" },
                        new String[] { "false", "true" }, true);
                break;
            case 1:
                toml("HUD", "outrun_hud", new String[] { "Original", "Nítido", "HD", "Sin HUD" },
                        new String[] { "0", "1", "2", "3" }, false);
                fila("Escala de resolución",
                        new String[] { "0.5x", "0.75x", "1x", "1.5x (1080p)", "2x", "3x" }, new Valor() {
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
                        // El renderizador fija el tamaño de sus imágenes al empezar: al reiniciar.
                        String[] pcts = { "50", "75", "100", "150", "200", "300" };
                        String[] scales = { "1", "1", "1", "1", "2", "3" };
                        Ajustes.poner(c, "gpu_native_scale_pct", pcts[v]);
                        Ajustes.poner(c, "resolution_scale", scales[v]);
                        barraReinicio.setVisibility(View.VISIBLE);
                    }
                });
                // El juego elige su modo de vídeo (1280x720 o 1024x768) al arrancar: al reiniciar.
                toml("Relación de aspecto", "outrun_aspect_ratio", new String[] { "16:9", "4:3" },
                        new String[] { "0", "1" }, true);
                toml("Filtro de imagen", "outrun_present_filter",
                        new String[] { "No", "Nitidez (CAS)", "AMD FSR 1" }, new String[] { "0", "1", "2" }, false);
                toml("Antialiasing (MSAA)", "gpu_native_msaa", new String[] { "No", "2x", "4x", "8x" },
                        new String[] { "1", "2", "4", "8" }, false);
                toml("Filtro de texturas", "gpu_native_texture_filtering",
                        new String[] { "No", "Aniso 2x", "Aniso 4x", "Aniso 8x", "Aniso 16x" },
                        new String[] { "0", "1", "2", "3", "4" }, false);
                fila("Fotogramas por segundo",
                        new String[] { "60", "90 (interc.)", "120 (interc.)", "Pantalla" }, new Valor() {
                    public int leer() {
                        String v = Ajustes.leer(c, "outrun_frame_rate", "60");
                        if (v.equals("90")) return 1;
                        if (v.equals("120")) return 2;
                        if (v.equals("1")) return 3;
                        return 0;
                    }
                    public void poner(int v) {
                        String[] vals = { "60", "90", "120", "1" };
                        Ajustes.poner(c, "outrun_frame_rate", vals[v]);
                        Nativo.ajustar("outrun_frame_rate", vals[v]);
                        act.elegirFrecuencia();
                    }
                });
                toml("Sincronización vertical", "vsync", new String[] { "No", "Sí" },
                        new String[] { "false", "true" }, true);
                toml("Consultas de oclusión", "occlusion_query_enable", new String[] { "No", "Sí" },
                        new String[] { "false", "true" }, true);
                break;
            case 2:
                fila("Controles táctiles", new String[] { "Sin mando", "Siempre", "Nunca" }, new Valor() {
                    public int leer() { return Ajustes.controlesTactiles(c); }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putInt("tactiles", v).apply();
                        act.aplicarTactilesEnVivo();
                    }
                });
                fila("Dirección", new String[] { "Botones", "Inclinar móvil" }, new Valor() {
                    public int leer() { return Ajustes.direccion(c); }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putInt("direccion", v).apply();
                        act.aplicarTactilesEnVivo();
                    }
                });
                fila("Opacidad botones", new String[] { "30 %", "45 %", "60 %", "75 %", "90 %" }, new Valor() {
                    public int leer() { return Math.max(0, Math.min(4, (Ajustes.opacidad(c) - 30) / 15)); }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putInt("opacidad", 30 + v * 15).apply();
                        act.aplicarTactilesEnVivo();
                    }
                });
                fila("Vibración al tocar", new String[] { "No", "Suave", "Media", "Fuerte" }, new Valor() {
                    public int leer() { return Ajustes.vibracionTactil(c); }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putInt("vibracion_tactil", v).apply();
                        act.aplicarTactilesEnVivo();
                    }
                });
                break;
            case 3:
                fila("Rendimiento sostenido", new String[] { "No", "Sí" }, new Valor() {
                    public int leer() { return Ajustes.rendimientoSostenido(c) ? 1 : 0; }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putBoolean("sostenido", v == 1).apply();
                        try { act.getWindow().setSustainedPerformanceMode(v == 1); }
                        catch (RuntimeException ignored) { }
                    }
                });
                break;
            default:
                toml("Tiempo infinito", "gpu_native_test_timer", new String[] { "No", "Sí" },
                        new String[] { "0", "1" }, false);
                fila("Acelerador automático", new String[] { "No", "Sí" }, new Valor() {
                    public int leer() { return Ajustes.prefs(c).getBoolean("truco_gas", false) ? 1 : 0; }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putBoolean("truco_gas", v == 1).apply();
                        Nativo.ajustar("outrun_cheat_gas", v == 1 ? "true" : "false");
                    }
                });
                fila("Velocidad del juego", new String[] { "0.5x (Lento)", "0.75x", "1x (Normal)", "1.25x", "1.5x", "2x (Turbo)" }, new Valor() {
                    public int leer() { return Ajustes.prefs(c).getInt("truco_vel", 2); }
                    public void poner(int v) {
                        Ajustes.prefs(c).edit().putInt("truco_vel", v).apply();
                        String[] s = { "0.5", "0.75", "1.0", "1.25", "1.5", "2.0" };
                        Nativo.ajustar("outrun_cheat_speed", s[v]);
                    }
                });
                break;
        }
        if (filas.getChildCount() > 0) filas.getChildAt(0).requestFocus();
    }

    private void toml(String nombre, final String clave, String[] textos, final String[] valores,
                      final boolean requiereReinicio) {
        final Context c = act;
        fila(nombre, textos, new Valor() {
            public int leer() {
                String v = Ajustes.leer(c, clave, valores[0]);
                for (int i = 0; i < valores.length; i++) if (valores[i].equals(v)) return i;
                return 0;
            }
            public void poner(int v) {
                Ajustes.poner(c, clave, valores[v]);
                if (requiereReinicio) {
                    barraReinicio.setVisibility(View.VISIBLE);
                } else {
                    Nativo.ajustar(clave, valores[v]);
                }
            }
        });
    }

    private void fila(String nombre, final String[] textos, final Valor valor) {
        LinearLayout f = new LinearLayout(act);
        f.setGravity(Gravity.CENTER_VERTICAL);
        int p = Estilo.dp(act, 8);
        f.setPadding(p * 2, p, p * 2, p);
        f.setBackground(Estilo.fondo(act, Color.argb(120, 40, 30, 72), 10));
        TextView t = Estilo.texto(act, nombre, 14, Estilo.TEXTO, false);
        f.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        final TextView v = Estilo.texto(act, "", 14, Estilo.CIAN, true);
        f.addView(v);
        final Runnable pintar = () -> v.setText("◀  " + textos[Math.max(0, Math.min(textos.length - 1, valor.leer()))] + "  ▶");
        pintar.run();
        f.setTag(new Object[] { textos, valor, pintar });
        f.setOnClickListener(view -> cambiar(view, 1));
        Estilo.foco(f, 10);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Estilo.dp(act, 5);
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

    private boolean manejarTecla(KeyEvent e) {
        int k = e.getKeyCode();
        boolean abajo = e.getAction() == KeyEvent.ACTION_DOWN;
        View foco = dialogo != null && dialogo.getWindow() != null ? dialogo.getWindow().getCurrentFocus() : null;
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
        if (k == KeyEvent.KEYCODE_BUTTON_B || k == KeyEvent.KEYCODE_BACK) {
            if (!abajo && dialogo != null) dialogo.dismiss();
            return true;
        }
        return false;
    }
}
