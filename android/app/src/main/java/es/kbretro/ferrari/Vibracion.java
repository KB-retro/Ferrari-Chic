package es.kbretro.ferrari;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.InputDevice;

/** Vibración del juego: al mando si tiene motor; si no, al móvil. Nivel 0-3. */
final class Vibracion {
    private final Context contexto;
    private int nivel;
    private long ultima;

    Vibracion(Context c) { contexto = c.getApplicationContext(); }
    void nivel(int n) { nivel = n; }

    void motores(int izquierda, int derecha) {
        if (nivel <= 0) return;
        int fuerza = Math.max(izquierda, derecha);
        Vibrator v = vibrador();
        if (v == null || !v.hasVibrator()) return;
        if (fuerza == 0) { v.cancel(); return; }
        long ahora = android.os.SystemClock.uptimeMillis();
        if (ahora - ultima < 60) return;
        ultima = ahora;
        float escala = new float[] { 0f, 0.45f, 0.75f, 1f }[Math.min(3, nivel)];
        int amplitud = Math.max(1, Math.min(255, Math.round(fuerza / 65535f * 255f * escala)));
        try {
            VibrationEffect ef = VibrationEffect.createOneShot(120, amplitud);
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(ef, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA));
            } else {
                v.vibrate(ef, new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build());
            }
        } catch (RuntimeException ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private Vibrator vibrador() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || (d.getSources() & InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD) continue;
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                VibratorManager m = d.getVibratorManager();
                if (m.getVibratorIds().length > 0) return m.getDefaultVibrator();
            } else if (d.getVibrator().hasVibrator()) {
                return d.getVibrator();
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            VibratorManager m = (VibratorManager) contexto.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            return m != null ? m.getDefaultVibrator() : null;
        }
        return (Vibrator) contexto.getSystemService(Context.VIBRATOR_SERVICE);
    }
}
