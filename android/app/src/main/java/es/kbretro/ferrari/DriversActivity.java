package es.kbretro.ferrari;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;

/** Drivers: un driver de GPU personalizado (Adreno: Turnip o uno de Qualcomm más nuevo; Mali: PanVK
 *  o MaliSX2), elegido con el explorador de archivos de Android, o quitar el que haya para volver al
 *  del sistema. El juego lo usa la próxima vez que se abre (Drivers, native/ferrari_android.cpp). */
public final class DriversActivity extends Activity {
    private static final int CARGAR = 1;
    private TextView info;
    private Button cargar, eliminar;
    private boolean instalando;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        FrameLayout raiz = new FrameLayout(this);
        raiz.setBackgroundColor(Estilo.FONDO);
        ImageView fondo = new ImageView(this);
        fondo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        fondo.setImageResource(getResources().getIdentifier("fondo_panoramico", "drawable", getPackageName()));
        fondo.setAlpha(0.35f);
        raiz.addView(fondo, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setClipChildren(false);
        panel.setClipToPadding(false);
        panel.setBackground(Estilo.panel(this));
        int p = Estilo.dp(this, 20);
        panel.setPadding(p, p, p, p);
        TextView titulo = Estilo.texto(this, "Drivers", 22, Estilo.TEXTO, true);
        titulo.setShadowLayer(8, 0, 0, Estilo.MAGENTA);
        panel.addView(titulo);
        info = Estilo.texto(this, "", 14, Estilo.TENUE, false);
        info.setGravity(Gravity.CENTER);
        info.setPadding(0, p / 2, 0, p / 2);
        // Del ancho de la nota: la descripción de un driver puede ser larga.
        panel.addView(info, new LinearLayout.LayoutParams(Estilo.dp(this, 340), -2));
        cargar = Estilo.boton(this, "Cargar driver (.zip)", true);
        cargar.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), CARGAR));
        eliminar = Estilo.boton(this, "Eliminar driver", false);
        eliminar.setOnClickListener(v -> confirmarEliminar());
        Button volver = Estilo.boton(this, "✕ Volver", false);
        volver.setOnClickListener(v -> finish());
        for (Button x : new Button[] { cargar, eliminar, volver }) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Estilo.dp(this, 280), -2);
            lp.topMargin = Estilo.dp(this, 10);
            panel.addView(x, lp);
        }
        TextView nota = Estilo.texto(this, "Drivers de Vulkan en formato libadrenotools (.zip con meta.json, "
                + "o la .so), para Adreno o Mali. Se usa al abrir el juego; si no vale para tu GPU, el juego usa "
                + "el del sistema, y si va mal, elimínalo aquí.", 12, Estilo.TENUE, false);
        nota.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lpNota = new LinearLayout.LayoutParams(Estilo.dp(this, 340), -2);
        lpNota.topMargin = Estilo.dp(this, 14);
        panel.addView(nota, lpNota);
        // En pantallas bajas (720p en horizontal) no cabe entero: se desplaza (y sigue al foco del mando).
        ScrollView desplazable = new ScrollView(this);
        desplazable.setClipChildren(false);
        desplazable.setClipToPadding(false);
        desplazable.setVerticalScrollBarEnabled(false);
        int m = Estilo.dp(this, 12);
        desplazable.setPadding(m, m, m, m);
        desplazable.addView(panel, new FrameLayout.LayoutParams(-2, -2));
        raiz.addView(desplazable, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(raiz);
        Estilo.pantallaCompleta(this);
        resumen();
        (cargar.isEnabled() ? cargar : volver).requestFocus();
    }

    private void resumen() {
        Drivers.Info d = Drivers.actual(this);
        String gpu = Drivers.gpu();
        StringBuilder s = new StringBuilder("Chip: ").append(Drivers.chip());
        if (gpu != null) s.append(" · GPU ").append(gpu);
        s.append('\n');
        if (d == null) {
            s.append("Driver: el del sistema");
            String para = Drivers.sugerencia(gpu);
            if (para != null) s.append("\n\nPara tu ").append(gpu).append(": ").append(para).append('.');
        } else {
            s.append("Driver: ").append(d.titulo());
            if (!d.autor.isEmpty()) s.append(" · ").append(d.autor);
            if (!d.descripcion.isEmpty()) s.append('\n').append(d.descripcion);
        }
        info.setText(s);
        info.setTextColor(d == null ? Estilo.TENUE : Estilo.TEXTO);
        activar(cargar, !instalando);
        activar(eliminar, d != null && !instalando);
    }

    private static void activar(Button b, boolean si) {
        b.setEnabled(si);
        b.setFocusable(si);
        b.setAlpha(si ? 1f : 0.4f);
    }

    private void confirmarEliminar() {
        Drivers.Info d = Drivers.actual(this);
        if (d == null) return;
        new AlertDialog.Builder(this).setTitle("Eliminar driver")
                .setMessage("Se quita " + d.titulo() + " y el juego vuelve a usar el driver del sistema.")
                .setPositiveButton("Eliminar", (x, y) -> {
                    Drivers.eliminar(this);
                    Toast.makeText(this, "Driver eliminado: el juego usará el del sistema", Toast.LENGTH_LONG).show();
                    resumen();
                    cargar.requestFocus();
                })
                .setNegativeButton("Cancelar", null).show();
    }

    @Override protected void onActivityResult(int pedido, int resultado, Intent datos) {
        super.onActivityResult(pedido, resultado, datos);
        if (pedido != CARGAR || resultado != RESULT_OK || datos == null || datos.getData() == null) return;
        final Uri uri = datos.getData();
        instalando = true;
        resumen();
        info.setText("Instalando el driver…");
        new Thread(() -> {
            String error = null;
            Drivers.Info d = null;
            try {
                d = Drivers.instalar(this, uri);
            } catch (IOException | RuntimeException e) {
                error = e.getMessage() != null ? e.getMessage() : e.toString();
            }
            final String fallo = error;
            final Drivers.Info nuevo = d;
            runOnUiThread(() -> {
                instalando = false;
                resumen();
                if (isFinishing() || isDestroyed()) return;
                if (fallo != null) {
                    new AlertDialog.Builder(this).setTitle("No se pudo cargar el driver")
                            .setMessage(Character.toUpperCase(fallo.charAt(0)) + fallo.substring(1) + ".")
                            .setPositiveButton("Vale", null).show();
                } else {
                    Toast.makeText(this, "Driver cargado: " + nuevo.titulo() + ". Se usa al abrir el juego.",
                            Toast.LENGTH_LONG).show();
                    eliminar.requestFocus();
                }
            });
        }, "driver").start();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BUTTON_A) {
            View f = getCurrentFocus();
            if (e.getAction() == KeyEvent.ACTION_UP && f != null) f.performClick();
            return true;
        }
        if (k == KeyEvent.KEYCODE_BUTTON_B) {
            if (e.getAction() == KeyEvent.ACTION_UP) finish();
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
