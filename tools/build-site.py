"""Genera la web de funciones (site/{index,es,fr,pt}.html) en los 4 idiomas.

Todo sale de lo que ya existe; aquí no se reescribe ninguna función:
  - funciones: la descripción de la ficha de Google Play (fastlane/metadata)
  - capturas: las de la ficha, reducidas a 360 px de ancho
  - packs: el catálogo de la app (files/kit/catalog.json)
  - novedades: las notas de versión de Play, más NEXT para la versión en preparación

Uso: python tools/build-site.py   (desde la raíz del repo; necesita Pillow)
"""
import html
import json
import pathlib
import re

from PIL import Image

ROOT = pathlib.Path(__file__).resolve().parent.parent
SITE = ROOT / "site"
META = ROOT / "fastlane" / "metadata" / "android"
CATALOG = ROOT / "app/composeApp/src/commonMain/composeResources/files/kit/catalog.json"
PLAY = "https://play.google.com/store/apps/details?id=org.offark.app"
REPO = "https://github.com/jmrgz/offark"

LANGS = {  # code: (fastlane dir, page, privacy page, name)
    "en": ("en-US", "index.html", "privacy.html", "English"),
    "es": ("es-ES", "es.html", "privacidad.html", "Español"),
    "fr": ("fr-FR", "fr.html", "confidentialite.html", "Français"),
    "pt": ("pt-BR", "pt.html", "privacidade.html", "Português"),
}

# versionCode -> (versión, fecha)
RELEASES = {8: ("0.1.6", "2026-12-21"), 5: ("0.1.3", "2026-12-18"), 3: ("0.1.1", "2026-12-17")}

T = {
    "en": dict(features="Features", shots="Screenshots", packs="Optional packs", news="What's new",
               play="Get it on Google Play", code="Source code", privacy="Privacy policy",
               packs_intro="Download them from the app onto the phone, an SD card or a USB drive. “Essential” and “Complete” are the ready-made kits the app suggests; the rest you add one by one.",
               pack="Pack", lang="Language", size="Size", kit="Kit", next="In preparation",
               first="First version: guides, tools, offline maps, messages between phones and on-device AI.",
               regions="Areas ready to download", all_langs="All", mul="Several",
               opt="Optional", kits={"esencial": "Essential", "completo": "Complete", "ocio": "Leisure", "ia": "AI"}),
    "es": dict(features="Funciones", shots="Capturas", packs="Packs opcionales", news="Novedades",
               play="Descárgala en Google Play", code="Código fuente", privacy="Política de privacidad",
               packs_intro="Se descargan desde la app al móvil, a una tarjeta SD o a un pendrive. «Esencial» y «Completo» son los kits que propone la app; el resto se añade uno a uno.",
               pack="Pack", lang="Idioma", size="Tamaño", kit="Kit", next="En preparación",
               first="Primera versión: guías, herramientas, mapas sin conexión, mensajes entre móviles e IA en el móvil.",
               regions="Zonas listas para descargar", all_langs="Todos", mul="Varios",
               opt="Opcional", kits={"esencial": "Esencial", "completo": "Completo", "ocio": "Ocio", "ia": "IA"}),
    "fr": dict(features="Fonctions", shots="Captures d’écran", packs="Packs optionnels", news="Nouveautés",
               play="Disponible sur Google Play", code="Code source", privacy="Politique de confidentialité",
               packs_intro="Ils se téléchargent depuis l’appli sur le téléphone, une carte SD ou une clé USB. « Essentiel » et « Complet » sont les kits proposés par l’appli ; le reste s’ajoute un par un.",
               pack="Pack", lang="Langue", size="Taille", kit="Kit", next="En préparation",
               first="Première version : guides, outils, cartes hors ligne, messages entre téléphones et IA sur le téléphone.",
               regions="Zones prêtes à télécharger", all_langs="Toutes", mul="Plusieurs",
               opt="Optionnel", kits={"esencial": "Essentiel", "completo": "Complet", "ocio": "Loisirs", "ia": "IA"}),
    "pt": dict(features="Funções", shots="Capturas de tela", packs="Pacotes opcionais", news="Novidades",
               play="Disponível no Google Play", code="Código-fonte", privacy="Política de privacidade",
               packs_intro="São baixados pelo app para o celular, um cartão SD ou um pen drive. “Essencial” e “Completo” são os kits que o app sugere; o resto você adiciona um a um.",
               pack="Pacote", lang="Idioma", size="Tamanho", kit="Kit", next="Em preparação",
               first="Primeira versão: guias, ferramentas, mapas offline, mensagens entre celulares e IA no celular.",
               regions="Zonas prontas para baixar", all_langs="Todos", mul="Vários",
               opt="Opcional", kits={"esencial": "Essencial", "completo": "Completo", "ocio": "Lazer", "ia": "IA"}),
}

CATEGORIES = [  # orden de la tabla de packs
    ("saber", "Knowledge", "Saber", "Savoir", "Conhecimento"),
    ("primeros_auxilios", "First aid and health", "Primeros auxilios y salud", "Premiers secours et santé", "Primeiros socorros e saúde"),
    ("emergencia", "Survival", "Supervivencia", "Survie", "Sobrevivência"),
    ("agua", "Water", "Agua", "Eau", "Água"),
    ("comida", "Food", "Comida", "Alimentation", "Comida"),
    ("cultivar", "Farming", "Cultivar y criar", "Cultiver et élever", "Cultivar e criar"),
    ("reparaciones", "Repairs", "Reparaciones", "Réparations", "Consertos"),
    ("energia", "Energy", "Energía", "Énergie", "Energia"),
    ("nudos", "Knots", "Nudos", "Nœuds", "Nós"),
    ("ninos", "Children", "Niños", "Enfants", "Crianças"),
    ("ocio", "Books and leisure", "Libros y ocio", "Livres et loisirs", "Livros e lazer"),
    ("idiomas", "Offline translators", "Traductores sin internet", "Traducteurs hors ligne", "Tradutores offline"),
    ("ia", "On-device AI", "IA en el móvil", "IA sur le téléphone", "IA no celular"),
    ("mapas", "Maps", "Mapas", "Cartes", "Mapas"),
]
LANG_NAMES = {
    "es": ("Spanish", "Español", "Espagnol", "Espanhol"), "en": ("English", "Inglés", "Anglais", "Inglês"),
    "fr": ("French", "Francés", "Français", "Francês"), "pt": ("Portuguese", "Portugués", "Portugais", "Português"),
    "uk": ("Ukrainian", "Ucraniano", "Ukrainien", "Ucraniano"), "ar": ("Arabic", "Árabe", "Arabe", "Árabe"),
}
MAP_TITLES = {
    "maps_zone": ("Detailed maps of your area", "Mapas detallados de tu zona", "Cartes détaillées de votre zone", "Mapas detalhados da sua zona"),
    "maps_relief": ("Relief and contour lines", "Relieve y curvas de nivel", "Relief et courbes de niveau", "Relevo e curvas de nível"),
}
IDX = {"en": 0, "es": 1, "fr": 2, "pt": 3}

# Lo que lleva la rama de la próxima versión (aún no publicada).
NEXT = {
    "es": [
        "Radar Bluetooth: lee sensores de CO₂, temperatura y humedad cercanos (Aranet, Xiaomi, Govee, Ruuvi, BTHome) con aviso de CO₂ alto, y cuenta los aparatos que hay alrededor.",
        "Detector de metales con la brújula del móvil: hierro y acero a pocos centímetros.",
        "Distancia del rayo: pulsa al ver el relámpago y al oír el trueno; te dice si la tormenta se acerca.",
        "Panel solar: hacia dónde y con qué inclinación ponerlo, ahora o fijo para todo el día.",
        "Dónde estoy sin GPS: con la brújula y dos sitios conocidos.",
        "Calculadoras: sensación térmica (viento y calor) y temperatura a otra altura.",
        "¿Cuándo dar la vuelta? (en Sol y luna): a qué hora volver para llegar antes de que anochezca, con aviso.",
        "Regla en la pantalla, en centímetros o pulgadas, calibrable con una tarjeta.",
        "GPS: te dice si el reloj del móvil va mal, con la hora de los satélites.",
        "Centinela: dos avisos nuevos, puerta abierta (con un imán o el móvil pegado a la puerta) y luz en la oscuridad.",
        "Mapa: mueve tus puntos arrastrándolos con el dedo.",
        "IA más prudente: no resume ni responde sobre salud, agua, comida ni setas; para eso, las guías.",
        "Avisos más fiables con el móvil dormido: «Aviso si no vuelvo», turnos, temporizadores y tomas suenan a su hora si permites «Alarmas y recordatorios»; el detector de caídas sigue vigilando tras un aviso y vuelve solo al reiniciar el móvil o al abrir OffArk (en Xiaomi, Huawei y Oppo, la app te dice cómo activar «Inicio automático»).",
    ],
    "en": [
        "Bluetooth radar: reads nearby CO₂, temperature and humidity sensors (Aranet, Xiaomi, Govee, Ruuvi, BTHome) with a high-CO₂ alarm, and counts the devices around.",
        "Metal detector with the phone's compass: iron and steel a few centimetres away.",
        "Lightning distance: tap at the flash and at the thunder; it tells you if the storm is coming.",
        "Solar panel: which way to face it and how much to tilt it, now or fixed for the whole day.",
        "Where am I without GPS: with the compass and two known places.",
        "Calculators: feels-like temperature (wind and heat) and the temperature at another altitude.",
        "When to turn back (in Sun and moon): what time to head back to arrive before dark, with a reminder.",
        "Ruler on the screen, in centimetres or inches, calibrated with a card.",
        "GPS: tells you if the phone clock is wrong, using the satellites' time.",
        "Sentinel: two new triggers, door opened (with a magnet or the phone stuck to the door) and light in the dark.",
        "Map: move your points by dragging them with your finger.",
        "More careful AI: no summaries or answers about health, water, food or mushrooms; the guides cover those.",
        "More reliable notices with the phone asleep: “Alert if I don’t return”, guard shifts, timers and doses ring on time if you allow “Alarms & reminders”; the fall detector keeps watching after an alert and comes back by itself when the phone restarts or when you open OffArk (on Xiaomi, Huawei and Oppo the app shows how to turn on “Autostart”).",
    ],
    "fr": [
        "Radar Bluetooth : lit les capteurs proches de CO₂, température et humidité (Aranet, Xiaomi, Govee, Ruuvi, BTHome) avec alarme de CO₂ élevé, et compte les appareils autour.",
        "Détecteur de métaux avec la boussole du téléphone : fer et acier à quelques centimètres.",
        "Distance de la foudre : appuyez à l’éclair puis au tonnerre ; il indique si l’orage approche.",
        "Panneau solaire : dans quelle direction et avec quelle inclinaison le poser, maintenant ou fixe pour la journée.",
        "Où suis-je sans GPS : avec la boussole et deux lieux connus.",
        "Calculatrices : température ressentie (vent et chaleur) et température à une autre altitude.",
        "Quand faire demi-tour ? (dans Soleil et lune) : à quelle heure rentrer pour arriver avant la nuit, avec rappel.",
        "Règle sur l’écran, en centimètres ou en pouces, étalonnable avec une carte.",
        "GPS : indique si l’horloge du téléphone est fausse, avec l’heure des satellites.",
        "Sentinelle : deux nouveaux déclencheurs, porte ouverte (avec un aimant ou le téléphone collé à la porte) et lumière dans le noir.",
        "Carte : déplacez vos points en les faisant glisser du doigt.",
        "IA plus prudente : ni résumé ni réponse sur la santé, l’eau, la nourriture ou les champignons ; les guides s’en chargent.",
        "Alertes plus fiables quand le téléphone dort : « Alerte si je ne reviens pas », tours de garde, minuteurs et médicaments sonnent à l’heure si vous autorisez « Alarmes et rappels » ; le détecteur de chutes continue de veiller après une alerte et revient seul au redémarrage ou à l’ouverture d’OffArk (sur Xiaomi, Huawei et Oppo, l’appli indique comment activer « Démarrage automatique »).",
    ],
    "pt": [
        "Radar Bluetooth: lê sensores próximos de CO₂, temperatura e umidade (Aranet, Xiaomi, Govee, Ruuvi, BTHome) com alarme de CO₂ alto, e conta os aparelhos ao redor.",
        "Detector de metais com a bússola do celular: ferro e aço a poucos centímetros.",
        "Distância do raio: toque ao ver o relâmpago e ao ouvir o trovão; diz se a tempestade se aproxima.",
        "Painel solar: para onde virá-lo e com que inclinação, agora ou fixo o dia todo.",
        "Onde estou sem GPS: com a bússola e dois lugares conhecidos.",
        "Calculadoras: sensação térmica (vento e calor) e temperatura em outra altitude.",
        "Quando dar meia-volta? (em Sol e lua): a que horas voltar para chegar antes de escurecer, com aviso.",
        "Régua na tela, em centímetros ou polegadas, calibrável com um cartão.",
        "GPS: avisa se o relógio do celular está errado, com a hora dos satélites.",
        "Sentinela: dois avisos novos, porta aberta (com um ímã ou o celular preso à porta) e luz no escuro.",
        "Mapa: mova seus pontos arrastando-os com o dedo.",
        "IA mais prudente: não resume nem responde sobre saúde, água, comida ou cogumelos; para isso, os guias.",
        "Avisos mais confiáveis com o celular dormindo: «Aviso se eu não voltar», turnos, temporizadores e remédios tocam na hora se você permitir «Alarmes e lembretes»; o detector de quedas continua vigiando depois de um aviso e volta sozinho ao reiniciar o celular ou ao abrir o OffArk (em Xiaomi, Huawei e Oppo, o app mostra como ativar «Início automático»).",
    ],
}

e = html.escape


def description(lang_dir):
    """Ficha de Play -> HTML: líneas en MAYÚSCULAS = título, «• » = lista."""
    lines = (META / lang_dir / "full_description.txt").read_text(encoding="utf-8").splitlines()
    out, items = [], []

    def flush():
        if items:
            out.append("<ul>" + "".join(f"<li>{e(i)}</li>" for i in items) + "</ul>")
            items.clear()

    for line in lines:
        s = line.strip()
        if not s:
            flush()
        elif s.startswith("•"):
            items.append(s.lstrip("• ").strip())
        elif re.search(r"[A-ZÁÉÍÓÚÑÇ]", s) and s == s.upper():
            flush()
            out.append(f"<h3>{e(s.capitalize())}</h3>")
        else:
            flush()
            out.append(f"<p>{e(s)}</p>")
    flush()
    return "\n".join(out)


def screenshots(code, lang_dir):
    src = META / lang_dir / "images" / "phoneScreenshots"
    dst = SITE / "img" / code
    dst.mkdir(parents=True, exist_ok=True)
    tags = []
    for f in sorted(src.glob("*.jpg")):
        im = Image.open(f).convert("RGB")
        im = im.resize((360, round(im.height * 360 / im.width)), Image.LANCZOS)
        im.save(dst / f.name, "JPEG", quality=82, optimize=True)
        tags.append(f'<img src="img/{code}/{f.name}" width="180" height="{round(im.height / 2)}" loading="lazy" alt="">')
    return "\n".join(tags)


def packs(code, cat):
    t, i = T[code], IDX[code]
    rows, by_cat = [], {}
    for it in cat["items"]:
        if it["type"] == "apk":
            continue
        by_cat.setdefault(it.get("category"), []).append(it)
    for key, *names in CATEGORIES:
        items = by_cat.get(key, [])
        if not items:
            continue
        rows.append(f'<tr class="cat"><th colspan="4">{e(names[i])}</th></tr>')
        order = [code, "es", "en", "fr", "pt"]
        items.sort(key=lambda x: order.index(x.get("lang")) if x.get("lang") in order else 9)
        for it in items:
            title = (cat["item_title"].get(it["id"], {}).get(code)
                     or (MAP_TITLES[it["id"]][i] if it["id"] in MAP_TITLES else it.get("title") or it["id"]))
            note = cat["item_text"].get(it["id"], {}).get(code, "")
            lg = it.get("lang")
            lang = LANG_NAMES[lg][i] if lg in LANG_NAMES else (t["mul"] if lg == "mul" else "—")
            gb = it.get("size_gb")
            size = "—" if gb is None else (f"{round(gb * 1000)} MB" if gb < 1 else f"{gb:.1f} GB".replace(".0 ", " "))
            kits = ", ".join(t["kits"][p] for p in it.get("profiles", []) if p in t["kits"]) or t["opt"]
            sub = f'<br><small>{e(note)}</small>' if note else ""
            rows.append(f"<tr><td>{e(title)}{sub}</td><td>{e(lang)}</td><td class=n>{size}</td><td>{e(kits)}</td></tr>")
    regions = ", ".join(e(cat["region_title"].get(r["name"], {}).get(code, r["title"])) for r in cat["map_regions"])
    head = f"<tr><th>{t['pack']}</th><th>{t['lang']}</th><th>{t['size']}</th><th>{t['kit']}</th></tr>"
    return (f"<p>{e(t['packs_intro'])}</p>\n<div class=scroll><table class=packs>{head}\n" + "\n".join(rows)
            + f"</table></div>\n<p><small>{e(t['regions'])}: {regions}.</small></p>")


def news(code, lang_dir):
    t = T[code]
    out = [f'<h3>0.1.6 <span class="tag">{e(t["next"])}</span></h3><ul>'
           + "".join(f"<li>{e(x)}</li>" for x in NEXT[code]) + "</ul>"]
    for vc, (ver, day) in sorted(RELEASES.items(), reverse=True):
        f = META / lang_dir / "changelogs" / f"{vc}.txt"
        items = [l.lstrip("• ").strip() for l in f.read_text(encoding="utf-8").splitlines() if l.strip()]
        out.append(f'<h3>{ver} <span class="date">{day}</span></h3><ul>' + "".join(f"<li>{e(x)}</li>" for x in items) + "</ul>")
    out.append(f'<h3>0.1.0 <span class="date">2026-12-06</span></h3><p>{e(t["first"])}</p>')
    return "\n".join(out)


def page(code, cat):
    lang_dir, file, privacy, _ = LANGS[code]
    t = T[code]
    short = (META / lang_dir / "short_description.txt").read_text(encoding="utf-8").strip()
    nav = " · ".join(
        f'<a href="{p}"{" aria-current=page" if c == code else ""}>{n}</a>' for c, (_, p, _, n) in LANGS.items())
    redirect = ""
    if code == "en":  # la portada lleva a cada uno a su idioma, una sola vez
        redirect = ("<script>if(!sessionStorage.l){sessionStorage.l=1;var l=(navigator.language||'').slice(0,2);"
                    "var p={es:'es.html',fr:'fr.html',pt:'pt.html'}[l];if(p&&!location.hash)location.replace(p)}</script>")
    return f"""<!doctype html>
<html lang="{code}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>OffArk — {e(short)}</title>
<meta name="description" content="{e(short)}">
<link rel="icon" href="img/icon.png">
<link rel="stylesheet" href="style.css">
{redirect}
</head>
<body>
<main class="wide">
<nav class="langs">{nav}</nav>
<header class="hero">
<img src="img/icon.png" width="72" height="72" alt="">
<div><h1>OffArk</h1><p class="lead">{e(short)}</p>
<p><a class="btn" href="{PLAY}">{t['play']}</a> <a href="{REPO}">{t['code']}</a> · <a href="{privacy}">{t['privacy']}</a></p></div>
</header>
<nav class="toc"><a href="#features">{t['features']}</a> · <a href="#shots">{t['shots']}</a> · <a href="#packs">{t['packs']}</a> · <a href="#news">{t['news']}</a></nav>
<h2 id="shots">{t['shots']}</h2>
<div class="shots">
{screenshots(code, lang_dir)}
</div>
<h2 id="features">{t['features']}</h2>
{description(lang_dir)}
<h2 id="packs">{t['packs']}</h2>
{packs(code, cat)}
<h2 id="news">{t['news']}</h2>
{news(code, lang_dir)}
</main>
</body>
</html>
"""


def main():
    cat = json.loads(CATALOG.read_text(encoding="utf-8"))
    (SITE / "img").mkdir(exist_ok=True)
    Image.open(META / "en-US/images/icon.png").resize((144, 144), Image.LANCZOS).save(SITE / "img/icon.png", optimize=True)
    for code, (_, file, _, _) in LANGS.items():
        (SITE / file).write_text(page(code, cat), encoding="utf-8", newline="\n")
        print("site/" + file)


if __name__ == "__main__":
    main()
