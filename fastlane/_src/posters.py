"""Carteles de la ficha (sin captura): centinela, biblioteca, campo y pendrive. Los usa make_store_images.py.

Solo dibujo propio: ni logotipos ni iconos de terceros. Cada idioma cuenta lo que el catálogo ofrece en ese idioma
(catalog/manifest.yaml); lo que solo existe en inglés se dice.
"""
from PIL import Image, ImageDraw, ImageFilter, ImageFont

TINTS = {"W": (92, 196, 204), "+": (255, 138, 128), "R": (242, 184, 75), "L": (150, 190, 255), "V": (186, 160, 255),
         "G": (150, 210, 130), "A": (242, 184, 75), "C": (92, 196, 204), "J": (255, 138, 128),
         "S": (242, 184, 75), "M": (92, 196, 204), "N": (150, 210, 130)}
ALARM = (229, 83, 75)
CARD, LINE = (24, 34, 39), (52, 72, 78)
DARK = (16, 24, 27)

PICK = {"es-ES": "Elige uno o varios idiomas", "en-US": "Choose one or more languages",
        "fr-FR": "Choisissez une ou plusieurs langues", "pt-BR": "Escolha um ou mais idiomas"}
# El idioma de la ficha va primero y marcado.
PICK_LANGS = {"es-ES": "Español", "en-US": "English", "fr-FR": "Français", "pt-BR": "Português"}

LIBRARY = {
    "es-ES": ("Toda la Wikipedia,\nsin internet", "Y mucho más, en un pendrive, una tarjeta o el móvil", [
        ("W", "Wikipedia entera", "Más de dos millones de artículos, sin fotos", "13 GB"),
        ("+", "Wikipedia de medicina", "Salud y enfermedades, con imágenes", "0,5 GB"),
        ("R", "Manuales de iFixit", "Repara móviles, aparatos y coches", "3,7 GB"),
        ("L", "Project Gutenberg", "Cientos de libros clásicos", "1,8 GB"),
        ("V", "Vikidia y Wikilibros", "Para niños y para estudiar", "0,4 GB")],
        "Coge el pendrive y llévatelo todo", "Packs opcionales y gratuitos"),
    "en-US": ("All of Wikipedia,\nno internet", "And much more, on a USB drive, a card or your phone", [
        ("W", "Full Wikipedia", "Over seven million articles, no pictures", "53 GB"),
        ("+", "Wikipedia medicine", "Health and illness, with pictures", "1.9 GB"),
        ("R", "iFixit manuals", "Repair phones, appliances and cars", "4.3 GB"),
        ("L", "Project Gutenberg fiction", "Classic novels and children’s books", "19 GB"),
        ("V", "Vikidia", "Encyclopedia for children", "0.1 GB")],
        "Grab the drive, take it all with you", "Optional, free packs"),
    "fr-FR": ("Toute Wikipédia,\nsans internet", "Et bien plus, sur clé USB, carte mémoire ou téléphone", [
        ("W", "Wikipédia complète", "Plus de deux millions d’articles, sans photos", "13 Go"),
        ("+", "Wikipédia médecine", "Santé et maladies, avec images", "0,9 Go"),
        ("R", "Manuels iFixit", "Réparez téléphones, appareils et voitures", "3,7 Go"),
        ("L", "Project Gutenberg", "Des milliers de livres classiques", "10,5 Go"),
        ("V", "Vikidia et Wikilivres", "Pour les enfants et pour apprendre", "2,6 Go")],
        "Prenez la clé, emportez tout", "Packs optionnels et gratuits"),
    "pt-BR": ("Toda a Wikipédia,\nsem internet", "E muito mais, no pen drive, no cartão ou no celular", [
        ("W", "Wikipédia inteira", "Mais de um milhão de artigos, sem fotos", "7 GB"),
        ("+", "Wikipédia de medicina", "Saúde e doenças, com imagens", "0,3 GB"),
        ("R", "Manuais do iFixit", "Conserte celulares, aparelhos e carros", "3,7 GB"),
        ("L", "Project Gutenberg", "Centenas de livros clássicos", "0,5 GB"),
        ("V", "Vikidia e Wikilivros", "Para crianças e para estudar", "0,2 GB")],
        "Pegue o pen drive e leve tudo", "Pacotes opcionais e gratuitos"),
}

# Guías que ya van dentro de la app: 11 de cultivo + 10 de animales (huerto_animales) y 13 de comida.
FARM = {
    "es-ES": ("Cultiva y cría,\nsin internet", "Lo básico para vivir del campo, paso a paso", [
        ("G", "Cultivar comida", "Suelo, patatas, trigo, riego y plagas", "11 guías"),
        ("A", "Criar animales", "Gallinas, ovejas, cabras, cerdos y abejas", "10 guías"),
        ("J", "Conservar y cocinar", "Conservas, secado, salazón, ahumado y pan", "13 guías"),
        ("C", "Calculadoras", "Cuánto plantar y cuánto heno guardar", "Incluidas"),
        ("L", "Libros de agricultura", "Cientos de clásicos, en inglés", "4,5 GB")],
        "34 guías, dentro de la app", "Sin descargar nada más. Libros: pack opcional"),
    "en-US": ("Grow and raise food,\nno internet", "The basics of living off the land, step by step", [
        ("G", "Growing food", "Soil, potatoes, wheat, watering and pests", "11 guides"),
        ("A", "Raising animals", "Chickens, sheep, goats, pigs and bees", "10 guides"),
        ("J", "Preserving and cooking", "Canning, drying, curing, smoking and bread", "13 guides"),
        ("C", "Calculators", "How much to plant, how much hay to store", "Included"),
        ("L", "Farming books", "Hundreds of classics", "4.5 GB")],
        "34 guides, inside the app", "Nothing else to download. Books: optional pack"),
    "fr-FR": ("Cultiver et élever,\nsans internet", "Les bases pour vivre de la terre, pas à pas", [
        ("G", "Cultiver", "Sol, pommes de terre, blé, arrosage, ravageurs", "11 guides"),
        ("A", "Élever des animaux", "Poules, moutons, chèvres, cochons, abeilles", "10 guides"),
        ("J", "Conserver et cuisiner", "Bocaux, séchage, salaison, fumage et pain", "13 guides"),
        ("C", "Calculateurs", "Combien planter, combien de foin garder", "Inclus"),
        ("L", "Livres d’agriculture", "Des centaines de classiques, en anglais", "4,5 Go")],
        "34 guides, dans l’application", "Sans autre téléchargement. Livres : pack optionnel"),
    "pt-BR": ("Plante e crie,\nsem internet", "O básico para viver do campo, passo a passo", [
        ("G", "Cultivar comida", "Solo, batata, trigo, rega e pragas", "11 guias"),
        ("A", "Criar animais", "Galinhas, ovelhas, cabras, porcos e abelhas", "10 guias"),
        ("J", "Conservar e cozinhar", "Conservas, secagem, salga, defumação e pão", "13 guias"),
        ("C", "Calculadoras", "Quanto plantar e quanto feno guardar", "Incluídas"),
        ("L", "Livros de agricultura", "Centenas de clássicos, em inglês", "4,5 GB")],
        "34 guias, dentro do app", "Sem baixar mais nada. Livros: pacote opcional"),
}

# Modo centinela (0.1.3, beta): un móvil vigila, otro avisa. (título, subtítulo, vigía, guardia, tarjetas, beta)
SENTINEL = {
    "es-ES": ("Tu casa vigilada,\nsin internet", "Un móvil viejo vigila; el tuyo te avisa", ("Armado", "vigilando"), ("¡Alarma!", "Ruido en «Salón»"), [
        ("S", "Oye ruidos y golpes", "Puertas, cristales, pasos"),
        ("M", "Ve movimiento", "Con la cámara, en la zona que elijas"),
        ("N", "Te avisa sin internet", "Por wifi o la red entre móviles")],
        "MODO CENTINELA · BETA"),
    "en-US": ("Your home on watch,\nno internet", "An old phone keeps watch; yours gets the alert", ("Armed", "watching"), ("Alarm!", "Noise in “Living room”"), [
        ("S", "Hears noises and knocks", "Doors, glass, footsteps"),
        ("M", "Sees movement", "With the camera, in the area you choose"),
        ("N", "Alerts you, no internet", "Over Wi-Fi or the phone-to-phone network")],
        "SENTINEL MODE · BETA"),
    "fr-FR": ("Votre maison surveillée,\nsans internet", "Un vieux téléphone surveille ; le vôtre vous prévient", ("Armé", "surveille"), ("Alarme !", "Bruit dans « Salon »"), [
        ("S", "Entend bruits et coups", "Portes, vitres, pas"),
        ("M", "Voit le mouvement", "Avec la caméra, dans la zone choisie"),
        ("N", "Prévient sans internet", "Par Wi-Fi ou le réseau entre téléphones")],
        "MODE SENTINELLE · BÊTA"),
    "pt-BR": ("Sua casa vigiada,\nsem internet", "Um celular antigo vigia; o seu avisa você", ("Armado", "vigiando"), ("Alarme!", "Ruído na «Sala»"), [
        ("S", "Ouve ruídos e batidas", "Portas, vidros, passos"),
        ("M", "Vê movimento", "Com a câmera, na área que você escolher"),
        ("N", "Avisa sem internet", "Pelo Wi-Fi ou pela rede entre celulares")],
        "MODO SENTINELA · BETA"),
}

DRIVE = {
    "es-ES": ("Todo en un pendrive,\nlisto para rescatar", "Si hay que salir corriendo, tu biblioteca va contigo", [
        ("Prepáralo con internet", "Elige bibliotecas, mapas e IA en tu idioma"),
        ("Guárdalo en tu mochila", "Las bibliotecas no ocupan sitio en el móvil"),
        ("Conéctalo a un Android", "Lleva OffArk dentro, listo para instalar")],
        "También en una tarjeta de memoria"),
    "en-US": ("Everything on a USB drive,\nready to grab", "If you have to leave in a hurry, your library goes too", [
        ("Prepare it while online", "Choose libraries, maps and AI in your language"),
        ("Keep it in your bag", "Libraries take no space on your phone"),
        ("Plug it into an Android", "It carries OffArk, ready to install")],
        "Also on a memory card"),
    "fr-FR": ("Tout sur une clé USB,\nprête à emporter", "S’il faut partir vite, votre bibliothèque vous suit", [
        ("Préparez-la avec internet", "Bibliothèques, cartes et IA dans votre langue"),
        ("Gardez-la dans votre sac", "Les bibliothèques n’occupent pas le téléphone"),
        ("Branchez-la à un Android", "Elle contient OffArk, prêt à installer")],
        "Aussi sur une carte mémoire"),
    "pt-BR": ("Tudo em um pen drive,\npronto para levar", "Se for preciso sair correndo, sua biblioteca vai junto", [
        ("Prepare com internet", "Escolha bibliotecas, mapas e IA no seu idioma"),
        ("Guarde na mochila", "As bibliotecas não ocupam espaço no celular"),
        ("Conecte a um Android", "Ele leva o OffArk, pronto para instalar")],
        "Também em um cartão de memória"),
}


def _font(path, size):
    return ImageFont.truetype(path, size)


def usb(k, length, bold):
    """Pendrive USB-A: conector metálico con sus dos ventanas, cuello, cuerpo con el símbolo USB y anilla de llavero."""
    z = 3
    W, H = 1120 * z, 360 * z
    im = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    r = lambda *v: [x * z for x in v]
    # anilla de llavero, por detrás del cuerpo
    d.ellipse(r(8, 108, 152, 252), outline=(150, 163, 168), width=15 * z)
    d.arc(r(12, 112, 148, 248), 190, 300, fill=(228, 235, 236), width=6 * z)
    # conector: degradado de metal
    x0, x1, y0, y1 = 780, 1090, 82, 278
    for y in range(y0 * z, y1 * z):
        t = (y / z - y0) / (y1 - y0)
        v = 150 + 100 * (1 - abs(t - 0.3) / 0.7) if t > 0.3 else 170 + 80 * t / 0.3
        d.line([(x0 * z, y), (x1 * z, y)], fill=(int(v * .95), int(v * .98), int(min(v, 255))))
    d.rectangle(r(x0, y0, x1, y1), outline=(96, 110, 116), width=5 * z)
    d.line(r(x1 - 16, y0 + 4, x1 - 16, y1 - 4), fill=(120, 134, 140), width=3 * z)
    for y in (116, 196):
        d.rectangle(r(930, y, 990, y + 48), fill=(38, 48, 53), outline=(84, 98, 104), width=4 * z)
    # cuello y cuerpo
    d.rounded_rectangle(r(742, 62, 800, 298), 12 * z, fill=(44, 56, 62))
    d.rounded_rectangle(r(96, 30, 768, 330), 62 * z, fill=k["accent"])
    d.rounded_rectangle(r(96, 30, 768, 330), 62 * z, outline=(176, 126, 36), width=6 * z)
    d.rounded_rectangle(r(134, 46, 730, 78), 16 * z, fill=(252, 214, 132))
    d.ellipse(r(112, 154, 164, 206), fill=(11, 40, 45), outline=(176, 126, 36), width=5 * z)
    # logo y nombre
    logo = k["logo"](132 * z)
    im.alpha_composite(logo, (186 * z, 114 * z))
    d.text((340 * z, 152 * z), "OffArk", font=_font(bold, 84 * z), fill=DARK, anchor="lm")
    # símbolo USB (tridente), dibujado
    sx, sy = 348, 238
    ln = lambda *p: d.line(r(*p), fill=DARK, width=9 * z, joint="curve")
    d.ellipse(r(sx - 4, sy - 15, sx + 26, sy + 15), fill=DARK)
    ln(sx + 20, sy, sx + 190, sy)
    d.polygon(r(sx + 186, sy - 17, sx + 222, sy, sx + 186, sy + 17), fill=DARK)
    ln(sx + 52, sy, sx + 84, sy - 30, sx + 124, sy - 30)
    d.ellipse(r(sx + 118, sy - 43, sx + 144, sy - 17), fill=DARK)
    ln(sx + 84, sy, sx + 116, sy + 30, sx + 150, sy + 30)
    d.rectangle(r(sx + 146, sy + 18, sx + 170, sy + 42), fill=DARK)
    d.text((612 * z, 238 * z), "USB", font=_font(bold, 50 * z), fill=DARK, anchor="lm")
    return im.resize((length, round(length * H / W)), Image.LANCZOS)


def _place(canvas, layer, x, y):
    a = layer.split()[3].point(lambda v: v * 150 // 255)
    sh = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    sh.paste((0, 0, 0, 255), (x + 4, y + 18), a)
    canvas.alpha_composite(sh.filter(ImageFilter.GaussianBlur(16)))
    canvas.alpha_composite(layer, (x, y))


def _icon(d, key, cx, cy, tint):
    if key == "+":
        d.rounded_rectangle([cx - 9, cy - 30, cx + 9, cy + 30], 6, fill=tint)
        d.rounded_rectangle([cx - 30, cy - 9, cx + 30, cy + 9], 6, fill=tint)
    elif key == "G":        # brote
        d.line([(cx, cy + 34), (cx, cy - 4)], fill=tint, width=7)
        d.polygon([(cx, cy), (cx - 12, cy - 22), (cx - 38, cy - 26), (cx - 30, cy - 4)], fill=tint)
        d.polygon([(cx, cy - 8), (cx + 10, cy - 32), (cx + 36, cy - 38), (cx + 30, cy - 14)], fill=tint)
    elif key == "A":        # huella
        d.ellipse([cx - 22, cy - 4, cx + 22, cy + 32], fill=tint)
        for x, y in ((-32, -8), (-13, -30), (13, -30), (32, -8)):
            d.ellipse([cx + x - 10, cy + y - 12, cx + x + 10, cy + y + 12], fill=tint)
    elif key == "J":        # tarro
        d.rounded_rectangle([cx - 22, cy - 36, cx + 22, cy - 24], 4, fill=tint)
        d.rounded_rectangle([cx - 28, cy - 18, cx + 28, cy + 36], 12, outline=tint, width=7)
        d.rectangle([cx - 18, cy + 6, cx + 18, cy + 26], fill=tint)
    elif key == "C":        # calculadora
        d.rounded_rectangle([cx - 27, cy - 36, cx + 27, cy + 36], 9, outline=tint, width=6)
        d.rectangle([cx - 15, cy - 24, cx + 15, cy - 10], fill=tint)
        for x in (-12, 4):
            for y in (2, 17):
                d.rectangle([cx + x, cy + y, cx + x + 9, cy + y + 9], fill=tint)
    elif key == "S":        # altavoz con ondas
        d.polygon([(cx - 34, cy - 12), (cx - 18, cy - 12), (cx + 2, cy - 30), (cx + 2, cy + 30), (cx - 18, cy + 12), (cx - 34, cy + 12)], fill=tint)
        for r in (16, 30):
            d.arc([cx + 2 - r, cy - r, cx + 2 + r, cy + r], -50, 50, fill=tint, width=6)
    elif key == "M":        # cámara
        d.rounded_rectangle([cx - 36, cy - 22, cx + 36, cy + 30], 10, outline=tint, width=6)
        d.rectangle([cx - 14, cy - 32, cx + 14, cy - 22], fill=tint)
        d.ellipse([cx - 15, cy - 11, cx + 15, cy + 19], outline=tint, width=6)
    elif key == "N":        # ondas de red
        for r in (12, 26, 40):
            d.arc([cx - r, cy + 22 - r, cx + r, cy + 22 + r], 225, 315, fill=tint, width=6)
        d.ellipse([cx - 7, cy + 15, cx + 7, cy + 29], fill=tint)
    else:                   # libro abierto
        for side in (-1, 1):
            d.polygon([(cx, cy - 19), (cx + side * 36, cy - 29), (cx + side * 36, cy + 21), (cx, cy + 31)], outline=tint, width=6)


def _head(k, title, sub):
    W, H = 1080, 2160
    canvas = k["gradient"](W, H).convert("RGBA")
    d = ImageDraw.Draw(canvas)
    lines = title.split("\n")
    f = k["fit"](d, lines, k["bold"], 116, W - 120)
    y = 96
    for i, line in enumerate(lines):
        d.text((W / 2, y), line, font=f, fill=k["text"] if i == 0 else k["accent"], anchor="ma")
        y += round(f.size * 1.12)
    d.text((W / 2, y + 24), sub, font=k["fit"](d, [sub], k["reg"], 46, W - 120, 30), fill=k["muted"], anchor="ma")
    return canvas, d, y + 118


def _cards(k, d, cards, y, pitch):
    W = 1080
    h = pitch - 18
    for key, name, text, size in cards:
        tint = TINTS[key]
        mid = y + h // 2
        d.rounded_rectangle([60, y, W - 60, y + h], 44, fill=CARD, outline=LINE, width=3)
        d.ellipse([92, mid - 60, 212, mid + 60], fill=tuple(round(c * .28) for c in tint))
        _icon(d, key, 152, mid, tint)
        f_size = _font(k["bold"], 40)
        w_size = d.textlength(size, font=f_size)
        d.text((W - 96, mid - 37), size, font=f_size, fill=tint, anchor="rm")
        d.text((244, mid - 35), name, font=k["fit"](d, [name], k["bold"], 54, W - 340 - w_size - 24, 34), fill=k["text"], anchor="lm")
        d.text((244, mid + 33), text, font=k["fit"](d, [text], k["reg"], 42, W - 340, 28), fill=k["muted"], anchor="lm")
        y += pitch
    return y


def library(k, lang, out):
    title, sub, cards, foot, note = LIBRARY[lang]
    canvas, d, y = _head(k, title, sub)
    y = _cards(k, d, cards, y, 200) + 8
    W = 1080
    d.text((W / 2, y), PICK[lang], font=_font(k["bold"], 42), fill=k["text"], anchor="ma")
    y += 64
    names = [PICK_LANGS[lang]] + [n for c, n in PICK_LANGS.items() if c != lang]
    f = _font(k["bold"], 36)
    widths = [d.textlength(n, font=f) + 60 for n in names]
    x = (W - sum(widths) - 54) / 2
    for i, (n, w) in enumerate(zip(names, widths)):
        d.rounded_rectangle([x, y, x + w, y + 68], 34, fill=TINTS["W"] if i == 0 else CARD, outline=TINTS["W"], width=3)
        d.text((x + w / 2, y + 34), n, font=f, fill=DARK if i == 0 else k["text"], anchor="mm")
        x += w + 18
    y += 68
    stick = usb(k, 780, k["bold"]).rotate(5, resample=Image.BICUBIC, expand=True)
    _place(canvas, stick, (W - stick.width) // 2, y + 18)
    y += 18 + stick.height
    d = ImageDraw.Draw(canvas)
    d.text((W / 2, y + 12), foot, font=k["fit"](d, [foot], k["bold"], 54, W - 120), fill=k["text"], anchor="ma")
    d.text((W / 2, y + 84), note, font=_font(k["reg"], 38), fill=k["muted"], anchor="ma")
    canvas.convert("RGB").save(out, quality=92)


def farm(k, lang, out):
    title, sub, cards, foot, note = FARM[lang]
    canvas, d, y = _head(k, title, sub)
    y = _cards(k, d, cards, y + 10, 244) + 50
    d.rounded_rectangle([60, y, 1020, y + 210], 44, fill=TINTS["G"])
    d.text((540, y + 76), foot, font=k["fit"](d, [foot], k["bold"], 68, 860), fill=DARK, anchor="mm")
    d.text((540, y + 148), note, font=k["fit"](d, [note], k["reg"], 38, 880, 24), fill=DARK, anchor="mm")
    canvas.convert("RGB").save(out, quality=92)


def drive(k, lang, out):
    title, sub, steps, foot = DRIVE[lang]
    canvas, d, y = _head(k, title, sub)
    stick = usb(k, 960, k["bold"]).rotate(12, resample=Image.BICUBIC, expand=True)
    _place(canvas, stick, (1080 - stick.width) // 2, y + 40)
    y += 40 + stick.height + 60
    d = ImageDraw.Draw(canvas)
    for i, (name, text) in enumerate(steps):
        d.rounded_rectangle([60, y, 1020, y + 236], 44, fill=CARD, outline=LINE, width=3)
        d.ellipse([96, y + 54, 224, y + 182], fill=k["accent"])
        d.text((160, y + 118), str(i + 1), font=_font(k["bold"], 78), fill=DARK, anchor="mm")
        d.text((262, y + 80), name, font=k["fit"](d, [name], k["bold"], 62, 720, 36), fill=k["text"], anchor="lm")
        d.text((262, y + 158), text, font=k["fit"](d, [text], k["reg"], 44, 720, 28), fill=k["muted"], anchor="lm")
        y += 262
    d.text((540, y + 50), foot, font=_font(k["bold"], 46), fill=k["accent"], anchor="ma")
    canvas.convert("RGB").save(out, quality=92)


def _shield(d, cx, cy, r, fill):
    d.polygon([(cx, cy - r), (cx + r * .82, cy - r * .62), (cx + r * .74, cy + r * .2), (cx, cy + r), (cx - r * .74, cy + r * .2),
               (cx - r * .82, cy - r * .62)], fill=fill)


def _mini_phone(k, w, h, bg, draw):
    """A drawn phone (no screenshot): dark body, screen of colour [bg], [draw](d, x0, y0, x1, y1) paints the screen."""
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([0, 0, w - 1, h - 1], round(w * .12), fill=(5, 9, 11, 255), outline=(70, 90, 96, 255), width=4)
    m = round(w * .06)
    d.rounded_rectangle([m, m * 1.6, w - m, h - m * 1.6], round(w * .07), fill=bg)
    draw(d, m, m * 1.6, w - m, h - m * 1.6)
    return im


def sentinel_pair(k, lang, alarm=True):
    """The two drawn phones of the sentinel: the one on watch and the guard's, in alarm or still waiting; with the waves
    between them when [alarm]. Also a scene of the store video."""
    _, _, watch, guard, _, _ = SENTINEL[lang]
    W, pw, ph = 1080, 330, 600

    def watch_screen(d, x0, y0, x1, y1):
        cx = (x0 + x1) / 2
        _shield(d, cx, y0 + 170, 82, TINTS["C"])
        d.rounded_rectangle([cx - 8, y0 + 120, cx + 8, y0 + 186], 6, fill=DARK)
        d.ellipse([cx - 9, y0 + 200, cx + 9, y0 + 218], fill=DARK)
        d.text((cx, y0 + 300), watch[0], font=_font(k["bold"], 50), fill=ALARM, anchor="ma")
        d.text((cx, y0 + 362), watch[1], font=_font(k["reg"], 38), fill=k["text"], anchor="ma")

    def guard_screen(d, x0, y0, x1, y1):
        cx = (x0 + x1) / 2
        if not alarm:
            d.ellipse([cx - 14, y0 + 170, cx + 14, y0 + 198], fill=TINTS["G"])
            return
        d.ellipse([cx - 80, y0 + 90, cx + 80, y0 + 250], fill=(255, 255, 255))
        d.rounded_rectangle([cx - 11, y0 + 120, cx + 11, y0 + 196], 8, fill=ALARM)
        d.ellipse([cx - 12, y0 + 208, cx + 12, y0 + 232], fill=ALARM)
        d.text((cx, y0 + 300), guard[0], font=k["fit"](d, [guard[0]], k["bold"], 52, x1 - x0 - 30, 30), fill=(255, 255, 255), anchor="ma")
        d.text((cx, y0 + 366), guard[1], font=k["fit"](d, [guard[1]], k["reg"], 34, x1 - x0 - 30, 22), fill=(255, 235, 230), anchor="ma")

    left = _mini_phone(k, pw, ph, (14, 21, 24, 255), watch_screen).rotate(-6, resample=Image.BICUBIC, expand=True)
    right = _mini_phone(k, pw, ph, (ALARM if alarm else (14, 21, 24)) + (255,), guard_screen).rotate(6, resample=Image.BICUBIC, expand=True)
    h = max(left.height, right.height) + 60
    im = Image.new("RGBA", (W, h), (0, 0, 0, 0))
    _place(im, left, 80, 10)
    _place(im, right, W - 80 - right.width, 10)
    if alarm:
        d = ImageDraw.Draw(im)
        cy = 10 + ph // 2
        for i, r in enumerate((40, 80, 120)):
            d.arc([W / 2 - 40 - r, cy - r, W / 2 - 40 + r, cy + r], -40, 40, fill=k["accent"], width=10 - i * 2)
    return im


def sentinel(k, lang, out):
    title, sub, watch, guard, cards, badge = SENTINEL[lang]
    canvas, d, y = _head(k, title, sub)
    W = 1080
    pair = sentinel_pair(k, lang)
    canvas.alpha_composite(pair, (0, y + 50))
    d = ImageDraw.Draw(canvas)
    y += 50 + pair.height + 10
    y = _cards(k, d, [c + ("",) for c in cards], y, 216) + 40
    f = _font(k["bold"], 44)
    bw = d.textlength(badge, font=f) + 80
    d.rounded_rectangle([(W - bw) / 2, y, (W + bw) / 2, y + 84], 42, fill=k["accent"])
    d.text((W / 2, y + 42), badge, font=f, fill=DARK, anchor="mm")
    canvas.convert("RGB").save(out, quality=92)
