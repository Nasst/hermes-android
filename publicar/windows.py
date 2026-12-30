"""Empaqueta la app de Windows y firma la versión, para que la app instalada se actualice sola.

windows.py <carpeta de la app> <versión> <clave Ed25519 .pem> <carpeta de salida>
"""
import base64, hashlib, json, subprocess, sys, zipfile
from pathlib import Path

app, version, clave, salida = Path(sys.argv[1]), sys.argv[2], sys.argv[3], Path(sys.argv[4])
assert (app / "Olimpo.exe").is_file(), "falta Olimpo.exe"
salida.mkdir(parents=True, exist_ok=True)
paquete = salida / f"olimpo-{version}-windows.zip"
with zipfile.ZipFile(paquete, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
    for a in sorted(app.rglob("*")):
        if a.is_file(): z.write(a, a.relative_to(app).as_posix())
manifiesto = salida / "olimpo-windows.json"
manifiesto.write_text(json.dumps({"version": version, "archivo": paquete.name, "sha256": hashlib.sha256(paquete.read_bytes()).hexdigest()}), "utf8")
firma = salida / "firma.bin"
subprocess.run(["openssl", "pkeyutl", "-sign", "-rawin", "-inkey", clave, "-in", str(manifiesto), "-out", str(firma)], check=True)
(salida / "olimpo-windows.json.firma").write_text(base64.b64encode(firma.read_bytes()).decode())
firma.unlink()
print(paquete.name, paquete.stat().st_size >> 20, "MB")
