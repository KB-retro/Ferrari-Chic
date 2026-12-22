package es.kbretro.ferrari;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.util.TypedValue;
import android.view.InputDevice;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

/** Aspecto común del lanzador, las opciones y el menú rápido: neón de atardecer,
 *  como los iconos del lanzador (magenta, cian y naranja sobre azul noche). */
final class Estilo {
    private Estilo() {}

    static final int FONDO = Color.rgb(12, 10, 26), PANEL = Color.argb(225, 18, 14, 38),
            CONTROL = Color.rgb(40, 30, 72), MAGENTA = Color.rgb(255, 64, 160),
            CIAN = Color.rgb(64, 220, 255), NARANJA = Color.rgb(255, 156, 64),
            TEXTO = Color.rgb(246, 240, 255), TENUE = Color.rgb(176, 166, 204);

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    static GradientDrawable fondo(Context c, int color, float radio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radio));
        return g;
    }

    /** Panel con borde de neón magenta. */
    static GradientDrawable panel(Context c) {
        GradientDrawable g = fondo(c, PANEL, 18);
        g.setStroke(dp(c, 2), Color.argb(200, 255, 64, 160));
        return g;
    }

    static TextView texto(Context c, CharSequence s, float sp, int color, boolean negrita) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (negrita) t.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        return t;
    }

    static Button boton(Context c, CharSequence s, boolean principal) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, principal ? 18 : 15);
        b.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC));
        b.setTextColor(TEXTO);
        if (principal) {
            GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { MAGENTA, NARANJA });
            g.setCornerRadius(dp(c, 14));
            b.setBackground(g);
        } else {
            b.setBackground(fondo(c, CONTROL, 14));
        }
        b.setStateListAnimator(null);
        b.setPadding(dp(c, 18), dp(c, 10), dp(c, 18), dp(c, 10));
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        foco(b, 14);
        return b;
    }

    /** Selección con mando: borde brillante cian encima de la vista. */
    static void foco(View v, float radio) {
        Context c = v.getContext();
        v.setFocusable(true);
        v.setDefaultFocusHighlightEnabled(false);
        final GradientDrawable borde = new GradientDrawable();
        borde.setColor(Color.TRANSPARENT);
        borde.setCornerRadius(dp(c, radio));
        borde.setStroke(dp(c, 2.5f), CIAN);
        v.setOnFocusChangeListener((view, tiene) -> {
            view.setForeground(tiene ? borde : null);
            view.animate().scaleX(tiene ? 1.02f : 1f).scaleY(tiene ? 1.02f : 1f).setDuration(110).start();
        });
    }

    /** ¿Hay un mando conectado? */
    static boolean hayMando() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual()) continue;   // las consolas Android (Retroid, AYN…) llevan el mando integrado
            int src = d.getSources();
            // Un mando de verdad tiene botones de mando Y palancas (ejes X/Y); el lector de
            // huellas o los botones de algunos móviles se anuncian como «gamepad» sin ejes.
            if ((src & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
                    && (src & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                    && d.getMotionRange(android.view.MotionEvent.AXIS_X) != null
                    && d.getMotionRange(android.view.MotionEvent.AXIS_Y) != null) return true;
        }
        return false;
    }

    static void sinHaloFoco(View v) {
        if (v == null) return;
        v.setDefaultFocusHighlightEnabled(false);
        if (v instanceof android.view.ViewGroup g) {
            for (int i = 0; i < g.getChildCount(); i++) sinHaloFoco(g.getChildAt(i));
        }
    }

    /** Pantalla completa, sin barras del sistema y siempre en horizontal. */
    static void pantallaCompleta(android.app.Activity a) {
        a.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        android.view.Window w = a.getWindow();
        sinHaloFoco(w.getDecorView());
        w.setDecorFitsSystemWindows(false);
        android.view.WindowInsetsController c = w.getInsetsController();
        if (c != null) {
            c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(android.view.WindowInsets.Type.systemBars());
        }
    }
}
