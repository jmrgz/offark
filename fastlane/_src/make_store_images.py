"""Imágenes de la ficha de Google Play: capturas con titular y gráfico de cabecera.

Las capturas en bruto (1080x2160, sacadas del móvil) viven FUERA del repo, en ../pruebas/ficha-play/raw/<idioma>/
junto al repo (o en OFFARK_STORE_RAW): el hook de pre-commit no deja subir capturas del móvil sin enmarcar.
Este script las enmarca con un titular y escribe el resultado en
fastlane/metadata/android/<idioma>/images/ (phoneScreenshots/ y featureGraphic.png).

    python -I fastlane/_src/make_store_images.py            # los 4 idiomas
    python -I fastlane/_src/make_store_images.py es-ES      # solo uno

Necesita Pillow. Fuente: Atkinson Hyperlegible (la de la app, OFL-1.1).
"""
import os
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

HERE = Path(__file__).resolve().parent
REPO = HERE.parent.parent
META = REPO / "fastlane" / "metadata" / "android"
RAW = Path(os.environ.get("OFFARK_STORE_RAW") or REPO.parent / "pruebas" / "ficha-play" / "raw")
FONTS = REPO / "app" / "composeApp" / "src" / "commonMain" / "composeResources" / "font"
BOLD = str(FONTS / "atkinson_bold.ttf")
REG = str(FONTS / "atkinson_regular.ttf")

BG_TOP = (11, 58, 65)       # #0B3A41, el del icono y la cabecera anterior
BG_BOTTOM = (14, 21, 24)    # #0E1518, fondo oscuro de la app
ACCENT = (242, 184, 75)     # #F2B84B
TEXT = (237, 242, 242)
MUTED = (167, 182, 186)

# (fichero en bruto, titular, subtítulo) por idioma, en el orden en que se ven en Play.
SHOTS = {
    "es-ES": [
        ("1_home", "Cuando todo caiga,\nsigue funcionando", "Sin internet, sin cobertura, sin servidores"),
        ("2_cortes", "Qué hacer ahora,\npaso a paso", "Apagones, sin agua, sin red, sin pagos"),
        ("3_guia", "Más de 180 guías\npara sobrevivir", "Agua, fuego, refugio, heridas, comida, nuclear…"),
        ("4_mapa", "Mapas del mundo\nsin conexión", "Calles, relieve, curvas de nivel y rutas"),
        ("5_herramientas", "{tools} herramientas\nque no necesitan red", "SOS, linterna, RCP, brújula, barómetro…"),
        ("6_brujula", "Oriéntate\nsin internet", "Brújula, GPS, coordenadas y estrellas"),
        ("7_traducir", "IA y traductor\ndentro del móvil", "Nada sale de tu móvil"),
    ],
    "en-US": [
        ("1_home", "When everything fails,\nit keeps working", "No internet, no signal, no servers"),
        ("2_cortes", "What to do now,\nstep by step", "Blackouts, no water, no network, no payments"),
        ("3_guia", "180+ guides\nto survive", "Water, fire, shelter, wounds, food, nuclear…"),
        ("4_mapa", "World maps,\nfully offline", "Streets, terrain, contour lines and routes"),
        ("5_herramientas", "{tools} tools that\nneed no network", "SOS, flashlight, CPR, compass, barometer…"),
        ("6_brujula", "Find your way\nwithout internet", "Compass, GPS, coordinates and stars"),
        ("7_traducir", "AI and translator\ninside your phone", "Nothing leaves your phone"),
    ],
    "fr-FR": [
        ("1_home", "Quand tout s’arrête,\nelle fonctionne", "Sans internet, sans réseau, sans serveurs"),
        ("2_cortes", "Que faire maintenant,\nétape par étape", "Panne de courant, d’eau, de réseau, de paiement"),
        ("3_guia", "Plus de 180 guides\npour survivre", "Eau, feu, abri, blessures, nourriture, nucléaire…"),
        ("4_mapa", "Cartes du monde\nhors ligne", "Rues, relief, courbes de niveau et itinéraires"),
        ("5_herramientas", "{tools} outils\nsans réseau", "SOS, lampe, RCP, boussole, baromètre…"),
        ("6_brujula", "Orientez-vous\nsans internet", "Boussole, GPS, coordonnées et étoiles"),
        ("7_traducir", "IA et traducteur\ndans le téléphone", "Rien ne quitte votre téléphone"),
    ],
    "pt-BR": [
        ("1_home", "Quando tudo cair,\nele continua funcionando", "Sem internet, sem sinal, sem servidores"),
        ("2_cortes", "O que fazer agora,\npasso a passo", "Apagão, sem água, sem rede, sem pagamentos"),
        ("3_guia", "Mais de 180 guias\npara sobreviver", "Água, fogo, abrigo, ferimentos, comida, nuclear…"),
        ("4_mapa", "Mapas do mundo\nsem conexão", "Ruas, relevo, curvas de nível e rotas"),
        ("5_herramientas", "{tools} ferramentas\nque não precisam de rede", "SOS, lanterna, RCP, bússola, barômetro…"),
        ("6_brujula", "Oriente-se\nsem internet", "Bússola, GPS, coordenadas e estrelas"),
        ("7_traducir", "IA e tradutor\ndentro do celular", "Nada sai do seu celular"),
    ],
}

# Cartel de la biblioteca (2.ª imagen): lo que cabe en un pendrive. Solo nombres, sin logotipos de terceros, y solo lo que
# el catálogo ofrece en ese idioma (catalog/manifest.yaml).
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
# El idioma de la ficha va primero y marcado.
PICK = {"es-ES": "Elige uno o varios idiomas", "en-US": "Choose one or more languages", "fr-FR": "Choisissez une ou plusieurs langues", "pt-BR": "Escolha um ou mais idiomas"}
PICK_LANGS = {"es-ES": "Español", "en-US": "English", "fr-FR": "Français", "pt-BR": "Português"}
TINTS = {"W": (92, 196, 204), "+": (255, 138, 128), "R": (242, 184, 75), "L": (150, 190, 255), "V": (186, 160, 255), "A": (150, 210, 130), "E": (150, 210, 130)}

FEATURE = {
    "es-ES": ("Cuando todo caiga,\nsigue funcionando.", "Wikipedia · Guías · Mapas · Medicina · IA\nTodo sin internet"),
    "en-US": ("When everything fails,\nit keeps working.", "Wikipedia · Guides · Maps · Medicine · AI\nAll without internet"),
    "fr-FR": ("Quand tout s’arrête,\nelle fonctionne.", "Wikipédia · Guides · Cartes · Médecine · IA\nTout sans internet"),
    "pt-BR": ("Quando tudo cair,\nele continua funcionando.", "Wikipédia · Guias · Mapas · Medicina · IA\nTudo sem internet"),
}

TOOLS_COUNT = "26"  # herramientas de la pestaña Herramientas sin contar Juegos; cambia con --tools N


def gradient(w, h, top=BG_TOP, bottom=BG_BOTTOM):
    img = Image.new("RGB", (w, h), top)
    px = ImageDraw.Draw(img)
    for y in range(h):
        t = y / max(1, h - 1)
        px.line([(0, y), (w, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(top, bottom)))
    return img


def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.width - 1, img.height - 1], radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out


def phone(shot, width):
    """Captura dentro de un marco de móvil sencillo (bisel oscuro y esquinas redondas)."""
    s = shot.resize((width, round(shot.height * width / shot.width)), Image.LANCZOS)
    bezel = round(width * 0.035)
    body = Image.new("RGBA", (s.width + 2 * bezel, s.height + 2 * bezel), (0, 0, 0, 0))
    ImageDraw.Draw(body).rounded_rectangle([0, 0, body.width - 1, body.height - 1], round(width * 0.11), fill=(5, 9, 11, 255),
                                           outline=(60, 80, 86, 255), width=max(2, width // 300))
    body.alpha_composite(rounded(s, round(width * 0.08)), (bezel, bezel))
    return body


def shadow(layer, blur, offset=(0, 18), alpha=150):
    sh = Image.new("RGBA", (layer.width + 4 * blur, layer.height + 4 * blur), (0, 0, 0, 0))
    a = layer.split()[3].point(lambda v: alpha if v else 0)
    sh.paste((0, 0, 0, 255), (2 * blur + offset[0], 2 * blur + offset[1]), a)
    return sh.filter(ImageFilter.GaussianBlur(blur))


def fit_font(draw, lines, path, size, max_w, min_size=40):
    while size > min_size:
        f = ImageFont.truetype(path, size)
        if all(draw.textlength(l, font=f) <= max_w for l in lines):
            return f
        size -= 4
    return ImageFont.truetype(path, min_size)


def screenshot(lang, raw_name, title, sub, out):
    W, H = 1080, 2160
    canvas = gradient(W, H).convert("RGBA")
    d = ImageDraw.Draw(canvas)
    lines = title.replace("{tools}", TOOLS_COUNT).split("\n")
    f_title = fit_font(d, lines, BOLD, 104, W - 140)
    y = 120
    for i, line in enumerate(lines):
        # la primera línea en blanco, la segunda en el acento de la marca
        d.text((W / 2, y), line, font=f_title, fill=TEXT if i == 0 else ACCENT, anchor="ma")
        y += round(f_title.size * 1.12)
    f_sub = fit_font(d, [sub], REG, 46, W - 140, 30)
    d.text((W / 2, y + 26), sub, font=f_sub, fill=MUTED, anchor="ma")
    top = y + 26 + f_sub.size + 70

    shot = Image.open(RAW / lang / f"{raw_name}.jpg").convert("RGB")
    ph = phone(shot, 840)
    x = (W - ph.width) // 2
    sh = shadow(ph, 30)
    canvas.alpha_composite(sh, (x - 60, top - 60))
    canvas.alpha_composite(ph, (x, top))   # el móvil sigue por debajo del borde, a propósito
    canvas.convert("RGB").save(out, quality=92)


def library(lang, out):
    """Cartel: titular, las bibliotecas como tarjetas y un pendrive del que salen."""
    W, H = 1080, 2160
    canvas = gradient(W, H).convert("RGBA")
    d = ImageDraw.Draw(canvas)
    title, sub, cards, foot, note = LIBRARY[lang]
    lines = title.split("\n")
    f_title = fit_font(d, lines, BOLD, 116, W - 120)
    y = 110
    for i, line in enumerate(lines):
        d.text((W / 2, y), line, font=f_title, fill=TEXT if i == 0 else ACCENT, anchor="ma")
        y += round(f_title.size * 1.12)
    d.text((W / 2, y + 24), sub, font=fit_font(d, [sub], REG, 46, W - 120, 30), fill=MUTED, anchor="ma")
    y += 130
    for key, name, text, size in cards:
        tint = TINTS[key]
        d.rounded_rectangle([60, y, W - 60, y + 190], 44, fill=(24, 34, 39), outline=(52, 72, 78), width=3)
        d.ellipse([92, y + 35, 212, y + 155], fill=tuple(round(c * .28) for c in tint))
        if key == "+":
            d.rounded_rectangle([143, y + 65, 161, y + 125], 6, fill=tint)
            d.rounded_rectangle([122, y + 86, 182, y + 104], 6, fill=tint)
        else:                       # un libro abierto, igual para todas
            for side in (-1, 1):
                d.polygon([(152, y + 76), (152 + side * 36, y + 66), (152 + side * 36, y + 116), (152, y + 126)], outline=tint, width=6)
        f_size = ImageFont.truetype(BOLD, 40)
        w_size = d.textlength(size, font=f_size)
        d.text((W - 96, y + 58), size, font=f_size, fill=tint, anchor="rm")
        d.text((244, y + 60), name, font=fit_font(d, [name], BOLD, 54, W - 96 - 244 - w_size - 24, 34), fill=TEXT, anchor="lm")
        d.text((244, y + 128), text, font=fit_font(d, [text], REG, 42, W - 96 - 244, 28), fill=MUTED, anchor="lm")
        y += 208
    # idiomas
    y += 12
    d.text((W / 2, y), PICK[lang], font=ImageFont.truetype(BOLD, 42), fill=TEXT, anchor="ma")
    y += 68
    names = [PICK_LANGS[lang]] + [n for k, n in PICK_LANGS.items() if k != lang]
    f_l = ImageFont.truetype(BOLD, 36)
    widths = [d.textlength(n, font=f_l) + 60 for n in names]
    x = (W - sum(widths) - 18 * 3) / 2
    for i, (n, w) in enumerate(zip(names, widths)):
        d.rounded_rectangle([x, y, x + w, y + 70], 35, fill=TINTS["W"] if i == 0 else (24, 34, 39), outline=TINTS["W"], width=3)
        d.text((x + w / 2, y + 35), n, font=f_l, fill=(16, 24, 27) if i == 0 else TEXT, anchor="mm")
        x += w + 18
    # pendrive
    y += 70 + 44
    d.rounded_rectangle([250, y, 700, y + 170], 40, fill=ACCENT)
    d.rectangle([700, y + 28, 840, y + 142], fill=(205, 214, 216))
    for k in (50, 96):
        d.rectangle([752, y + k, 788, y + k + 26], fill=(60, 74, 80))
    canvas.alpha_composite(dark_logo(116), (290, y + 27))
    d.text((430, y + 85), "OffArk", font=ImageFont.truetype(BOLD, 66), fill=(16, 24, 27), anchor="lm")
    y += 170
    d.text((W / 2, y + 44), foot, font=fit_font(d, [foot], BOLD, 54, W - 120), fill=TEXT, anchor="ma")
    d.text((W / 2, y + 122), note, font=ImageFont.truetype(REG, 38), fill=MUTED, anchor="ma")
    canvas.convert("RGB").save(out, quality=92)


def dark_logo(size):
    """El símbolo de OffArk sobre círculo oscuro (geometría de icon.svg, viewBox 48), dibujado a 4x."""
    S = size * 4
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    d.ellipse([0, 0, S - 1, S - 1], fill=(16, 24, 27, 255))
    k = S / 48 * 0.62           # el símbolo ocupa ~62 % del círculo
    ox = oy = S * 0.19
    p = lambda x, y: (ox + x * k, oy + y * k)
    # gota: círculo + punta
    cx, cy, r = 24, 17.5, 7.5
    d.ellipse([p(cx - r, cy - r), p(cx + r, cy + r)], fill=(232, 163, 61, 255))
    d.polygon([p(24, 5.5), p(30.4, 13.6), p(17.6, 13.6)], fill=(232, 163, 61, 255))
    # cuenco
    d.polygon([p(5, 28), p(43, 28), p(38.6, 38.3), p(36.5, 40.4), p(34.5, 41), p(13.5, 41), p(11.5, 40.4), p(9.4, 38.3)],
              fill=(92, 196, 204, 255))
    return img.resize((size, size), Image.LANCZOS)


def feature(lang, out):
    W, H = 1024, 500
    canvas = gradient(W, H, BG_TOP, (8, 30, 35)).convert("RGBA")
    d = ImageDraw.Draw(canvas)
    # logo pequeño + nombre
    canvas.alpha_composite(dark_logo(96), (56, 52))
    f_name = ImageFont.truetype(BOLD, 56)
    d.text((168, 100), "Off", font=f_name, fill=TEXT, anchor="lm")
    d.text((168 + d.textlength("Off", font=f_name), 100), "Ark", font=f_name, fill=ACCENT, anchor="lm")

    title, sub = FEATURE[lang]
    t_lines = title.split("\n")
    f_t = fit_font(d, t_lines, BOLD, 60, 560, 36)
    y = 190
    for i, line in enumerate(t_lines):
        d.text((58, y), line, font=f_t, fill=TEXT if i == 0 else ACCENT)
        y += round(f_t.size * 1.15)
    f_s = ImageFont.truetype(REG, 26)
    for line in sub.split("\n"):
        y += 8
        d.text((60, y + 14), line, font=f_s, fill=MUTED)
        y += 34

    shot = Image.open(RAW / lang / "1_home.jpg").convert("RGB")
    ph = phone(shot, 300).rotate(-8, resample=Image.BICUBIC, expand=True)
    canvas.alpha_composite(shadow(ph, 20, (0, 10), 170), (640, 20))
    canvas.alpha_composite(ph, (700, 70))
    canvas.convert("RGB").save(out)


def main(argv):
    global TOOLS_COUNT
    if "--tools" in argv:
        TOOLS_COUNT = argv[argv.index("--tools") + 1]
        del argv[argv.index("--tools"):argv.index("--tools") + 2]
    langs = argv or list(SHOTS)
    for lang in langs:
        out_dir = META / lang / "images" / "phoneScreenshots"
        out_dir.mkdir(parents=True, exist_ok=True)
        for old in out_dir.glob("*.jpg"):
            old.unlink()
        # Play las ordena por nombre: portada, biblioteca y el resto de capturas.
        shots = SHOTS[lang]
        library(lang, out_dir / "2_biblioteca.jpg")
        for i, (raw_name, title, sub) in enumerate(shots):
            screenshot(lang, raw_name, title, sub, out_dir / f"{i + 1 if i == 0 else i + 2}_{raw_name.split('_', 1)[1]}.jpg")
        feature(lang, META / lang / "images" / "featureGraphic.png")
        print(lang, "ok")


if __name__ == "__main__":
    main(sys.argv[1:])
