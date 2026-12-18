package es.kbretro.ferrari;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Extractor del paquete XBLA (STFS LIVE/PIRS/CON) de OutRun Online Arcade.
 *  Port a Java de tools/extract_stfs.py del port de PC (CaiusCodes, The Unlicense),
 *  que a su vez sigue a Extract-STFS (MIT): mismas comprobaciones y mismo cálculo
 *  de bloques. Solo lee el paquete. */
final class Stfs {
    static final class Error extends IOException { Error(String s) { super(s); } }

    interface Progreso { void al(long hecho, long total); }

    private static final class Entrada {
        int index, parent, block, blocks; long size; boolean dir, consecutive; String name, path;
    }

    private final FileChannel f;
    private final long size;
    private long hashBase;
    private int shift;
    private final List<Entrada> entries = new ArrayList<>();
    long total;

    Stfs(FileChannel channel) throws IOException {
        f = channel;
        size = f.size();
        byte[] h = read(0, 0xA000);
        String magic = new String(h, 0, 4, java.nio.charset.StandardCharsets.US_ASCII);
        if (!magic.equals("LIVE") && !magic.equals("PIRS") && !magic.equals("CON "))
            throw new Error("No es un paquete de Xbox 360.");
        if (be32(h, 0x360) != 0x58410968L)
            throw new Error("Este paquete es de otro juego: elige OutRun Online Arcade.");
        if (be32(h, 0x344) != 0xD0000L)
            throw new Error("Elige el juego base de OutRun Online Arcade (no un DLC ni una actualización).");
        hashBase = (be32(h, 0x340) + 0xFFF) & ~0xFFFL;
        if (hashBase < 0xA000 || hashBase >= size) throw new Error("Cabecera STFS no válida.");
        shift = (h[0x37B] & 1) != 0 ? 0 : 1;
        int tableCount = (h[0x37C] & 0xFF) | ((h[0x37D] & 0xFF) << 8);
        int block = le24(h, 0x37E);
        if (tableCount < 1 || tableCount > 4096) throw new Error("Tabla de archivos STFS no válida.");
        Set<Integer> visited = new HashSet<>();
        for (int t = 0; t < tableCount; t++) {
            if (!visited.add(block)) throw new Error("Tabla STFS cíclica.");
            byte[] table = read(address(block), 4096);
            for (int i = 0; i < 64; i++) {
                int p = i * 64;
                int length = table[p + 0x28] & 63;
                if (length == 0) continue;
                if (length > 40) throw new Error("Nombre de archivo STFS no válido.");
                Entrada e = new Entrada();
                e.name = new String(table, p, length, java.nio.charset.StandardCharsets.US_ASCII);
                checkName(e.name);
                e.index = t * 64 + i;
                e.parent = ((table[p + 0x32] & 0xFF) << 8) | (table[p + 0x33] & 0xFF);
                e.block = le24(table, p + 0x2F);
                e.blocks = le24(table, p + 0x29);
                e.size = be32(table, p + 0x34);
                e.dir = (table[p + 0x28] & 128) != 0;
                e.consecutive = (table[p + 0x28] & 64) != 0;
                if (!e.dir && (e.size > size || e.size > (long) e.blocks * 4096))
                    throw new Error("Tamaño no válido: " + e.name);
                entries.add(e);
            }
            if (t + 1 < tableCount) block = next(block);
        }
        Map<Integer, Entrada> byIndex = new HashMap<>();
        for (Entrada e : entries) byIndex.put(e.index, e);
        Set<String> names = new HashSet<>();
        for (Entrada e : entries) {
            StringBuilder rel = new StringBuilder(e.name);
            int parent = e.parent;
            Set<Integer> seen = new HashSet<>();
            while (parent != 65535) {
                Entrada d = byIndex.get(parent);
                if (!seen.add(parent) || d == null || !d.dir) throw new Error("Árbol de carpetas STFS no válido.");
                rel.insert(0, d.name + "/");
                parent = d.parent;
                if (rel.length() > 180) throw new Error("Ruta del paquete demasiado larga.");
            }
            e.path = rel.toString();
            if (!names.add(e.path.toLowerCase(java.util.Locale.ROOT)))
                throw new Error("Ruta repetida en el paquete: " + e.path);
            if (!e.dir) total += e.size;
        }
        if (entries.isEmpty() || total == 0 || total > size * 4)
            throw new Error("El paquete no tiene datos del juego.");
    }

    boolean tiene(String ruta) {
        for (Entrada e : entries) if (!e.dir && e.path.equalsIgnoreCase(ruta)) return true;
        return false;
    }

    void extraer(File root, Progreso progreso) throws IOException {
        String base = root.getCanonicalPath();
        root.mkdirs();
        long done = 0;
        byte[] buffer = new byte[4096];
        for (Entrada e : entries) {
            File out = new File(root, e.path);
            if (!out.getCanonicalPath().startsWith(base + File.separator))
                throw new Error("Ruta fuera de la carpeta del juego.");
            if (e.dir) { out.mkdirs(); continue; }
            out.getParentFile().mkdirs();
            try (OutputStream o = new FileOutputStream(out)) {
                long remaining = e.size;
                int block = e.block;
                Set<Integer> seen = new HashSet<>();
                while (remaining > 0) {
                    if (!seen.add(block)) throw new Error("Cadena de bloques cíclica: " + e.path);
                    int count = (int) Math.min(4096, remaining);
                    readInto(address(block), buffer, count);
                    o.write(buffer, 0, count);
                    remaining -= count;
                    done += count;
                    if (progreso != null) progreso.al(done, total);
                    if (remaining > 0) block = e.consecutive ? block + 1 : next(block);
                }
            }
        }
    }

    // ------------------------------------------------------------------ bloques
    private long address(int block) throws Error {
        if (block < 0 || block >= 0xFFFFFE) throw new Error("La cadena de bloques STFS se corta.");
        long backing = block + ((long) ((block + 0xAA) / 0xAA) << shift);
        if (block >= 0xAA) backing += (long) ((block + 0x70E4) / 0x70E4) << shift;
        if (block >= 0x70E4) backing += 1L << shift;
        return hashBase + backing * 4096;
    }

    private int next(int block) throws IOException {
        long h = 0;
        if (block >= 0xAA) {
            h = (long) (block / 0xAA) * (shift == 0 ? 0xAB : 0xAC) + ((long) (block / 0x70E4 + 1) << shift);
            if (block / 0x70E4 != 0) h += 1L << shift;
        }
        byte[] b = read(hashBase + h * 4096 + (long) (block % 0xAA) * 24 + 21, 3);
        int n = ((b[0] & 0xFF) << 16) | ((b[1] & 0xFF) << 8) | (b[2] & 0xFF);
        if (n >= 0xFFFFFE) throw new Error("La cadena de bloques STFS se corta.");
        return n;
    }

    private byte[] read(long offset, int count) throws IOException {
        byte[] b = new byte[count];
        readInto(offset, b, count);
        return b;
    }

    private void readInto(long offset, byte[] b, int count) throws IOException {
        if (offset < 0 || offset > size - count) throw new Error("El paquete está incompleto o dañado.");
        ByteBuffer buf = ByteBuffer.wrap(b, 0, count);
        long pos = offset;
        while (buf.hasRemaining()) {
            int n = f.read(buf, pos);
            if (n <= 0) throw new Error("El paquete termina antes de tiempo.");
            pos += n;
        }
    }

    private static long be32(byte[] b, int p) {
        return ((long) (b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16) | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    private static int le24(byte[] b, int p) {
        return (b[p] & 0xFF) | ((b[p + 1] & 0xFF) << 8) | ((b[p + 2] & 0xFF) << 16);
    }

    private static void checkName(String name) throws Error {
        String stem = name.split("\\.", -1)[0].toUpperCase(java.util.Locale.ROOT);
        boolean bad = name.trim().isEmpty() || name.equals(".") || name.equals("..") || name.endsWith(".") || name.endsWith(" ")
                || stem.matches("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]");
        for (char c : name.toCharArray()) if ("<>:\"/\\|?*".indexOf(c) >= 0 || c < 32 || c > 126) bad = true;
        if (bad) throw new Error("Nombre de archivo peligroso en el paquete: " + name);
    }
}
