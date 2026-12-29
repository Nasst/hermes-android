"""Arma el sitio de GitHub Pages: el repo de F-Droid firmado y la página con el QR.

armar.py <carpeta con los APK> <carpeta de salida>
Usa REPO_CLAVE_ARCHIVO y REPO_CLAVE (la clave que firma el índice) y necesita fdroidserver.
"""
import hashlib, io, os, re, shutil, subprocess, sys, tempfile, urllib.error, urllib.request
from pathlib import Path

import qrcode, qrcode.image.svg

BASE = "https://nasst.github.io/hermes-android"
AQUI = Path(__file__).resolve().parent
apks, sitio = Path(sys.argv[1]).resolve(), Path(sys.argv[2]).resolve()

with tempfile.TemporaryDirectory() as t:
    t = Path(t)
    shutil.copytree(AQUI / "metadata", t / "metadata")
    shutil.copy(AQUI / "icono.png", t / "icono.png")
    shutil.copy(AQUI / "icono.png", t / "metadata/ar.casa.hermes/en-US/icon.png")
    if (AQUI / "icono-olimpo.png").exists() and (t / "metadata/ar.casa.olimpo/en-US").exists():
        shutil.copy(AQUI / "icono-olimpo.png", t / "metadata/ar.casa.olimpo/en-US/icon.png")
    shutil.copy(AQUI / "config.yml", t / "config.yml")
    (t / "config.yml").chmod(0o600)
    repo = t / "repo"; repo.mkdir()
    for a in apks.glob("*.apk"): shutil.copy(a, repo)
    # El índice publicado recuerda cuándo salió cada versión. La primera vez no existe.
    try: (repo / "index-v2.json").write_bytes(urllib.request.urlopen(f"{BASE}/fdroid/repo/index-v2.json", timeout=30).read())
    except urllib.error.HTTPError as e:
        if e.code != 404: raise
    subprocess.run(["fdroid", "update", "--pretty"], cwd=t, check=True)
    if sitio.exists(): shutil.rmtree(sitio)
    shutil.copytree(repo, sitio / "fdroid" / "repo", ignore=shutil.ignore_patterns("status"))

cert = subprocess.run(["keytool", "-exportcert", "-alias", "repo", "-keystore", os.environ["REPO_CLAVE_ARCHIVO"], "-storepass:env", "REPO_CLAVE"], check=True, capture_output=True).stdout
huella = hashlib.sha256(cert).hexdigest().upper()
url = f"{BASE}/fdroid/repo?fingerprint={huella}"
svg = io.BytesIO(); qrcode.make(url, image_factory=qrcode.image.svg.SvgPathImage, border=3).save(svg)
versiones_hermes = [((tuple(map(int, m.groups())), a.name)) for a in apks.glob("*.apk") if (m := re.fullmatch(r"hermes-(\d+)\.(\d+)\.(\d+)\.apk", a.name))]
if versiones_hermes:
    version = max(versiones_hermes)[1]
else:
    # Si sólo hay versiones de Olimpo, la página de Hermes enlaza al APK más reciente disponible.
    version = sorted(a.name for a in apks.glob("*.apk"))[-1]
p = (AQUI / "pagina.html").read_text("utf8")
for k, v in {"QR": svg.getvalue().decode().split("?>", 1)[-1], "URL": url, "ABRIR": url.replace("https://", "fdroidrepos://"), "APK": f"fdroid/repo/{version}"}.items():
    p = p.replace("{{" + k + "}}", v)
(sitio / "index.html").write_text(p, "utf8")
shutil.copy(AQUI / "icono.png", sitio / "icono.png")
print("Huella del repo:", huella)
