package es.kbretro.ferrari;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

/** Pantalla de logros desde el lanzador. */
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

        LinearLayout panel = Logros.construirPanel(this, false);
        FrameLayout.LayoutParams lpRaiz = new FrameLayout.LayoutParams(-1, -1);
        int m = Estilo.dp(this, 22);
        lpRaiz.setMargins(m * 2, m, m * 2, m);
        raiz.addView(panel, lpRaiz);
        setContentView(raiz);
        Estilo.pantallaCompleta(this);
        Object tag = panel.getTag();
        if (tag instanceof LinearLayout && ((LinearLayout) tag).getChildCount() > 0) {
            ((LinearLayout) tag).getChildAt(0).requestFocus();
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BUTTON_B && e.getAction() == KeyEvent.ACTION_UP) {
            finish();
            return true;
        }
        return super.dispatchKeyEvent(e);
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
