package es.kbretro.ferrari;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Copia de seguridad de las partidas (carpeta userdata, como en el port de PC) y de
 *  outrun.toml en un .zip, y restauración desde uno. */
public final class BackupActivity extends Activity {
    private static final int EXPORTAR = 1, IMPORTAR = 2;
    private TextView info;

    private File userdata() { return new File(Ajustes.carpeta(this), "userdata"); }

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
        TextView titulo = Estilo.texto(this, "Backup de partidas", 22, Estilo.TEXTO, true);
        titulo.setShadowLayer(8, 0, 0, Estilo.MAGENTA);
        panel.addView(titulo);
        info = Estilo.texto(this, "", 14, Estilo.TENUE, false);
        info.setGravity(Gravity.CENTER);
        info.setPadding(0, p / 2, 0, p / 2);
        panel.addView(info);
        Button exportar = Estilo.boton(this, "Hacer copia (.zip)", true);
        exportar.setOnClickListener(v -> {
            String nombre = "OutRun-partidas-" + new SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(new Date()) + ".zip";
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/zip").putExtra(Intent.EXTRA_TITLE, nombre), EXPORTAR);
        });
        Button importar = Estilo.boton(this, "Restaurar una copia", false);
        importar.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), IMPORTAR));
        Button volver = Estilo.boton(this, "✕ Volver", false);
        volver.setOnClickListener(v -> finish());
        for (Button x : new Button[] { exportar, importar, volver }) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Estilo.dp(this, 280), -2);
            lp.topMargin = Estilo.dp(this, 10);
            panel.addView(x, lp);
        }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        raiz.addView(panel, lp);
        setContentView(raiz);
        Estilo.pantallaCompleta(this);
        resumen();
        exportar.requestFocus();
    }

    private void resumen() {
        int[] n = { 0 };
        long[] bytes = { 0 };
        contar(userdata(), n, bytes);
        info.setText(n[0] == 0 ? "Todavía no hay partidas guardadas."
                : n[0] + " archivos de partidas y ajustes (" + Math.max(1, bytes[0] / 1024) + " KB)");
    }

    private static void contar(File f, int[] n, long[] bytes) {
        File[] hijos = f.listFiles();
        if (hijos == null) return;
        for (File h : hijos) {
            if (h.isDirectory()) contar(h, n, bytes);
            else { n[0]++; bytes[0] += h.length(); }
        }
    }

    @Override protected void onActivityResult(int pedido, int resultado, Intent datos) {
        super.onActivityResult(pedido, resultado, datos);
        if (resultado != RESULT_OK || datos == null || datos.getData() == null) return;
        Uri uri = datos.getData();
        try {
            if (pedido == EXPORTAR) {
                exportar(uri);
                Toast.makeText(this, "Copia guardada", Toast.LENGTH_LONG).show();
            } else if (pedido == IMPORTAR) {
                new AlertDialog.Builder(this).setTitle("Restaurar copia")
                        .setMessage("Se sustituyen las partidas y los ajustes actuales por los de la copia.")
                        .setPositiveButton("Restaurar", (d, w) -> {
                            try {
                                importar(uri);
                                Toast.makeText(this, "Copia restaurada", Toast.LENGTH_LONG).show();
                            } catch (IOException e) {
                                Toast.makeText(this, "No se pudo restaurar: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                            resumen();
                        })
                        .setNegativeButton("Cancelar", null).show();
            }
        } catch (IOException e) {
            Toast.makeText(this, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
        resumen();
    }

    private void exportar(Uri uri) throws IOException {
        try (OutputStream o = getContentResolver().openOutputStream(uri);
             ZipOutputStream zip = new ZipOutputStream(o)) {
            anadir(zip, userdata(), "userdata/");
            File toml = Ajustes.toml(this);
            if (toml.isFile()) anadir(zip, toml, "outrun.toml");
        }
    }

    private static void anadir(ZipOutputStream zip, File f, String nombre) throws IOException {
        if (f.isDirectory()) {
            File[] hijos = f.listFiles();
            if (hijos != null) for (File h : hijos) anadir(zip, h, nombre + h.getName() + (h.isDirectory() ? "/" : ""));
            return;
        }
        if (!f.isFile()) return;
        zip.putNextEntry(new ZipEntry(nombre));
        try (InputStream in = new FileInputStream(f)) {
            copiar(in, zip);
        }
        zip.closeEntry();
    }

    /** InputStream.transferTo solo existe desde Android 13. */
    private static void copiar(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[1 << 16];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
    }

    /** Primero se saca la copia entera a una carpeta aparte; solo si sale bien sustituye a las
     *  partidas de ahora (un .zip roto a medias ya no deja las partidas a medio borrar). */
    private void importar(Uri uri) throws IOException {
        File base = Ajustes.carpeta(this);
        File temporal = new File(base, ".restaurando");
        LanzadorActivity.borrar(temporal);
        String canon = temporal.getCanonicalPath() + File.separator;
        boolean valida = false;
        try {
            try (InputStream in = getContentResolver().openInputStream(uri); ZipInputStream zip = new ZipInputStream(in)) {
                ZipEntry e;
                while ((e = zip.getNextEntry()) != null) {
                    String n = e.getName();
                    if (!n.startsWith("userdata/") && !n.equals("outrun.toml")) continue;
                    valida = true;
                    File destino = new File(temporal, n);
                    if (!destino.getCanonicalPath().startsWith(canon)) throw new IOException("Ruta no válida en la copia");
                    if (e.isDirectory()) { destino.mkdirs(); continue; }
                    destino.getParentFile().mkdirs();
                    try (OutputStream o = new FileOutputStream(destino)) { copiar(zip, o); }
                }
            }
            if (!valida) throw new IOException("El .zip no es una copia de OutRun");
            File nuevas = new File(temporal, "userdata");
            if (nuevas.isDirectory()) {
                LanzadorActivity.borrar(userdata());
                if (!nuevas.renameTo(userdata())) throw new IOException("no se pudieron colocar las partidas");
            }
            File toml = new File(temporal, "outrun.toml");
            if (toml.isFile() && !toml.renameTo(Ajustes.toml(this))) throw new IOException("no se pudo colocar outrun.toml");
        } finally {
            LanzadorActivity.borrar(temporal);
        }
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
