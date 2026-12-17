"""Biblioteca del campo: monta un ZIM con manuales libres de huerto y animales, a partir de una lista.

    python -I tools/campo/build.py tools/campo/campo-es.json

La lista (JSON) dice la colección y cada documento: url fija, sha256, título, tema, autor, editor y licencia.
Descarga cada PDF una vez a ../campo-cache/ (fuera del repo) y comprueba su sha256; luego escribe en
../campo-build/<nombre>/ la portada (home.html, por temas y con la licencia de cada documento), database.js
(la lista que leen OffArk y la portada propia de la app), el icono 48x48 y spec.json, y llama a
`gradlew :composeApp:zimWrite` (nuestro escritor de ZIM, sin libzim).

Solo entra lo que tenga "license" y "license_url": sin licencia comprobada, no hay documento.
"""
import hashlib
import html
import json
import subprocess
import sys
import urllib.request
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
CACHE = REPO.parent / "campo-cache"
BUILD = REPO.parent / "campo-build"
ICON = REPO / "fastlane" / "_src" / "icon.png"
UA = "OffArk-campo/1.0 (offline library builder)"

TEXTS = {
    "es": {"intro": "Manuales prácticos para cultivar, criar animales y conservar la comida. Funcionan sin internet.",
           "license": "Licencia", "source": "Fuente", "docs": "{n} manuales",
           "note": "Copias sin cambios de los originales. Cada uno conserva su licencia y su autoría; "
                   "OffArk no es su autor ni está asociado a sus editores, que no respaldan este producto.",
           "credits": "Créditos y licencias", "old_short": "⚠ antiguo: revisa dosis y prácticas", "warn_short": "⚠ nombra productos prohibidos en algunos países", "where": "Dónde consta",
           "historic": "Publicación antigua: los datos generales sirven, pero las dosis de productos, las razas y algunas prácticas pueden estar superadas. Ante la duda, sigue las guías de OffArk."},
    "en": {"intro": "Practical manuals to grow food, raise animals and preserve food. They work offline.",
           "license": "Licence", "source": "Source", "docs": "{n} manuals",
           "note": "Unchanged copies of the originals. Each keeps its licence and authorship; "
                   "OffArk is not their author and is not affiliated with their publishers, who do not endorse this product.",
           "credits": "Credits and licences", "old_short": "⚠ old: check doses and practices", "warn_short": "⚠ names chemicals banned in some countries", "where": "Stated in",
           "historic": "Old publication: the general advice holds, but product doses, breeds and some practices may be outdated. When in doubt, follow OffArk's guides."},
    "fr": {"intro": "Manuels pratiques pour cultiver, élever des animaux et conserver la nourriture. Sans internet.",
           "license": "Licence", "source": "Source", "docs": "{n} manuels",
           "note": "Copies inchangées des originaux. Chacun garde sa licence et ses auteurs ; "
                   "OffArk n’en est pas l’auteur et n’est pas lié à leurs éditeurs.",
           "credits": "Crédits et licences", "where": "Indiqué dans", "old_short": "⚠ ancien : vérifiez doses et pratiques",
           "warn_short": "⚠ cite des produits interdits dans certains pays",
           "historic": "Publication ancienne : les conseils généraux restent valables, mais doses, races et certaines pratiques peuvent être dépassées. En cas de doute, suivez les guides d’OffArk."},
    "pt": {"intro": "Manuais práticos para plantar, criar animais e conservar alimentos. Funcionam sem internet.",
           "license": "Licença", "source": "Fonte", "docs": "{n} manuais",
           "note": "Cópias sem alterações dos originais. Cada um mantém sua licença e autoria; "
                   "o OffArk não é seu autor nem está associado aos seus editores.",
           "credits": "Créditos e licenças", "where": "Consta em", "old_short": "⚠ antigo: confira doses e práticas",
           "warn_short": "⚠ cita produtos proibidos em alguns países",
           "historic": "Publicação antiga: os conselhos gerais valem, mas doses, raças e algumas práticas podem estar superadas. Na dúvida, siga os guias do OffArk."},
    # Varios idiomas: la portada va en español e inglés, y cada documento lleva su idioma ("lang").
    "mul": {"intro": "Manuales completos para sobrevivir, curar, orientarse y prepararse, sin internet. "
                     "Complete manuals to survive, treat injuries, find your way and prepare, offline.",
            "license": "Licencia · Licence", "source": "Fuente · Source", "docs": "{n} manuales · manuals",
            "note": "Copias sin cambios de los originales. Cada uno conserva su licencia y su autoría; OffArk no es su autor "
                    "ni está asociado a sus editores, que no respaldan este producto. · Unchanged copies of the originals; "
                    "each keeps its licence and authorship. OffArk is not affiliated with their publishers, who do not endorse this product.",
            "credits": "Créditos y licencias · Credits and licences", "where": "Dónde consta · Stated in",
            "old_short": "⚠ antiguo · old", "warn_short": "⚠ en parte antiguo · partly outdated",
            "historic": "Publicación antigua: revisa lo que diga de salud y seguridad. · Old publication: check what it says about health and safety."},
}
ISO3 = {"es": "spa", "en": "eng", "fr": "fra", "pt": "por", "mul": "mul"}
LANG_TAG = {"es": "ES", "en": "EN", "fr": "FR", "pt": "PT"}


def fetch(doc):
    CACHE.mkdir(exist_ok=True)
    dest = CACHE / f"{doc['id']}.pdf"
    if not dest.exists():
        print("descargando", doc["id"], flush=True)
        req = urllib.request.Request(doc["url"], headers={"User-Agent": UA})
        with urllib.request.urlopen(req, timeout=120) as r, open(dest.with_suffix(".part"), "wb") as f:
            while chunk := r.read(1 << 20):
                f.write(chunk)
        dest.with_suffix(".part").replace(dest)
    data = dest.read_bytes()
    if not data.startswith(b"%PDF"):
        raise SystemExit(f"{doc['id']}: no es un PDF ({doc['url']})")
    got = hashlib.sha256(data).hexdigest()
    if doc.get("sha256") and doc["sha256"] != got:
        raise SystemExit(f"{doc['id']}: sha256 distinto (esperado {doc['sha256']}, descargado {got})")
    return dest, got, len(data)


def mb(n):
    return f"{n / 1e6:.1f} MB".replace(".", ",")


def main(list_file):
    spec = json.loads(Path(list_file).read_text(encoding="utf-8"))
    col, docs, lang = spec["collection"], spec["documents"], spec["collection"]["lang"]
    t = TEXTS[lang]
    for d in docs:
        if not all(d.get(k) for k in ("license", "license_url", "license_where", "credit")):
            raise SystemExit(f"{d['id']}: falta la licencia comprobada")
    out = BUILD / col["name"]
    out.mkdir(parents=True, exist_ok=True)
    entries, db = [], []
    found = {}
    for d in docs:
        src, sha, size = fetch(d)
        found[d["id"]] = (sha, size)
        entries.append({"path": f"files/{d['id']}.pdf", "title": d["title"], "mime": "application/pdf", "file": str(src)})
        db.append({"ti": d["title"], "dsc": f"{d['topic']} · {d.get('description', '')}".strip(" ·"),
                   "aut": " · ".join(x for x in [d.get("author") or d["publisher"], str(d.get("year", "")),
                                                  t["old_short"] if d.get("historic") else "", t["warn_short"] if d.get("warning") else ""] if x),
                   "fp": [f"{d['id']}.pdf"], **({"lg": ISO3[d["lang"]]} if lang == "mul" and d.get("lang") else {})})
    # Portada: por temas, en el orden de la lista; cada documento con su licencia y su fuente.
    e = html.escape
    parts = [f"<!DOCTYPE html><html lang=\"{lang}\"><head><meta charset=\"utf-8\">"
             "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
             f"<title>{e(col['title'])}</title><style>body{{font-family:sans-serif;max-width:48em;margin:0 auto;"
             "padding:0 16px 2em;line-height:1.45}li{margin:.7em 0}.m{font-size:.85em;opacity:.75}"
             ".t{font-size:.75em;font-weight:bold;border:1px solid;border-radius:4px;padding:0 4px;opacity:.7}</style></head><body>",
             f"<h1>{e(col['title'])}</h1><p>{e(t['intro'])}</p><p class=\"m\">{e(t['docs'].format(n=len(docs)))}</p>"]
    topics = list(dict.fromkeys(d["topic"] for d in docs))
    for topic in topics:
        parts.append(f"<h2>{e(topic)}</h2><ul>")
        for d in [x for x in docs if x["topic"] == topic]:
            who = ", ".join(x for x in [d.get("author"), d["publisher"], str(d.get("year", ""))] if x)
            old = f"<br><i>⚠ {e(t['historic'])}</i>" if d.get("historic") else ""
            if d.get("warning"): old += f"<br><i>⚠ {e(d['warning'])}</i>"
            tag = f" <span class=\"t\">{LANG_TAG.get(d.get('lang', ''), '')}</span>" if lang == "mul" and d.get("lang") else ""
            parts.append(f"<li><a href=\"files/{d['id']}.pdf\"><b>{e(d['title'])}</b></a>{tag}"
                         f"<br><span class=\"m\">{e(who)} · {e(mb(found[d['id']][1]))}<br>"
                         f"{e(t['license'])}: {e(d['license'])}{old}</span></li>")
        parts.append("</ul>")
    parts.append(f"<p class=\"m\">{e(t['note'])}</p><p><a href=\"creditos.html\">{e(t['credits'])}</a></p></body></html>")
    (out / "home.html").write_text("".join(parts), encoding="utf-8")
    # Créditos y licencias: una fila por documento con la cita que pide cada licencia.
    cr = [f"<!DOCTYPE html><html lang=\"{lang}\"><head><meta charset=\"utf-8\">"
          "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
          f"<title>{e(t['credits'])}</title><style>body{{font-family:sans-serif;max-width:48em;margin:0 auto;"
          "padding:0 16px 2em;line-height:1.45}li{margin:.9em 0}.m{font-size:.85em;opacity:.8}</style></head><body>",
          f"<h1>{e(t['credits'])}</h1><p>{e(t['note'])}</p><ul>"]
    for d in docs:
        cr.append(f"<li><b>{e(d['title'])}</b><br>{e(d['credit'])}<br><span class=\"m\">{e(t['license'])}: {e(d['license'])} "
                  f"({e(d['license_url'])}) · {e(t['where'])}: {e(d['license_where'])}<br>{e(t['source'])}: {e(d['url'])}</span></li>")
    cr.append("</ul></body></html>")
    (out / "creditos.html").write_text("".join(cr), encoding="utf-8")
    (out / "database.js").write_text("var DATABASE = " + json.dumps(db, ensure_ascii=False, indent=0) + ";\n", encoding="utf-8")
    Image.open(ICON).convert("RGBA").resize((48, 48), Image.LANCZOS).save(out / "icon48.png")
    licenses = sorted({d["license"] for d in docs})
    # UUID fijo por contenido: la misma lista con los mismos PDF da el mismo archivo.
    digest = hashlib.sha256(json.dumps([[d["id"], found[d["id"]][0]] for d in docs]).encode()).hexdigest()
    zim_spec = {
        "out": str(out / f"{col['name']}_{col['date'][:7]}.zim"),
        "uuid": digest[:32],
        "main": "home.html",
        "metadata": {
            "Name": col["name"], "Title": col["title"], "Description": col["description"][:80],
            "LongDescription": col.get("long_description", col["description"]), "Language": ISO3[lang],
            "Creator": "; ".join(dict.fromkeys(d["publisher"] for d in docs)), "Publisher": "OffArk",
            "Date": col["date"], "Tags": col.get("tags", "_category:other;agriculture;farming;offark"), "License": "; ".join(licenses),
            "Source": "https://github.com/jmrgz/offark/tree/main/tools/campo",
        },
        "metadataFiles": {"Illustration_48x48@1": str(out / "icon48.png")},
        "entries": [{"path": "home.html", "title": col["title"], "mime": "text/html", "file": str(out / "home.html"), "front": True},
                    {"path": "creditos.html", "title": t["credits"], "mime": "text/html", "file": str(out / "creditos.html")},
                    {"path": "database.js", "mime": "application/javascript", "file": str(out / "database.js")}] + entries,
    }
    spec_file = out / "spec.json"
    spec_file.write_text(json.dumps(zim_spec, ensure_ascii=False, indent=1), encoding="utf-8")
    gradlew = REPO / "app" / ("gradlew.bat" if sys.platform == "win32" else "gradlew")
    subprocess.run([str(gradlew), "-q", ":composeApp:zimWrite", f"--args={spec_file}"], cwd=REPO / "app", check=True)
    zim = Path(zim_spec["out"])
    print(json.dumps({"file": zim.name, "bytes": zim.stat().st_size,
                      "sha256": hashlib.sha256(zim.read_bytes()).hexdigest(), "docs": len(docs)}, indent=1))


if __name__ == "__main__":
    main(sys.argv[1])
