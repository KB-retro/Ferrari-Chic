package es.kbretro.ferrari;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Set;

/** Pantalla de logros de Xbox 360 (12 logros · 200 G). */
public final class LogrosActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout raiz = new FrameLayout(this);
        ImageView fondo = new ImageView(this);
        fondo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fondo.setImageResource(getResources().getIdentifier("fondo_panoramico", "drawable", getPackageName()));
        fondo.setAlpha(0.35f);
        raiz.setBackgroundColor(Estilo.FONDO);
        raiz.addView(fondo, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(Estilo.panel(this));
        int p = Estilo.dp(this, 14);
        panel.setPadding(p, p, p, p);

        Set<Integer> ok = Logros.desbloqueados(this);
        int puntos = 0;
        for (Logros.Logro l : Logros.TODOS) if (ok.contains(l.id)) puntos += l.puntos;

        TextView titulo = Estilo.texto(this,
                "Logros de Xbox 360  ·  " + ok.size() + " / " + Logros.TODOS.length + "  (" + puntos + " / 200 G)",
                17, Estilo.TEXTO, true);
        titulo.setGravity(Gravity.CENTER);
        titulo.setShadowLayer(8, 0, 0, Estilo.MAGENTA);
        panel.addView(titulo);

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        LinearLayout lista = new LinearLayout(this);
        lista.setOrientation(LinearLayout.VERTICAL);
        lista.setClipChildren(false);
        lista.setClipToPadding(false);
        int lp = Estilo.dp(this, 10);
        lista.setPadding(lp, Estilo.dp(this, 6), lp, Estilo.dp(this, 6));
        scroll.addView(lista);

        ColorMatrix bw = new ColorMatrix();
        bw.setSaturation(0f);
        ColorMatrixColorFilter gris = new ColorMatrixColorFilter(bw);

        for (Logros.Logro l : Logros.TODOS) {
            boolean desbl = ok.contains(l.id);
            LinearLayout fila = new LinearLayout(this);
            fila.setOrientation(LinearLayout.HORIZONTAL);
            fila.setGravity(Gravity.CENTER_VERTICAL);
            int fp = Estilo.dp(this, 8);
            fila.setPadding(fp * 2, fp, fp * 2, fp);
            fila.setBackground(Estilo.fondo(this,
                    desbl ? Color.argb(150, 32, 54, 72) : Color.argb(105, 34, 26, 60), 12));

            ImageView iv = new ImageView(this);
            Bitmap bmp = Logros.iconoBitmap(this, l);
            if (bmp != null) iv.setImageBitmap(bmp);
            if (!desbl) {
                iv.setColorFilter(gris);
                iv.setAlpha(0.45f);
            }
            int tam = Estilo.dp(this, 44);
            LinearLayout.LayoutParams lpi = new LinearLayout.LayoutParams(tam, tam);
            lpi.rightMargin = Estilo.dp(this, 12);
            fila.addView(iv, lpi);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(Estilo.texto(this, l.titulo, 15, desbl ? Estilo.TEXTO : Estilo.TENUE, true));
            col.addView(Estilo.texto(this, l.descripcion, 12, Estilo.TENUE, false));
            fila.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));

            TextView estado = Estilo.texto(this,
                    (desbl ? "✓ " : "") + l.puntos + " G", 14,
                    desbl ? Estilo.CIAN : Estilo.TENUE, true);
            estado.setPadding(Estilo.dp(this, 10), 0, 0, 0);
            fila.addView(estado);

            Estilo.foco(fila, 12);
            LinearLayout.LayoutParams lpf = new LinearLayout.LayoutParams(-1, -2);
            lpf.bottomMargin = Estilo.dp(this, 6);
            lista.addView(fila, lpf);
        }

        LinearLayout.LayoutParams lps = new LinearLayout.LayoutParams(-1, 0, 1f);
        lps.topMargin = Estilo.dp(this, 10);
        panel.addView(scroll, lps);

        TextView ayuda = Estilo.texto(this, "▲ ▼ desplazar  ·  Ⓑ volver", 12, Estilo.TENUE, false);
        ayuda.setGravity(Gravity.CENTER);
        ayuda.setPadding(0, Estilo.dp(this, 6), 0, 0);
        panel.addView(ayuda);

        FrameLayout.LayoutParams lpRaiz = new FrameLayout.LayoutParams(-1, -1);
        int m = Estilo.dp(this, 22);
        lpRaiz.setMargins(m * 2, m, m * 2, m);
        raiz.addView(panel, lpRaiz);
        setContentView(raiz);
        Estilo.pantallaCompleta(this);
        if (lista.getChildCount() > 0) lista.getChildAt(0).requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_B && e.getAction() == KeyEvent.ACTION_UP) {
            finish();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override public void onWindowFocusChanged(boolean tiene) {
        super.onWindowFocusChanged(tiene);
        if (tiene) Estilo.pantallaCompleta(this);
    }
}
