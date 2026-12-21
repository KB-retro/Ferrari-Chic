package es.kbretro.ferrari;

/** Puente con libmain.so (native/ferrari_android.cpp). */
final class Nativo {
    private Nativo() {}

    // Botones XInput (bits del mando de Xbox 360).
    static final int ARRIBA = 0x0001, ABAJO = 0x0002, IZQUIERDA = 0x0004, DERECHA = 0x0008,
            START = 0x0010, BACK = 0x0020, LB = 0x0100, RB = 0x0200,
            A = 0x1000, B = 0x2000, X = 0x4000, Y = 0x8000;

    /** Estado del mando táctil: botones, dirección -1..1 y gatillos 0..1. */
    static native void tactil(int botones, float direccion, float acelerador, float freno);
    /** Pulsa unos botones durante ms milisegundos (pausa, por ejemplo). */
    static native void pulsar(int botones, int ms);
    /** Pausa o reanuda de forma real el juego y el audio cuando se abre el menú rápido. */
    static native void pausar(boolean pausar);
    /** Actualiza un cvar del juego en vivo sin reiniciar. */
    static native void ajustar(String clave, String valor);
    /** pc-settings.toml cambió (Ajustes.poner con el juego en marcha): el menú de ajustes de PC lo relee. */
    static native void recargarAjustesPc();
    /** Decodifica una pista .xma del juego a .wav para reproducirla en el lanzador. */
    static native boolean decodificarXma(String xmaPath, String wavPath);
    /** True mientras hay una sesión multijugador/online activa (lobby o carrera). */
    static native boolean enPartidaMultijugador();

    interface LogroOyente { void alDesbloquear(int id); }
    static volatile Vibracion vibracion;
    static volatile LogroOyente logroOyente;

    /** Llamado desde el juego (hilo nativo): fuerza de los dos motores, 0..65535. */
    @SuppressWarnings("unused")
    static void vibrar(int izquierda, int derecha) {
        Vibracion v = vibracion;
        if (v != null) v.motores(izquierda, derecha);
    }

    /** Llamado desde el juego (hilo nativo) al desbloquear un logro de Xbox 360. */
    @SuppressWarnings("unused")
    static void logro(int id) {
        LogroOyente o = logroOyente;
        if (o != null) o.alDesbloquear(id);
    }
}
