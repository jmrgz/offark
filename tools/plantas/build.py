"""Guía de plantas y setas peligrosas (F68): monta un ZIM por región, con los 4 idiomas dentro.

    python -I tools/plantas/build.py eu          # Europa
    python -I tools/plantas/build.py na          # Norteamérica
    python -I tools/plantas/build.py eu --solo-html   # sin llamar al escritor de ZIM (para ver las páginas)

Lee tools/plantas/especies.yaml (texto propio, en es/en/fr/pt) y busca fotos en iNaturalist **solo** con licencia
CC0, CC BY o CC BY-SA y de grado «research». Cada foto guarda autor, licencia y enlace, y sale en su pie y en la página
de créditos. Las fotos se guardan una vez en ../plantas-cache/ (fuera del repo) ya reducidas a 800 px en WebP; la lista
de las elegidas queda en tools/plantas/fotos.json para que el pack salga igual cada vez (y para poder cambiar una foto a
mano: basta con poner su id en «fotos» de la especie).

Escribe en ../plantas-build/<nombre>/ las páginas, el icono y spec.json, y llama a `gradlew :composeApp:zimWrite`.
"""
import hashlib
import html
import io
import json
import re
import subprocess
import sys
import time
import urllib.parse
import urllib.error
import urllib.request
from pathlib import Path

import yaml
from PIL import Image

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
CACHE = REPO.parent / "plantas-cache"
BUILD = REPO.parent / "plantas-build"
ICON = REPO / "fastlane" / "_src" / "icon.png"
PICKS = HERE / "fotos.json"
UA = "OffArk-plantas/1.0 (offline guide builder)"
LICENSES = {"cc0": ("CC0 1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
            "cc-by": ("CC BY 4.0", "https://creativecommons.org/licenses/by/4.0/"),
            "cc-by-sa": ("CC BY-SA 4.0", "https://creativecommons.org/licenses/by-sa/4.0/")}
PHOTOS_PER_SPECIES = 3
LANGS = ["es", "en", "fr", "pt"]
REGIONS = {
    "eu": {"name": "offark_plantas_eu_mul", "date": "2026-12", "short": "Plantas y setas · Europa",
           "title": {"es": "Plantas y setas peligrosas · Europa", "en": "Dangerous plants and mushrooms · Europe",
                     "fr": "Plantes et champignons dangereux · Europe", "pt": "Plantas e cogumelos perigosos · Europa"}},
    "na": {"name": "offark_plantas_na_mul", "date": "2026-12", "short": "Plantas y setas · Norteamérica",
           "title": {"es": "Plantas y setas peligrosas · Norteamérica", "en": "Dangerous plants and mushrooms · North America",
                     "fr": "Plantes et champignons dangereux · Amérique du Nord", "pt": "Plantas e cogumelos perigosos · América do Norte"}},
    "la": {"name": "offark_plantas_la_mul", "date": "2026-12", "short": "Plantas y setas · Latinoamérica",
           "title": {"es": "Plantas y setas peligrosas · Latinoamérica", "en": "Dangerous plants and mushrooms · Latin America",
                     "fr": "Plantes et champignons dangereux · Amérique latine", "pt": "Plantas e cogumelos perigosos · América Latina"}},
    "oc": {"name": "offark_plantas_oc_mul", "date": "2026-12", "short": "Plantas y setas · Oceanía",
           "title": {"es": "Plantas y setas peligrosas · Australia y Nueva Zelanda", "en": "Dangerous plants and mushrooms · Australia and New Zealand",
                     "fr": "Plantes et champignons dangereux · Australie et Nouvelle-Zélande",
                     "pt": "Plantas e cogumelos perigosos · Austrália e Nova Zelândia"}},
}

T = {
    "es": {"beta": "BETA · No revisada por un experto. Nunca comas una planta o una seta solo porque lo diga esta guía.",
           "intro": "Para no envenenarse: las plantas y setas que más daño hacen y las comestibles con las que se confunden.",
           "fungi": "Setas", "plants": "Plantas", "recognise": "Cómo reconocerla", "effects": "Qué hace", "where": "Dónde y cuándo",
           "confused": "Se confunde con", "confused_by": "La confunden con ella", "diff": "Diferencia",
           "poisoned": "Si alguien se ha intoxicado", "credits": "Créditos y licencias", "photo": "Foto",
           "home": "Índice", "lang": "Español", "none": "Sin fotos con licencia libre todavía.",
           "credits_note": "Textos propios de OffArk (CC BY-SA 4.0). Cada foto conserva su licencia y su autor; los autores no respaldan este producto.",
           "danger": {"deadly": "Mortal", "severe": "Muy tóxica", "toxic": "Tóxica", "contact": "Daña la piel", "edible": "Comestible, pero se confunde"},
           "aid": ["Llama a emergencias (112 en Europa, 911 en América) o al centro de toxicología.",
                   "España: Instituto Nacional de Toxicología, 91 562 04 20 (24 h). Portugal: CIAV, 800 250 250. "
                   "EE. UU.: 1-800-222-1222. Canadá: 1-844-764-7669.",
                   "No provoques el vómito salvo que te lo digan. Guarda lo que quede de la planta o la seta, o hazle una foto.",
                   "Con setas, los síntomas que tardan más de 6 horas son los más peligrosos (hígado o riñón): ve al hospital aunque parezca que mejora.",
                   "Si comieron varias personas, avisa a todas aunque no tengan síntomas."]},
    "en": {"beta": "BETA · Not reviewed by an expert. Never eat a plant or mushroom just because this guide says so.",
           "intro": "To avoid poisoning: the plants and mushrooms that do the most harm and the edible ones they are mistaken for.",
           "fungi": "Mushrooms", "plants": "Plants", "recognise": "How to recognise it", "effects": "What it does", "where": "Where and when",
           "confused": "Mistaken for", "confused_by": "Mistaken for it", "diff": "Difference",
           "poisoned": "If someone has been poisoned", "credits": "Credits and licences", "photo": "Photo",
           "home": "Index", "lang": "English", "none": "No freely licensed photos yet.",
           "credits_note": "Text written by OffArk (CC BY-SA 4.0). Each photo keeps its licence and author; the authors do not endorse this product.",
           "danger": {"deadly": "Deadly", "severe": "Very toxic", "toxic": "Toxic", "contact": "Harms the skin", "edible": "Edible, but has lookalikes"},
           "aid": ["Call emergency services (112 in Europe, 911 in the Americas) or a poison centre.",
                   "USA: Poison Help 1-800-222-1222. Canada: 1-844-764-7669. UK: NHS 111. Spain: 91 562 04 20. Portugal: 800 250 250.",
                   "Do not make the person vomit unless told to. Keep what is left of the plant or mushroom, or take a photo.",
                   "With mushrooms, symptoms that start after more than 6 hours are the most dangerous (liver or kidney): go to hospital even if it seems to get better.",
                   "If several people ate it, warn all of them even if they feel fine."]},
    "fr": {"beta": "BÊTA · Non relue par un expert. Ne mangez jamais une plante ou un champignon seulement parce que ce guide le dit.",
           "intro": "Pour ne pas s’empoisonner : les plantes et champignons les plus dangereux et les comestibles avec lesquels on les confond.",
           "fungi": "Champignons", "plants": "Plantes", "recognise": "Comment la reconnaître", "effects": "Ce qu’elle fait", "where": "Où et quand",
           "confused": "Confondue avec", "confused_by": "On la confond avec", "diff": "Différence",
           "poisoned": "Si quelqu’un s’est intoxiqué", "credits": "Crédits et licences", "photo": "Photo",
           "home": "Sommaire", "lang": "Français", "none": "Pas encore de photo sous licence libre.",
           "credits_note": "Textes écrits par OffArk (CC BY-SA 4.0). Chaque photo garde sa licence et son auteur ; les auteurs ne cautionnent pas ce produit.",
           "danger": {"deadly": "Mortelle", "severe": "Très toxique", "toxic": "Toxique", "contact": "Brûle la peau", "edible": "Comestible, mais confusions"},
           "aid": ["Appelez les secours (112 en Europe, 911 en Amérique) ou un centre antipoison.",
                   "France : centres antipoison régionaux (numéro sur centres-antipoison.net) ou le 15. Belgique : 070 245 245. "
                   "Suisse : 145. Canada : 1-844-764-7669.",
                   "Ne faites pas vomir sauf si on vous le dit. Gardez ce qui reste de la plante ou du champignon, ou prenez-le en photo.",
                   "Avec les champignons, des symptômes qui arrivent après plus de 6 heures sont les plus graves (foie ou rein) : allez à l’hôpital même si ça semble aller mieux.",
                   "Si plusieurs personnes en ont mangé, prévenez-les toutes, même sans symptômes."]},
    "pt": {"beta": "BETA · Não revista por um especialista. Nunca coma uma planta ou cogumelo só porque esta guia diz.",
           "intro": "Para não se intoxicar: as plantas e cogumelos que mais mal fazem e os comestíveis com que se confundem.",
           "fungi": "Cogumelos", "plants": "Plantas", "recognise": "Como reconhecer", "effects": "O que faz", "where": "Onde e quando",
           "confused": "Confunde-se com", "confused_by": "Confundem-na com ela", "diff": "Diferença",
           "poisoned": "Se alguém se intoxicou", "credits": "Créditos e licenças", "photo": "Foto",
           "home": "Índice", "lang": "Português", "none": "Ainda sem fotos com licença livre.",
           "credits_note": "Textos escritos pelo OffArk (CC BY-SA 4.0). Cada foto mantém a sua licença e o seu autor; os autores não apoiam este produto.",
           "danger": {"deadly": "Mortal", "severe": "Muito tóxica", "toxic": "Tóxica", "contact": "Fere a pele", "edible": "Comestível, mas confunde-se"},
           "aid": ["Ligue para a emergência (112 na Europa, 911 nas Américas) ou para o centro de intoxicações.",
                   "Portugal: CIAV, 800 250 250. Brasil: Disque-Intoxicação 0800 722 6001. Espanha: 91 562 04 20.",
                   "Não provoque o vómito, salvo se lho disserem. Guarde o que restar da planta ou do cogumelo, ou tire-lhe uma foto.",
                   "Com cogumelos, sintomas que surgem depois de mais de 6 horas são os mais perigosos (fígado ou rim): vá ao hospital mesmo que pareça melhorar.",
                   "Se várias pessoas comeram, avise todas, mesmo sem sintomas."]},
}
# The first two first-aid steps depend on the region: who to call (the rest of T[lang]["aid"] is the same everywhere).
AID = {
    "eu": {"call": {"es": "Llama al 112 o al centro de toxicología.", "en": "Call 112 or a poison centre.",
                    "fr": "Appelez le 112 ou un centre antipoison.", "pt": "Ligue para o 112 ou para o centro de intoxicações."},
           "phones": {"es": "España: Instituto Nacional de Toxicología, 91 562 04 20 (24 h). Portugal: CIAV, 800 250 250. Francia: centros "
                            "antivenenos (centres-antipoison.net) o el 15. Bélgica: 070 245 245. Suiza: 145. Reino Unido: NHS 111.",
                      "en": "Spain: 91 562 04 20 (24 h). Portugal: CIAV, 800 250 250. France: poison centres (centres-antipoison.net) or 15. "
                            "Belgium: 070 245 245. Switzerland: 145. UK: NHS 111.",
                      "fr": "France : centres antipoison (numéro sur centres-antipoison.net) ou le 15. Belgique : 070 245 245. Suisse : 145. "
                            "Espagne : 91 562 04 20. Portugal : 800 250 250. Royaume-Uni : NHS 111.",
                      "pt": "Portugal: CIAV, 800 250 250. Espanha: 91 562 04 20 (24 h). França: centros antivenenos (centres-antipoison.net) "
                            "ou o 15. Bélgica: 070 245 245. Suíça: 145. Reino Unido: NHS 111."}},
    "na": {"call": {"es": "Llama al 911 o al centro de toxicología.", "en": "Call 911 or a poison centre.",
                    "fr": "Appelez le 911 ou un centre antipoison.", "pt": "Ligue para o 911 ou para o centro de intoxicações."},
           "phones": {"es": "EE. UU.: Poison Help, 1-800-222-1222 (24 h, también en español). Canadá: 1-844-764-7669 o el centro de tu provincia.",
                      "en": "USA: Poison Help, 1-800-222-1222 (24 h). Canada: 1-844-764-7669 or your provincial poison centre.",
                      "fr": "États-Unis : Poison Help, 1-800-222-1222 (24 h). Canada : 1-844-764-7669 ou le centre antipoison de votre province "
                            "(Québec : 1-800-463-5060).",
                      "pt": "EUA: Poison Help, 1-800-222-1222 (24 h). Canadá: 1-844-764-7669 ou o centro da sua província."}},
    "la": {"call": {"es": "Llama a emergencias: 911 en casi toda Latinoamérica (Chile 131, Brasil 192, Colombia 123, Perú 106) o al centro de toxicología.",
                    "en": "Call emergency services: 911 in most of Latin America (Chile 131, Brazil 192, Colombia 123, Peru 106) or a poison centre.",
                    "fr": "Appelez les secours : 911 dans presque toute l’Amérique latine (Chili 131, Brésil 192, Colombie 123, Pérou 106) ou un centre antipoison.",
                    "pt": "Ligue para a emergência: 911 em quase toda a América Latina (Chile 131, Brasil 192, Colômbia 123, Peru 106) ou para o centro de intoxicações."},
           "phones": {"es": "Argentina: 0800-333-0160 (Hospital Posadas, 24 h). Chile: CITUC, +56 2 2635 3800. Uruguay: CIAT, 1722. Colombia: "
                            "018000-916012. Ecuador: CIATOX, 1800-836366. Brasil: Disque-Intoxicação, 0800 722 6001. México: 911 y el centro "
                            "toxicológico de tu estado.",
                      "en": "Argentina: 0800-333-0160 (Hospital Posadas, 24 h). Chile: CITUC, +56 2 2635 3800. Uruguay: CIAT, 1722. Colombia: "
                            "018000-916012. Ecuador: CIATOX, 1800-836366. Brazil: Disque-Intoxicação, 0800 722 6001. Mexico: 911 and your state's "
                            "poison centre.",
                      "fr": "Argentine : 0800-333-0160 (Hôpital Posadas, 24 h). Chili : CITUC, +56 2 2635 3800. Uruguay : CIAT, 1722. Colombie : "
                            "018000-916012. Équateur : CIATOX, 1800-836366. Brésil : Disque-Intoxicação, 0800 722 6001. Mexique : 911 et le centre "
                            "antipoison de l’État.",
                      "pt": "Brasil: Disque-Intoxicação, 0800 722 6001 (24 h). Argentina: 0800-333-0160. Chile: CITUC, +56 2 2635 3800. Uruguai: "
                            "CIAT, 1722. Colômbia: 018000-916012. Equador: CIATOX, 1800-836366. México: 911 e o centro de intoxicações do estado."}},
    "oc": {"call": {"es": "Llama a emergencias: 000 en Australia, 111 en Nueva Zelanda (el 112 desde el móvil también vale).",
                    "en": "Call emergency services: 000 in Australia, 111 in New Zealand (112 from a mobile also works).",
                    "fr": "Appelez les secours : 000 en Australie, 111 en Nouvelle-Zélande (le 112 depuis un portable marche aussi).",
                    "pt": "Ligue para a emergência: 000 na Austrália, 111 na Nova Zelândia (o 112 do telemóvel também serve)."},
           "phones": {"es": "Centro de información toxicológica: Australia 13 11 26 (24 h, todo el país). Nueva Zelanda 0800 764 766 (0800 POISON, 24 h, gratis).",
                      "en": "Poisons information: Australia 13 11 26 (24 h, whole country). New Zealand 0800 764 766 (0800 POISON, 24 h, free).",
                      "fr": "Centre antipoison : Australie 13 11 26 (24 h, tout le pays). Nouvelle-Zélande 0800 764 766 (0800 POISON, 24 h, gratuit).",
                      "pt": "Centro de informação antivenenos: Austrália 13 11 26 (24 h, todo o país). Nova Zelândia 0800 764 766 (0800 POISON, 24 h, grátis)."}},
}
DANGER_ORDER = ["deadly", "severe", "toxic", "contact", "edible"]
DANGER_COLOR = {"deadly": "#b71c1c", "severe": "#d84315", "toxic": "#ef6c00", "contact": "#6a1b9a", "edible": "#2e7d32"}


def get_json(url):
    """GET a JSON answer; on «too many requests» waits longer each time (Wikimedia and iNaturalist both limit bots)."""
    for wait in (5, 15, 45, 90, None):
        req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)
        except urllib.error.HTTPError as ex:
            if ex.code != 429 or wait is None:
                raise
            time.sleep(wait)


def get_bytes(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def inat_photo(p):
    """An iNaturalist photo as a record, or None when its licence is not free enough to redistribute."""
    if p.get("license_code") not in LICENSES:
        return None
    lic, url = LICENSES[p["license_code"]]
    return {"id": f"i{p['id']}", "source": "iNaturalist", "license": lic, "license_url": url, "attribution": p["attribution"],
            "page": f"https://www.inaturalist.org/photos/{p['id']}", "url": p["url"].replace("/square.", "/large.")}


COMMONS_OK = ("CC0", "PUBLIC DOMAIN", "CC BY ", "CC BY-SA ", "CC-BY", "CC-BY-SA", "PD")


def commons_photo(filename):
    """A Commons file as a record (free licences only: no NC or ND exists there, but GFDL-only is refused)."""
    q = urllib.parse.urlencode({"action": "query", "titles": f"File:{filename}", "prop": "imageinfo",
                                "iiprop": "url|extmetadata", "iiurlwidth": 960, "format": "json"})
    time.sleep(0.5)
    pages = get_json(f"https://commons.wikimedia.org/w/api.php?{q}")["query"]["pages"]
    page_ = next(iter(pages.values()))
    if "imageinfo" not in page_:
        return None
    ii = page_["imageinfo"][0]
    m = {k: re.sub(r"<[^>]+>", "", str(v.get("value", ""))).strip() for k, v in ii.get("extmetadata", {}).items()}
    lic = m.get("LicenseShortName", "")
    up = lic.upper()
    if not up.startswith(COMMONS_OK) or "-NC" in up or "-ND" in up or " NC" in up or " ND" in up or up.startswith("GFDL"):
        return None
    artist = m.get("Artist") or m.get("Credit") or "Wikimedia Commons"
    artist = re.sub(r"\s*\((talk|discusión|discussion|Diskussion|disc\.?|contribs?)\)", "", artist).strip()  # user-page links
    artist = re.sub(r"No machine-readable author provided\.\s*(.+?) assumed \(based on copyright claims\)\.?", r"\1", artist)
    return {"id": "c" + hashlib.sha256(filename.encode()).hexdigest()[:12], "source": "Wikimedia Commons", "license": lic,
            "license_url": m.get("LicenseUrl", ""), "attribution": artist[:120],
            "page": ii.get("descriptionurl", ""), "url": ii.get("thumburl") or ii["url"]}


def wikidata_image(sci):
    """The species' main image on Wikidata (P18), chosen by editors: usually the clearest one.
    Normal API (the query service limits bots harder): search the name, keep the item whose taxon name (P225) is exactly it."""
    q = urllib.parse.urlencode({"action": "wbsearchentities", "search": sci, "language": "en", "type": "item", "limit": 5, "format": "json"})
    time.sleep(0.5)
    ids = [h["id"] for h in get_json(f"https://www.wikidata.org/w/api.php?{q}").get("search", [])]
    if not ids:
        return None
    q = urllib.parse.urlencode({"action": "wbgetentities", "ids": "|".join(ids), "props": "claims", "format": "json"})
    time.sleep(0.5)
    ents = get_json(f"https://www.wikidata.org/w/api.php?{q}").get("entities", {})
    for qid in ids:  # in search order: the best match first
        claims = ents.get(qid, {}).get("claims", {})
        names = [c.get("mainsnak", {}).get("datavalue", {}).get("value") for c in claims.get("P225", [])]
        if sci not in names:
            continue
        for c in claims.get("P18", []):
            v = c.get("mainsnak", {}).get("datavalue", {}).get("value")
            if v:
                return v
    return None


def find_photos(sci, wanted, inat=None, commons=True):
    """Photo 1 from Wikidata/Commons; then iNaturalist's curated taxon photos; then its most voted observations.
    [inat]: the name iNaturalist uses when it is not [sci] (Wikidata is searched by [sci])."""
    out = []
    try:
        f = wikidata_image(sci) if commons else None
        c = commons_photo(f) if f else None
        if c:
            out.append(c)
    except Exception as ex:  # a source down must not stop the build: the next ones fill in
        print("  commons:", ex)
    sci = inat or sci
    time.sleep(1.1)  # iNaturalist asks for at most ~1 request a second
    taxa = get_json("https://api.inaturalist.org/v1/taxa?" + urllib.parse.urlencode({"q": sci, "per_page": 10}))["results"]
    taxon = next((t for t in taxa if t["name"].lower() == sci.lower()), None)
    if taxon:
        time.sleep(1.1)
        full = get_json(f"https://api.inaturalist.org/v1/taxa/{taxon['id']}")["results"][0]
        for tp in full.get("taxon_photos", []):
            r = inat_photo(tp["photo"])
            if r and len(out) < wanted:
                out.append(r)
    if len(out) < wanted:
        q = urllib.parse.urlencode({"taxon_name": sci, "photo_license": "cc0,cc-by,cc-by-sa", "quality_grade": "research",
                                    "order_by": "votes", "per_page": 30})
        time.sleep(1.1)
        for o in get_json(f"https://api.inaturalist.org/v1/observations?{q}")["results"]:
            if (o.get("taxon") or {}).get("name", "").lower() != sci.lower():
                continue  # a subspecies or a different name: the guide must show exactly this species
            r = next((x for x in map(inat_photo, o.get("photos", [])) if x), None)
            if r and r["id"] not in {y["id"] for y in out}:
                out.append(r)
            if len(out) >= wanted:
                break
    return out[:wanted]


def photo_info(pid, sci, known):
    """A hand-picked photo: «File:Name.jpg» (Commons) or «i123» (iNaturalist, searched among the species' own
    free-licence observations: its API has no call for a single photo). [known]: records already in fotos.json."""
    pid = str(pid)
    if pid.startswith("File:"):
        r = commons_photo(pid[5:])
    elif pid in known:
        r = known[pid]
    else:
        r = None
        time.sleep(1.1)
        taxa = get_json("https://api.inaturalist.org/v1/taxa?" + urllib.parse.urlencode({"q": sci, "per_page": 10}))["results"]
        taxon = next((t for t in taxa if t["name"].lower() == sci.lower()), None)
        if taxon:  # the taxon's curated photos first
            time.sleep(1.1)
            for tp in get_json(f"https://api.inaturalist.org/v1/taxa/{taxon['id']}")["results"][0].get("taxon_photos", []):
                if f"i{tp['photo']['id']}" == pid:
                    r = inat_photo(tp["photo"])
        for page_no in (1, 2, 3):
            if r:
                break
            q = urllib.parse.urlencode({"taxon_name": sci, "photo_license": "cc0,cc-by,cc-by-sa", "order_by": "votes",
                                        "per_page": 200, "page": page_no})
            time.sleep(1.1)
            for o in get_json(f"https://api.inaturalist.org/v1/observations?{q}")["results"]:
                for ph in o.get("photos", []):
                    if f"i{ph['id']}" == pid:
                        r = inat_photo(ph)
            if r:
                break
    if not r:
        raise SystemExit(f"foto {pid} ({sci}): no encontrada o con licencia no admitida")
    return r


def cached_webp(photo):
    CACHE.mkdir(exist_ok=True)
    dest = CACHE / f"{photo['id']}.webp"
    if not dest.exists():
        print("  foto", photo["id"], flush=True)
        time.sleep(0.5)
        img = Image.open(io.BytesIO(get_bytes(photo["url"]))).convert("RGB")
        img.thumbnail((800, 800), Image.LANCZOS)
        img.save(dest, "WEBP", quality=72, method=6)
    return dest


def pick_photos(species):
    picks = json.loads(PICKS.read_text(encoding="utf-8")) if PICKS.exists() else {}
    changed = False
    for s in species:
        if s["id"] in picks and not s.get("fotos"):
            continue
        if s.get("fotos"):
            known = {p["id"]: p for k, ps in picks.items() if k != "_a_mano" for p in ps}
            chosen_by_hand = picks.setdefault("_a_mano", {})
            if s["id"] in picks and chosen_by_hand.get(s["id"]) == [str(x) for x in s["fotos"]]:
                continue  # already resolved for this same list
            chosen = [photo_info(pid, s.get("inat", s["sci"]), known) for pid in s["fotos"]]
            chosen_by_hand[s["id"]] = [str(x) for x in s["fotos"]]
        else:
            print("buscando fotos:", s["sci"], flush=True)
            chosen = find_photos(s["sci"], PHOTOS_PER_SPECIES, s.get("inat"), commons=not s.get("sin_commons"))
        picks[s["id"]] = chosen
        changed = True
    if changed:
        PICKS.write_text(json.dumps(picks, ensure_ascii=False, indent=1, sort_keys=True), encoding="utf-8")
    return picks


def tr(field, lang):
    """A text field in [lang], falling back to English and then Spanish (never empty if any exists)."""
    if field is None:
        return None
    if isinstance(field, (str, list)):
        return field
    return field.get(lang) or field.get("en") or field.get("es")


CSS = ("body{font-family:sans-serif;max-width:46em;margin:0 auto;padding:0 14px 2em;line-height:1.45}"
       ".beta{background:#fff3cd;color:#5d4200;border:2px solid #e0a800;border-radius:8px;padding:8px 10px;font-weight:bold}"
       ".b{display:inline-block;color:#fff;border-radius:6px;padding:1px 8px;font-size:.85em;font-weight:bold}"
       ".sci{font-style:italic;opacity:.8}.m{font-size:.85em;opacity:.75}"
       "figure{margin:0 0 10px}figure img{width:100%;height:auto;border-radius:8px}figcaption{font-size:.75em;opacity:.75}"
       ".g{display:grid;grid-template-columns:repeat(auto-fill,minmax(150px,1fr));gap:10px}"
       ".c{display:block;text-decoration:none;color:inherit;border:1px solid #8884;border-radius:8px;overflow:hidden}"
       ".c img{width:100%;height:110px;object-fit:cover;display:block;background:#8882}.c div{padding:4px 7px 7px}"
       ".l{border-left:4px solid #8886;padding:2px 10px;margin:8px 0}nav{margin:10px 0}nav a{margin-right:12px}"
       "@media (prefers-color-scheme:dark){body{background:#111;color:#eee}a{color:#8cf}.beta{background:#3d2f00;color:#ffe08a}}")


def page(lang, title, body, up="../"):
    e = html.escape
    return (f"<!DOCTYPE html><html lang=\"{lang}\"><head><meta charset=\"utf-8\">"
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            f"<title>{e(title)}</title><link rel=\"stylesheet\" href=\"{up}guia.css\"></head><body>{body}</body></html>")


DANGER_MARK = {"deadly": "☠️", "severe": "🔴", "toxic": "🟠", "contact": "🟣", "edible": "🟢"}


def badge(lang, danger):
    # The symbol first: the app's reader applies its own theme and may drop the colour.
    return (f"<span class=\"b\" style=\"background:{DANGER_COLOR[danger]}\">"
            f"{DANGER_MARK[danger]} {html.escape(T[lang]['danger'][danger])}</span>")


def load(files=None, partial=False):
    """Every species from especies.yaml and lote-*.yaml (or [files]), checked. [partial]: an unknown lookalike is
    only a warning (a batch on its own may point at species from another batch)."""
    files = files or [HERE / "especies.yaml"] + sorted(HERE.glob("lote-*.yaml"))
    all_species, problems = [], []
    for f in files:
        doc = yaml.safe_load(Path(f).read_text(encoding="utf-8")) or {}
        all_species += doc.get("especies") or []
    every = {}
    for s in all_species:
        sid = s.get("id")
        if sid in every:
            problems.append(f"{sid}: repetida")
        every[sid] = s
        for k in ("id", "sci", "kind", "danger", "regions", "names"):
            if k not in s:
                problems.append(f"{sid}: falta {k}")
        if s.get("danger") not in DANGER_ORDER or s.get("kind") not in ("fungus", "plant"):
            problems.append(f"{sid}: danger o kind no válido")
        if not set(s.get("regions") or []) <= {"eu", "na", "la", "oc"}:
            problems.append(f"{sid}: región no válida {s.get('regions')}")
        for key in ("names", "recognise", "effects", "where"):
            v = s.get(key)
            if v is not None and set(v) != set(LANGS):
                problems.append(f"{sid}: {key} no tiene los 4 idiomas ({sorted(v)})")
        if s.get("danger") != "edible" and not s.get("effects"):
            problems.append(f"{sid}: una peligrosa necesita «effects»")
        for lang, items in (s.get("recognise") or {}).items():
            for x in items:  # «[a, b]» in YAML splits at every comma: an item starting in lowercase is the sign
                if not isinstance(x, str) or not x or x[0].islower():
                    problems.append(f"{sid} ({lang}): ¿frase partida por una coma? «{x}». Ponla entre comillas.")
        for la in s.get("lookalikes", []):
            if set((la.get("diff") or {})) != set(LANGS):
                problems.append(f"{sid}: la diferencia con {la.get('id')} no tiene los 4 idiomas")
    for s in all_species:
        for la in s.get("lookalikes", []):
            if la.get("id") not in every:
                (print if partial else problems.append)(f"{s.get('id')}: parecida desconocida {la.get('id')}")
    if problems:
        raise SystemExit("\n".join(problems))
    return all_species, every


def build(region, html_only=False):
    all_species, every = load()
    data = {"especies": all_species}
    species = [s for s in data["especies"] if region in s["regions"]]
    ids = {s["id"] for s in species}
    # Reverse links: an edible page lists the dangerous species that are mistaken for it.
    back = {}
    for s in species:
        for la in s.get("lookalikes", []):
            back.setdefault(la["id"], []).append((s["id"], la))
    picks = pick_photos(species)
    reg = REGIONS[region]
    out = BUILD / reg["name"]
    if out.exists():
        for f in out.rglob("*"):
            if f.is_file():
                f.unlink()
    out.mkdir(parents=True, exist_ok=True)
    (out / "guia.css").write_text(CSS, encoding="utf-8")
    entries = [{"path": "guia.css", "mime": "text/css", "file": str(out / "guia.css")}]
    used_photos = {}
    for s in species:
        for p in picks.get(s["id"], []):
            used_photos[p["id"]] = p
            f = out / "img" / f"{p['id']}.webp"  # a copy next to the pages, so they can be opened in a browser too
            f.parent.mkdir(exist_ok=True)
            f.write_bytes(cached_webp(p).read_bytes())
            entries.append({"path": f"img/{p['id']}.webp", "mime": "image/webp", "file": str(f)})
    e = html.escape

    def thumb(sid):
        ps = picks.get(sid, [])
        return f"<img src=\"../img/{ps[0]['id']}.webp\" alt=\"\" loading=\"lazy\">" if ps else "<img alt=\"\">"

    def name(sid, lang):
        return tr(every[sid]["names"], lang).split(",")[0].strip()

    for lang in LANGS:
        t = T[lang]
        (out / lang).mkdir(exist_ok=True)
        nav = f"<nav><a href=\"index.html\">{e(t['home'])}</a><a href=\"auxilio.html\">{e(t['poisoned'])}</a></nav>"
        # Index: fungi then plants, the most dangerous first.
        body = [f"<h1>{e(reg['title'][lang])}</h1><p class=\"beta\">⚠ {e(t['beta'])}</p><p>{e(t['intro'])}</p>",
                f"<p><a href=\"auxilio.html\"><b>🆘 {e(t['poisoned'])}</b></a></p>"]
        for kind, label in (("fungus", t["fungi"]), ("plant", t["plants"])):
            group = sorted([s for s in species if s["kind"] == kind], key=lambda s: (DANGER_ORDER.index(s["danger"]), name(s["id"], lang)))
            if not group:
                continue
            body.append(f"<h2>{e(label)}</h2><div class=\"g\">")
            for s in group:
                body.append(f"<a class=\"c\" href=\"{s['id']}.html\">{thumb(s['id'])}<div><b>{e(name(s['id'], lang))}</b><br>"
                            f"<span class=\"sci m\">{e(s['sci'])}</span><br>{badge(lang, s['danger'])}</div></a>")
            body.append("</div>")
        body.append(f"<p class=\"m\"><a href=\"../creditos.html\">{e(t['credits'])}</a></p>")
        (out / lang / "index.html").write_text(page(lang, reg["title"][lang], "".join(body)), encoding="utf-8")
        entries.append({"path": f"{lang}/index.html", "title": f"{reg['title'][lang]}", "mime": "text/html", "file": str(out / lang / "index.html"), "front": True})
        aid = "".join(f"<li>{e(x)}</li>" for x in [AID[region]["call"][lang], AID[region]["phones"][lang]] + t["aid"][2:])
        (out / lang / "auxilio.html").write_text(page(lang, t["poisoned"], f"{nav}<h1>🆘 {e(t['poisoned'])}</h1><ol>{aid}</ol>"
                                                       f"<p class=\"beta\">⚠ {e(t['beta'])}</p>"), encoding="utf-8")
        entries.append({"path": f"{lang}/auxilio.html", "title": f"{t['poisoned']} ({lang})", "mime": "text/html", "file": str(out / lang / "auxilio.html"), "front": True})
        for s in species:
            sid = s["id"]
            b = [nav, f"<h1>{e(name(sid, lang))}</h1><p><span class=\"sci\">{e(s['sci'])}</span> {badge(lang, s['danger'])}</p>"]
            others = [x.strip() for x in tr(s["names"], lang).split(",")[1:]]
            if others:
                b.append(f"<p class=\"m\">{e(', '.join(others))}</p>")
            b.append(f"<p class=\"beta\">⚠ {e(t['beta'])}</p>")
            for p in picks.get(sid, []):
                b.append(f"<figure><img src=\"../img/{p['id']}.webp\" alt=\"{e(s['sci'])}\" loading=\"lazy\">"
                         f"<figcaption>{e(p['attribution'])} · {e(p['license'])} · {e(p['source'])}</figcaption></figure>")
            if not picks.get(sid):
                b.append(f"<p class=\"m\">{e(t['none'])}</p>")
            for key, label in (("recognise", t["recognise"]), ("effects", t["effects"]), ("where", t["where"])):
                v = tr(s.get(key), lang)
                if not v:
                    continue
                b.append(f"<h2>{e(label)}</h2>")
                b.append("<ul>" + "".join(f"<li>{e(x)}</li>" for x in v) + "</ul>" if isinstance(v, list) else f"<p>{e(v)}</p>")
            looks = [la for la in s.get("lookalikes", []) if la["id"] in ids]
            if looks:
                b.append(f"<h2>{e(t['confused'])}</h2>")
                for la in looks:
                    o = every[la["id"]]
                    b.append(f"<div class=\"l\"><a href=\"{o['id']}.html\"><b>{e(name(o['id'], lang))}</b></a> "
                             f"<span class=\"sci m\">{e(o['sci'])}</span> {badge(lang, o['danger'])}"
                             f"<br>{e(t['diff'])}: {e(tr(la['diff'], lang))}</div>")
            rev = [(oid, la) for oid, la in back.get(sid, []) if oid in ids and oid not in {x['id'] for x in looks}]
            if rev:
                b.append(f"<h2>{e(t['confused_by'])}</h2>")
                for oid, la in rev:
                    o = every[oid]
                    b.append(f"<div class=\"l\"><a href=\"{oid}.html\"><b>{e(name(oid, lang))}</b></a> "
                             f"<span class=\"sci m\">{e(o['sci'])}</span> {badge(lang, o['danger'])}"
                             f"<br>{e(t['diff'])}: {e(tr(la['diff'], lang))}</div>")
            b.append(f"<p><a href=\"auxilio.html\">🆘 {e(t['poisoned'])}</a></p>")
            f = out / lang / f"{sid}.html"
            f.write_text(page(lang, f"{name(sid, lang)} · {s['sci']}", "".join(b)), encoding="utf-8")
            entries.append({"path": f"{lang}/{sid}.html", "title": f"{name(sid, lang)} · {s['sci']}", "mime": "text/html", "file": str(f), "front": True})  # front = in the title search
    # Front page: pick a language. Credits: every photo with author, licence and link.
    home = "".join(f"<p style=\"font-size:1.3em\"><a href=\"{la}/index.html\">{e(REGIONS[region]['title'][la])}</a> · {e(T[la]['lang'])}</p>" for la in LANGS)
    beta = "".join(f"<p class=\"beta\">⚠ {e(T[la]['beta'])}</p>" for la in ("es", "en"))
    (out / "index.html").write_text(page("mul", reg["title"]["en"], f"<h1>🍄 🌿</h1>{home}{beta}", up=""), encoding="utf-8")
    cr = [f"<h1>{' · '.join(e(T[la]['credits']) for la in ('es', 'en'))}</h1>",
          f"<p>{e(T['es']['credits_note'])}</p><p>{e(T['en']['credits_note'])}</p><ul>"]
    for s in species:
        for p in picks.get(s["id"], []):
            cr.append(f"<li><i>{e(s['sci'])}</i>: {e(p['attribution'])} · <a href=\"{e(p['license_url'])}\">{e(p['license'])}</a> · "
                      f"{e(p['source'])} · {e(p['page'])}</li>")
    cr.append("</ul>")
    (out / "creditos.html").write_text(page("mul", "Créditos · Credits", "".join(cr), up=""), encoding="utf-8")
    entries = [{"path": "index.html", "title": reg["title"]["en"], "mime": "text/html", "file": str(out / "index.html"), "front": True},
               {"path": "creditos.html", "title": "Créditos · Credits", "mime": "text/html", "file": str(out / "creditos.html")}] + entries
    print(f"{reg['name']}: {len(species)} especies, {len(used_photos)} fotos -> {out}")
    if html_only:
        return
    Image.open(ICON).convert("RGBA").resize((48, 48), Image.LANCZOS).save(out / "icon48.png")
    digest = hashlib.sha256(json.dumps([[s["id"], s] for s in species] + [sorted(used_photos)], sort_keys=True, default=str).encode()).hexdigest()
    zim_spec = {
        "out": str(out / f"{reg['name']}_{reg['date']}.zim"),
        "uuid": digest[:32],
        "main": "index.html",
        "metadata": {
            "Name": reg["name"], "Title": reg["short"], "Description": reg["title"]["es"][:80],
            "LongDescription": T["es"]["intro"] + " " + T["en"]["intro"], "Language": "mul",
            "Creator": "Fotos de Wikimedia Commons e iNaturalist", "Publisher": "OffArk",
            "Date": reg["date"] + "-19", "Tags": "_category:other;plants;mushrooms;safety;offark",
            "License": "CC BY-SA 4.0 (texto); CC0, CC BY y CC BY-SA (fotos)",
            "Source": "https://github.com/jmrgz/offark/tree/main/tools/plantas",
        },
        "metadataFiles": {"Illustration_48x48@1": str(out / "icon48.png")},
        "entries": entries,
    }
    spec_file = out / "spec.json"
    spec_file.write_text(json.dumps(zim_spec, ensure_ascii=False, indent=1), encoding="utf-8")
    gradlew = REPO / "app" / ("gradlew.bat" if sys.platform == "win32" else "gradlew")
    subprocess.run([str(gradlew), "-q", ":composeApp:zimWrite", f"--args={spec_file}"], cwd=REPO / "app", check=True)
    zim = Path(zim_spec["out"])
    print(json.dumps({"file": zim.name, "bytes": zim.stat().st_size, "sha256": hashlib.sha256(zim.read_bytes()).hexdigest(),
                      "species": len(species), "photos": len(used_photos)}, indent=1))


if __name__ == "__main__":
    if sys.argv[1] == "--check":  # only the data, no network: python -I build.py --check [lote-a.yaml ...]
        sp, _ = load([HERE / f for f in sys.argv[2:]] or None, partial=len(sys.argv) > 2)
        print(f"ok: {len(sp)} especies")
    else:
        build(sys.argv[1], html_only="--solo-html" in sys.argv)
