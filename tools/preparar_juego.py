#!/usr/bin/env python3
"""Ferrari-Chic: saca la default.xex de tu paquete XBLA de OutRun Online Arcade.

Acepta el paquete STFS tal cual (LIVE/PIRS/CON, Title ID 58410968) o un .zip que
lo contenga en cualquier carpeta. Lo extrae con tools/extract_stfs.py del port
de PC (mismas comprobaciones: juego base, no DLC) y deja la xex donde la busca
el manifiesto del recomp: third_party/outrun/private/assets/default.xex, y deja
los datos del juego en build/juego (con build/juego-lista.txt) para meterlos en el APK.

Uso: python3 tools/preparar_juego.py <paquete o .zip>
Nada de esto se versiona (ver .gitignore).
"""
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUTRUN = os.path.join(ROOT, "third_party", "outrun")
MAGIC = (b"LIVE", b"PIRS", b"CON ")


def fail(msg):
    print(f"::error::{msg}" if os.environ.get("GITHUB_ACTIONS") else f"error: {msg}", file=sys.stderr)
    sys.exit(1)


def find_package(path, work):
    with open(path, "rb") as f:
        head = f.read(4)
    if head in MAGIC:
        return path
    if head[:2] == b"PK":
        with zipfile.ZipFile(path) as z:
            for info in z.infolist():
                if info.is_dir() or info.file_size < 0xA000:
                    continue
                with z.open(info) as f:
                    if f.read(4) not in MAGIC:
                        continue
                print(f"Paquete dentro del ZIP: {info.filename} ({info.file_size // 1048576} MB)")
                out = os.path.join(work, "paquete.stfs")
                with z.open(info) as src, open(out, "wb") as dst:
                    shutil.copyfileobj(src, dst, 1 << 20)
                return out
        fail("El ZIP no contiene ningún paquete de Xbox 360 (LIVE/PIRS/CON).")
    if head.lower().startswith(b"<!do") or head.lower().startswith(b"<htm"):
        fail("La descarga es una página web, no el archivo: revisa que el enlace de Drive sea público "
             "(«Cualquier persona con el enlace»).")
    fail("No es un paquete de Xbox 360 ni un ZIP.")


def main():
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    src = sys.argv[1]
    if not os.path.isfile(src):
        fail(f"No existe {src}")
    extractor = os.path.join(OUTRUN, "tools", "extract_stfs.py")
    if not os.path.isfile(extractor):
        fail("Falta third_party/outrun: ejecuta antes sh tools/fetch_deps.sh")
    with tempfile.TemporaryDirectory(prefix="ferrari-") as work:
        package = find_package(src, work)
        out = os.path.join(work, "assets")
        r = subprocess.run([sys.executable, "-I", extractor, package, out])
        if r.returncode:
            fail("No se pudo extraer el paquete (¿es OutRun Online Arcade, el juego base?).")
        xex = os.path.join(out, "default.xex")
        if not os.path.isfile(xex):
            fail("El paquete no tiene default.xex.")
        # Los datos del juego van dentro del APK (assets/juego, ver android/app/build.gradle.kts);
        # build/ no se versiona.
        juego = os.path.join(ROOT, "build", "juego")
        shutil.rmtree(juego, ignore_errors=True)
        shutil.copytree(out, juego)
        lista = []
        for base, _, files in os.walk(juego):
            for name in sorted(files):
                full = os.path.join(base, name)
                lista.append(f"{os.path.relpath(full, juego).replace(os.sep, '/')}\t{os.path.getsize(full)}")
        with open(os.path.join(ROOT, "build", "juego-lista.txt"), "w", encoding="utf-8") as f:
            f.write("\n".join(sorted(lista)) + "\n")
        print(f"Datos del juego para el APK: {len(lista)} archivos")
        dest = os.path.join(OUTRUN, "private", "assets")
        os.makedirs(dest, exist_ok=True)
        shutil.copyfile(xex, os.path.join(dest, "default.xex"))
        with open(xex, "rb") as f:
            digest = hashlib.sha256(f.read()).hexdigest()
    print(f"default.xex lista (SHA-256 {digest[:16]}…)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
