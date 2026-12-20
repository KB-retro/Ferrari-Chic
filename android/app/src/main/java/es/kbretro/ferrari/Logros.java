package es.kbretro.ferrari;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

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
}
