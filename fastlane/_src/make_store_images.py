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
sys.path.insert(0, str(HERE))   # también con python -I
import posters  # noqa: E402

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

FEATURE = {
    "es-ES": ("Cuando todo caiga,\nsigue funcionando.", "Wikipedia · Guías · Mapas · Medicina · IA\nTodo sin internet"),
    "en-US": ("When everything fails,\nit keeps working.", "Wikipedia · Guides · Maps · Medicine · AI\nAll without internet"),
    "fr-FR": ("Quand tout s’arrête,\nelle fonctionne.", "Wikipédia · Guides · Cartes · Médecine · IA\nTout sans internet"),
    "pt-BR": ("Quando tudo cair,\nele continua funcionando.", "Wikipédia · Guias · Mapas · Medicina · IA\nTudo sem internet"),
}

# Posición en Play de cada captura. "2_cortes" y "6_brujula" quedan fuera: no caben y las cubren guías y herramientas.
PLAY_ORDER = [(1, "1_home"), (5, "3_guia"), (6, "4_mapa"), (7, "5_herramientas"), (8, "7_traducir")]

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
        # Play las ordena por nombre y admite 8: portada, tres carteles y cuatro capturas.
        kit = dict(gradient=gradient, fit=fit_font, logo=dark_logo, bold=BOLD, reg=REG, text=TEXT, muted=MUTED, accent=ACCENT)
        # 0.1.3: el centinela (beta), cuarto, tras biblioteca y pendrive; el cartel del campo sale (máximo 8 imágenes)
        posters.library(kit, lang, out_dir / "2_biblioteca.jpg")
        posters.drive(kit, lang, out_dir / "3_pendrive.jpg")
        posters.sentinel(kit, lang, out_dir / "4_centinela.jpg")
        shots = {raw: (title, sub) for raw, title, sub in SHOTS[lang]}
        for n, raw in PLAY_ORDER:
            screenshot(lang, raw, *shots[raw], out_dir / f"{n}_{raw.split('_', 1)[1]}.jpg")
        feature(lang, META / lang / "images" / "featureGraphic.png")
        print(lang, "ok")


if __name__ == "__main__":
    main(sys.argv[1:])
