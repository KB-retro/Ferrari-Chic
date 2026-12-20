package es.kbretro.ferrari;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Catálogo oficial de los 12 logros de Xbox 360 (200 G) de OutRun Online Arcade
 *  y lectura del estado guardado por ReXGlue en userdata/achievements/58410968.toml. */
final class Logros {
    static final class Logro {
        final int id;
        final String icono;
        final String titulo;
        final String descripcion;
        final int puntos;

        Logro(int id, String icono, String titulo, String descripcion, int puntos) {
            this.id = id;
            this.icono = icono;
            this.titulo = titulo;
            this.descripcion = descripcion;
            this.puntos = puntos;
        }
    }

    static final Logro[] TODOS = {
            new Logro(17, "Achievement_Technologique.png", "Tecnológico",
                    "Usa el modo de transmisión automática o manual en una partida.", 10),
            new Logro(18, "Achievement_Stick_Shift.png", "Cambio manual",
                    "Completa una partida usando transmisión manual.", 10),
            new Logro(19, "Achievement_Grand_Tour.png", "Gran Turismo",
                    "Completa el modo OutRun llegando a cualquier meta.", 15),
            new Logro(20, "Achievement_Cardiogram.png", "Cardiograma",
                    "Consigue una puntuación total de 1.000.000 o más en Modo Ataque al Corazón.", 15),
            new Logro(21, "Achievement_Millionaires_Club.png", "Club de los millonarios",
                    "Consigue 1.000.000 de puntos o más en el modo OutRun.", 20),
            new Logro(22, "Achievement_Passing_Breeze.png", "Passing Breeze",
                    "Completa el modo Contrarreloj en cualquier ruta.", 20),
            new Logro(23, "Achievement_Risky_Ride.png", "Conducción arriesgada",
                    "Alcanza la máxima velocidad en el modo OutRun.", 20),
            new Logro(24, "Achievement_Gumball_King.png", "Rey de Gumball",
                    "Completa las 15 fases continuas del modo Contrarreloj.", 30),
            new Logro(25, "Achievement_Leader_of_the_pack.png", "Líder de la manada",
                    "Gana una carrera multijugador en línea.", 10),
            new Logro(26, "Achievement_Legend.png", "Leyenda",
                    "Completa 5 partidas multijugador en línea.", 20),
            new Logro(27, "Achievement_Frequent_Flyer.png", "Viajero frecuente",
                    "Completa una partida multijugador en línea.", 10),
            new Logro(28, "Achievement_660_Horses.png", "660 caballos",
                    "Alcanza 300 km/h durante más de 10 segundos.", 20),
    };

    private static final Pattern PATRON = Pattern.compile("^\\[unlocked\\.(\\d+)]\\s*$");

    private Logros() {}

    static Logro buscar(int id) {
        for (Logro l : TODOS) if (l.id == id) return l;
        return null;
    }

    static Set<Integer> desbloqueados(Context c) {
        Set<Integer> res = new HashSet<>();
        File dir = new File(Ajustes.carpeta(c), "userdata/achievements");
        File[] files = dir.listFiles((d, name) -> name.endsWith(".toml"));
        if (files == null) return res;
        for (File f : files) {
            try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                String line;
                while ((line = br.readLine()) != null) {
                    Matcher m = PATRON.matcher(line.trim());
                    if (m.matches()) res.add(Integer.parseInt(m.group(1)));
                }
            } catch (IOException | NumberFormatException ignored) {
            }
        }
        return res;
    }

    static Bitmap iconoBitmap(Context c, Logro l) {
        File f = new File(Ajustes.juego(c), l.icono);
        return f.isFile() ? BitmapFactory.decodeFile(f.getAbsolutePath()) : null;
    }

    static LinearLayout construirPanel(Context c, boolean compacto) {
        LinearLayout panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Estilo.panel(c));
        int p = Estilo.dp(c, compacto ? 12 : 14);
        panel.setPadding(p, p, p, p);

        Set<Integer> ok = desbloqueados(c);
        TextView titulo = Estilo.texto(c,
                "Logros  ·  " + ok.size() + " / " + TODOS.length,
                compacto ? 16 : 17, Estilo.TEXTO, true);
        titulo.setGravity(Gravity.CENTER);
        titulo.setShadowLayer(8, 0, 0, Estilo.MAGENTA);
        panel.addView(titulo);

        ScrollView scroll = new ScrollView(c);
        scroll.setFocusable(false);
        LinearLayout lista = new LinearLayout(c);
        lista.setOrientation(LinearLayout.VERTICAL);
        lista.setClipChildren(false);
        lista.setClipToPadding(false);
        int lp = Estilo.dp(c, compacto ? 8 : 10);
        lista.setPadding(lp, Estilo.dp(c, 6), lp, Estilo.dp(c, 6));
        scroll.addView(lista);

        ColorMatrix bw = new ColorMatrix();
        bw.setSaturation(0f);
        ColorMatrixColorFilter gris = new ColorMatrixColorFilter(bw);

        for (Logro l : TODOS) {
            boolean desbl = ok.contains(l.id);
            LinearLayout fila = new LinearLayout(c);
            fila.setOrientation(LinearLayout.HORIZONTAL);
            fila.setGravity(Gravity.CENTER_VERTICAL);
            int fp = Estilo.dp(c, compacto ? 6 : 8);
            fila.setPadding(fp * 2, fp, fp * 2, fp);
            fila.setBackground(Estilo.fondo(c,
                    desbl ? Color.argb(150, 32, 54, 72) : Color.argb(105, 34, 26, 60), 12));

            ImageView iv = new ImageView(c);
            Bitmap bmp = iconoBitmap(c, l);
            if (bmp != null) iv.setImageBitmap(bmp);
            if (!desbl) {
                iv.setColorFilter(gris);
                iv.setAlpha(0.45f);
            }
            int tam = Estilo.dp(c, compacto ? 36 : 44);
            LinearLayout.LayoutParams lpi = new LinearLayout.LayoutParams(tam, tam);
            lpi.rightMargin = Estilo.dp(c, 10);
            fila.addView(iv, lpi);

            LinearLayout col = new LinearLayout(c);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(Estilo.texto(c, l.titulo, compacto ? 14 : 15, desbl ? Estilo.TEXTO : Estilo.TENUE, true));
            col.addView(Estilo.texto(c, l.descripcion, compacto ? 11 : 12, Estilo.TENUE, false));
            fila.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView estado = Estilo.texto(c, desbl ? "✓ Desbloqueado" : "Bloqueado",
                    compacto ? 12 : 13, desbl ? Estilo.CIAN : Estilo.TENUE, true);
            estado.setPadding(Estilo.dp(c, 10), 0, 0, 0);
            fila.addView(estado);

            Estilo.foco(fila, 12);
            LinearLayout.LayoutParams lpf = new LinearLayout.LayoutParams(-1, -2);
            lpf.bottomMargin = Estilo.dp(c, compacto ? 5 : 6);
            lista.addView(fila, lpf);
        }

        LinearLayout.LayoutParams lps = new LinearLayout.LayoutParams(-1, 0, 1f);
        lps.topMargin = Estilo.dp(c, compacto ? 6 : 10);
        panel.addView(scroll, lps);

        TextView ayuda = Estilo.texto(c, "▲ ▼ desplazar  ·  Ⓑ volver", compacto ? 11 : 12, Estilo.TENUE, false);
        ayuda.setGravity(Gravity.CENTER);
        ayuda.setPadding(0, Estilo.dp(c, 4), 0, 0);
        panel.addView(ayuda);
        panel.setTag(lista);
        return panel;
    }

    static AlertDialog mostrarDialogo(JuegoActivity act, Runnable alVolver) {
        LinearLayout panel = construirPanel(act, true);
        AlertDialog d = new AlertDialog.Builder(act).setView(panel).create();
        d.setOnDismissListener(x -> {
            Estilo.pantallaCompleta(act);
            if (alVolver != null) alVolver.run();
        });
        d.setOnKeyListener((dlg, keyCode, e) -> {
            if ((keyCode == KeyEvent.KEYCODE_BUTTON_B || keyCode == KeyEvent.KEYCODE_BACK)
                    && e.getAction() == KeyEvent.ACTION_UP) {
                d.dismiss();
                return true;
            }
            return false;
        });
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        if (w != null) {
            android.graphics.Rect r = act.getWindowManager().getMaximumWindowMetrics().getBounds();
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = Math.min((int) (r.width() * 0.84f), Estilo.dp(act, 580));
            lp.height = Math.min((int) (r.height() * 0.86f), Estilo.dp(act, 420));
            w.setAttributes(lp);
        }
        Object tag = panel.getTag();
        if (tag instanceof LinearLayout && ((LinearLayout) tag).getChildCount() > 0) {
            ((LinearLayout) tag).getChildAt(0).requestFocus();
        }
        return d;
    }
}
