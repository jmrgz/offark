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
RELEASES = {5: ("0.1.3", "2026-12-18"), 3: ("0.1.1", "2026-12-17")}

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
        "Fotos por sonido (SSTV): manda y recibe imágenes por el altavoz, por un walkie o por radio.",
        "Mensajes por sonido: textos cortos en tonos de móvil a móvil o por walkie.",
        "Leer Morse con la cámara: apunta a una luz que parpadea y la app lo descifra.",
        "Documentos importantes: fotos del DNI, pasaporte, seguros o recetas, guardadas cifradas.",
        "Centinela: historial cifrado, foto de la alarma, armado por horario y vigilabebés (avisa del llanto y deja escuchar en directo si lo permites).",
        "Biblioteca por wifi: cualquier navegador de tu red lee las bibliotecas de tu móvil.",
        "Cartel wifi: tu aviso aparece como nombre de una red wifi y cualquier móvil cerca lo lee sin instalar nada.",
        "Baliza SOS por Bluetooth: tu móvil dice «estoy aquí» y otro con OffArk la encuentra y te guía hasta ella.",
        "Archivos por QR: pasa un PDF, un contacto o un mapa de pantalla a cámara, sin red ni emparejar.",
        "Tonos del teclado (DTMF): toca y lee los tonos que usan walkies, repetidores y centralitas.",
        "Modo discreto: los mensajes por sonido en ultrasonido, casi inaudibles para los adultos, a pocos metros.",
        "Texto de la onda corta: lee RTTY y PSK31 desde el altavoz de un receptor (solo recibir).",
        "Plantas y setas peligrosas (beta): guías por regiones con fotos, con qué se confunden y qué hacer si alguien se intoxica.",
        "Barómetro: previsión de las próximas horas y aviso de tormenta con la app cerrada, si tu móvil tiene barómetro.",
        "Cómo llegar a pie sin internet, por las calles y caminos de tus mapas, con tiempos aproximados en bici y coche y aviso si te desvías.",
        "Archivos por QR: las fotos grandes se ofrecen reducidas para poder pasarlas, sin su ubicación.",
        "Tableros: avisos y kanban para tu grupo por wifi, desde cualquier navegador y sin internet.",
        "Aviso si no vuelvo: si no confirmas a tiempo, manda un SOS con tu posición a tus contactos.",
        "Detector de caídas: si te caes o no te mueves, suena y avisa a tus contactos.",
        "Turnos de guardia, sismógrafo y recordatorios de temporizadores, tomas y caducidades con la app cerrada.",
        "Centinela con cámara en directo desde el móvil guardia.",
        "Seguir una ruta con aviso al salirte del camino y perfil de altura.",
        "Puntos del mapa y dibujos de la pizarra por QR; informar de un error en cualquier guía.",
        "Mensajes: lee los QR con la cámara en directo, al instante, también desde otra pantalla.",
        "Fotos por sonido: recibe también los modos Martin, Scottie y PD de los radioaficionados.",
    ],
    "en": [
        "Photos by sound (SSTV): send and receive pictures through the speaker, a walkie-talkie or a radio.",
        "Sound messages: short texts as tones from phone to phone or over a walkie-talkie.",
        "Read Morse with the camera: point it at a blinking light and the app decodes it.",
        "Important documents: photos of your ID, passport, insurance or prescriptions, stored encrypted.",
        "Sentinel: encrypted history, a photo with each alarm, scheduled arming and a baby monitor (warns of crying and lets you listen live if you allow it).",
        "Library over Wi-Fi: any browser on your network can read the libraries on your phone.",
        "Wi-Fi sign: your notice appears as the name of a Wi-Fi network and any phone nearby reads it without installing anything.",
        "Bluetooth SOS beacon: your phone says “I am here” and another with OffArk finds it and guides you to it.",
        "Files by QR: pass a PDF, a contact or a map from screen to camera, with no network or pairing.",
        "Keypad tones (DTMF): play and read the tones used by walkie-talkies, repeaters and switchboards.",
        "Discreet mode: sound messages in ultrasound, nearly inaudible to adults, over a few metres.",
        "Short-wave text: reads RTTY and PSK31 from a receiver’s speaker (receive only).",
        "Dangerous plants and mushrooms (beta): guides by region with photos, what they are mistaken for and what to do if someone is poisoned.",
        "Barometer: an outlook for the next hours and a storm warning with the app closed, if your phone has a barometer.",
        "Walking directions offline, on the streets and paths of your maps, with rough bike and car times and an alert if you stray.",
        "Files by QR: big photos are offered smaller so they can be sent, without their location.",
        "Boards: notices and kanban for your group over Wi-Fi, from any browser and with no internet.",
        "Alert if I don't return: if you do not confirm in time, it sends an SOS with your position to your contacts.",
        "Fall detector: if you fall or stop moving, it rings and alerts your contacts.",
        "Watch shifts, a seismograph and reminders for timers, doses and expiry dates with the app closed.",
        "Sentinel with a live camera from the guard phone.",
        "Follow a route with an off-route alert and an elevation profile.",
        "Map points and whiteboard drawings by QR; report a mistake in any guide.",
        "Messages: read QR codes with the live camera, instantly, even from another screen.",
        "Photos by sound: also receives the radio amateurs' Martin, Scottie and PD modes.",
    ],
    "fr": [
        "Photos par le son (SSTV) : envoyez et recevez des images par le haut-parleur, un talkie-walkie ou une radio.",
        "Messages par le son : textes courts en tonalités, de téléphone à téléphone ou par talkie-walkie.",
        "Lire le Morse avec la caméra : visez une lumière qui clignote et l’appli le déchiffre.",
        "Documents importants : photos de la carte d’identité, du passeport, des assurances ou des ordonnances, gardées chiffrées.",
        "Sentinelle : historique chiffré, photo de l’alarme, armement programmé et babyphone (prévient des pleurs et permet d’écouter en direct si vous l’autorisez).",
        "Bibliothèque par Wi-Fi : n’importe quel navigateur de votre réseau lit les bibliothèques de votre téléphone.",
        "Panneau wifi : votre avis apparaît comme nom d’un réseau wifi et tout téléphone proche le lit sans rien installer.",
        "Balise SOS Bluetooth : votre téléphone dit « je suis là » et un autre avec OffArk la trouve et vous y guide.",
        "Fichiers par QR : passez un PDF, un contact ou une carte de l’écran à la caméra, sans réseau ni appairage.",
        "Tonalités du clavier (DTMF) : jouez et lisez les tonalités des talkies-walkies, relais et standards.",
        "Mode discret : les messages par le son en ultrasons, presque inaudibles pour les adultes, à quelques mètres.",
        "Texte des ondes courtes : lit le RTTY et le PSK31 depuis le haut-parleur d’un récepteur (réception seulement).",
        "Plantes et champignons dangereux (bêta) : guides par région avec photos, ce avec quoi on les confond et que faire en cas d’intoxication.",
        "Baromètre : prévision des prochaines heures et alerte tempête app fermée, si votre téléphone a un baromètre.",
        "Itinéraire à pied hors ligne, par les rues et chemins de vos cartes, avec des temps approximatifs à vélo et en voiture et une alerte si vous déviez.",
        "Fichiers par QR : les grandes photos sont proposées réduites pour pouvoir les envoyer, sans leur position.",
        "Tableaux : annonces et kanban pour votre groupe par Wi-Fi, depuis n’importe quel navigateur et sans internet.",
        "Alerte si je ne reviens pas : sans confirmation à temps, un SOS part avec votre position vers vos contacts.",
        "Détecteur de chutes : en cas de chute ou d’immobilité, il sonne et prévient vos contacts.",
        "Tours de garde, sismographe et rappels de minuteurs, prises et péremptions app fermée.",
        "Sentinelle avec caméra en direct depuis le téléphone gardien.",
        "Suivre un itinéraire avec alerte hors trajet et profil d’altitude.",
        "Points de la carte et dessins du tableau blanc par QR ; signaler une erreur dans n’importe quel guide.",
        "Messages : lisez les QR avec la caméra en direct, instantanément, même sur un autre écran.",
        "Photos par le son : reçoit aussi les modes Martin, Scottie et PD des radioamateurs.",
    ],
    "pt": [
        "Fotos por som (SSTV): envie e receba imagens pelo alto-falante, por um walkie-talkie ou por rádio.",
        "Mensagens por som: textos curtos em tons de celular para celular ou por walkie-talkie.",
        "Ler Morse com a câmera: aponte para uma luz que pisca e o app decifra.",
        "Documentos importantes: fotos do RG, passaporte, seguros ou receitas, guardadas criptografadas.",
        "Sentinela: histórico criptografado, foto do alarme, ativação programada e babá eletrônica (avisa do choro e deixa ouvir ao vivo se você permitir).",
        "Biblioteca por Wi-Fi: qualquer navegador da sua rede lê as bibliotecas do seu celular.",
        "Placa wifi: seu aviso aparece como nome de uma rede Wi-Fi e qualquer celular por perto lê sem instalar nada.",
        "Baliza SOS por Bluetooth: seu celular diz «estou aqui» e outro com o OffArk a encontra e guia você até ela.",
        "Arquivos por QR: passe um PDF, um contato ou um mapa da tela para a câmera, sem rede nem pareamento.",
        "Tons do teclado (DTMF): toque e leia os tons usados por walkie-talkies, repetidoras e centrais.",
        "Modo discreto: as mensagens por som em ultrassom, quase inaudíveis para adultos, a poucos metros.",
        "Texto das ondas curtas: lê RTTY e PSK31 pelo alto-falante de um receptor (só receber).",
        "Plantas e cogumelos perigosos (beta): guias por região com fotos, com o que se confundem e o que fazer se alguém se intoxicar.",
        "Barômetro: previsão das próximas horas e aviso de tempestade com o app fechado, se o seu celular tiver barômetro.",
        "Como chegar a pé sem internet, pelas ruas e trilhas dos seus mapas, com tempos aproximados de bicicleta e carro e aviso se você se desviar.",
        "Arquivos por QR: as fotos grandes são oferecidas reduzidas para poderem ser enviadas, sem a localização.",
        "Quadros: avisos e kanban para o seu grupo por Wi-Fi, de qualquer navegador e sem internet.",
        "Aviso se eu não voltar: se você não confirmar a tempo, manda um SOS com sua posição aos seus contatos.",
        "Detector de quedas: se você cair ou parar de se mexer, toca e avisa seus contatos.",
        "Turnos de guarda, sismógrafo e lembretes de temporizadores, doses e validades com o app fechado.",
        "Sentinela com câmera ao vivo pelo celular guarda.",
        "Seguir uma rota com aviso ao sair dela e perfil de altitude.",
        "Pontos do mapa e desenhos do quadro branco por QR; informar um erro em qualquer guia.",
        "Mensagens: leia os QR com a câmera ao vivo, na hora, até de outra tela.",
        "Fotos por som: recebe também os modos Martin, Scottie e PD dos radioamadores.",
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
