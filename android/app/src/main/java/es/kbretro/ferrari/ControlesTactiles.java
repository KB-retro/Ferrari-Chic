package es.kbretro.ferrari;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/** Controles táctiles de carrera, dibujados encima del juego:
 *  izquierda ◀ ▶ (o inclinar el móvil), a la derecha ACELERAR y FRENO (gatillos),
 *  y Ⓐ (cambio / aceptar), Ⓑ (atrás), START y LB/RB arriba. Multitáctil.
 *  El estado va al juego por Nativo.tactil como un mando de Xbox 360 más. */
final class ControlesTactiles extends View implements SensorEventListener {
    private static final int IZQ = 0, DER = 1, GAS = 2, FRENO = 3, A = 4, B = 5, START = 6, LB = 7, RB = 8, N = 9;
    private static final String[] ETIQUETA = { "◀", "▶", "GAS", "FRENO", "Ⓐ", "Ⓑ", "START", "LB", "RB" };
    private static final int[] COLOR = { Estilo.CIAN, Estilo.CIAN, Color.rgb(80, 230, 120), Estilo.MAGENTA,
            Estilo.NARANJA, Estilo.NARANJA, Estilo.TEXTO, Estilo.TENUE, Estilo.TENUE };

    private final RectF[] zona = new RectF[N];
    private final int[] dedo = new int[N];
    private final Paint relleno = new Paint(Paint.ANTI_ALIAS_FLAG), borde = new Paint(Paint.ANTI_ALIAS_FLAG),
            letra = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float inclinacion;
    private boolean inclinar, visible = true, activo = true;
    private int vibrarNivel;
    private SensorManager sensores;

    ControlesTactiles(Context c) {
        super(c);
        for (int i = 0; i < N; i++) { zona[i] = new RectF(); dedo[i] = -1; }
        borde.setStyle(Paint.Style.STROKE);
        borde.setStrokeWidth(Estilo.dp(c, 2.5f));
        letra.setTextAlign(Paint.Align.CENTER);
        letra.setFakeBoldText(true);
        letra.setColor(Estilo.TEXTO);
        leerAjustes();
    }

    void leerAjustes() {
        Context c = getContext();
        inclinar = Ajustes.direccion(c) == 1;
        vibrarNivel = Ajustes.vibracionTactil(c);
        setAlpha(Ajustes.opacidad(c) / 100f);
        if (sensores == null) sensores = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        invalidate();
    }

    void mostrar(boolean si) {
        visible = si;
        if (!si) soltarTodo();
        invalidate();
    }

    boolean visible() { return visible; }

    void reanudar() {
        activo = true;
        if (inclinar && sensores != null) {
            Sensor s = sensores.getDefaultSensor(Sensor.TYPE_GRAVITY);
            if (s == null) s = sensores.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (s != null) sensores.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    void pausar() {
        activo = false;
        if (sensores != null) sensores.unregisterListener(this);
        soltarTodo();
    }

    void soltarTodo() {
        for (int i = 0; i < N; i++) dedo[i] = -1;
        enviar();
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        float u = Math.min(w, h) / 6f;                 // tamaño base de un botón
        float m = u * 0.25f;
        zona[IZQ].set(m, h - m - u * 1.4f, m + u * 1.4f, h - m);
        zona[DER].set(m * 2 + u * 1.4f, h - m - u * 1.4f, m * 2 + u * 2.8f, h - m);
        zona[GAS].set(w - m - u * 1.5f, h - m - u * 2.1f, w - m, h - m);
        zona[FRENO].set(w - m * 2 - u * 2.9f, h - m - u * 1.3f, w - m * 2 - u * 1.5f, h - m);
        zona[A].set(w - m - u * 1.0f, h - m * 2 - u * 3.2f, w - m, h - m * 2 - u * 2.2f);
        zona[B].set(w - m * 2 - u * 2.0f, h - m * 2 - u * 2.6f, w - m * 2 - u * 1.0f, h - m * 2 - u * 1.6f);
        zona[START].set(w / 2f - u * 0.7f, m, w / 2f + u * 0.7f, m + u * 0.5f);
        zona[LB].set(m, m, m + u * 1.1f, m + u * 0.55f);
        zona[RB].set(w - m - u * 1.1f, m, w - m, m + u * 0.55f);
        letra.setTextSize(u * 0.3f);
    }

    @Override protected void onDraw(Canvas c) {
        if (!visible) return;
        for (int i = 0; i < N; i++) {
            if (inclinar && (i == IZQ || i == DER)) continue;
            RectF r = zona[i];
            float radio = Math.min(r.width(), r.height()) / 2f;
            boolean pulsado = dedo[i] >= 0;
            relleno.setColor(pulsado ? Color.argb(170, Color.red(COLOR[i]), Color.green(COLOR[i]), Color.blue(COLOR[i]))
                    : Color.argb(110, 12, 10, 26));
            borde.setColor(COLOR[i]);
            c.drawRoundRect(r, radio, radio, relleno);
            c.drawRoundRect(r, radio, radio, borde);
            c.drawText(ETIQUETA[i], r.centerX(), r.centerY() - (letra.descent() + letra.ascent()) / 2, letra);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!visible || !activo) return false;
        int accion = e.getActionMasked();
        int indice = e.getActionIndex();
        boolean cambio = false;
        // Un toque fuera de los botones va al juego (SDL lo convierte en ratón: los menús del
        // port de PC se pueden tocar directamente).
        if (accion == MotionEvent.ACTION_DOWN && zonaEn(e.getX(), e.getY()) < 0) return false;
        if (accion == MotionEvent.ACTION_DOWN || accion == MotionEvent.ACTION_POINTER_DOWN) {
            int id = e.getPointerId(indice);
            int z = zonaEn(e.getX(indice), e.getY(indice));
            if (z >= 0) {
                dedo[z] = id; cambio = true;
                if (vibrarNivel > 0) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }
        } else if (accion == MotionEvent.ACTION_MOVE) {
            // Deslizar entre ◀ y ▶ o entre GAS y FRENO cambia de botón sin levantar el dedo.
            for (int p = 0; p < e.getPointerCount(); p++) {
                int id = e.getPointerId(p);
                int z = zonaEn(e.getX(p), e.getY(p));
                for (int i = 0; i < N; i++) {
                    if (dedo[i] == id && z != i && z >= 0 && grupo(i) == grupo(z) && grupo(i) > 0) {
                        dedo[i] = -1; dedo[z] = id; cambio = true;
                    }
                }
            }
        } else if (accion == MotionEvent.ACTION_UP || accion == MotionEvent.ACTION_POINTER_UP
                || accion == MotionEvent.ACTION_CANCEL) {
            int id = accion == MotionEvent.ACTION_CANCEL ? -2 : e.getPointerId(indice);
            for (int i = 0; i < N; i++) if (dedo[i] >= 0 && (id == -2 || dedo[i] == id)) { dedo[i] = -1; cambio = true; }
        }
        if (cambio) { enviar(); invalidate(); }
        return true;
    }

    private static int grupo(int z) {
        return z == IZQ || z == DER ? 1 : z == GAS || z == FRENO ? 2 : 0;
    }

    private int zonaEn(float x, float y) {
        float margen = Estilo.dp(getContext(), 10);
        for (int i = 0; i < N; i++) {
            if (inclinar && (i == IZQ || i == DER)) continue;
            RectF r = zona[i];
            if (x >= r.left - margen && x <= r.right + margen && y >= r.top - margen && y <= r.bottom + margen) return i;
        }
        return -1;
    }

    private void enviar() {
        int botones = 0;
        if (dedo[A] >= 0) botones |= Nativo.A;
        if (dedo[B] >= 0) botones |= Nativo.B;
        if (dedo[START] >= 0) botones |= Nativo.START;
        if (dedo[LB] >= 0) botones |= Nativo.LB;
        if (dedo[RB] >= 0) botones |= Nativo.RB;
        float direccion = inclinar ? inclinacion : (dedo[DER] >= 0 ? 1f : 0f) - (dedo[IZQ] >= 0 ? 1f : 0f);
        // En los menús ◀ ▶ también mueven la cruceta.
        if (!inclinar && dedo[IZQ] >= 0) botones |= Nativo.IZQUIERDA;
        if (!inclinar && dedo[DER] >= 0) botones |= Nativo.DERECHA;
        try {
            Nativo.tactil(botones, direccion, dedo[GAS] >= 0 ? 1f : 0f, dedo[FRENO] >= 0 ? 1f : 0f);
        } catch (UnsatisfiedLinkError ignored) {
        }
    }

    @Override public void onSensorChanged(SensorEvent ev) {
        // Móvil en horizontal: el eje Y del sensor es la inclinación de volante.
        int rotacion = getDisplay() != null ? getDisplay().getRotation() : 1;
        float y = ev.values[1] / SensorManager.GRAVITY_EARTH;
        if (rotacion == android.view.Surface.ROTATION_270) y = -y;
        float zonaMuerta = 0.06f;
        float v = Math.abs(y) < zonaMuerta ? 0f : (y - Math.signum(y) * zonaMuerta) / 0.45f;
        v = Math.max(-1f, Math.min(1f, v));
        if (Math.abs(v - inclinacion) > 0.01f) { inclinacion = v; enviar(); }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) {}
}
