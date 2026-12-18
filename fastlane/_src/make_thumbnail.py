"""Miniatura de YouTube del vídeo de la ficha (1280x720): promo general de la app, no de una función.

    python -I fastlane/_src/make_thumbnail.py            # los 4 idiomas
    python -I fastlane/_src/make_thumbnail.py es-ES      # solo uno

Sale en ../entrega-video/miniaturas/miniatura-<idioma>.jpg (fuera del repo). Usa el mismo estilo, fuentes y capturas
en bruto que make_store_images.py. Se dibuja a 2x y se reduce, para que se lea nítida en pequeño.
"""
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))   # también con python -I
import make_store_images as msi  # noqa: E402
import posters  # noqa: E402

OUT = msi.REPO.parent / "entrega-video" / "miniaturas"

# (clave de icono, texto) — 6 funciones, en 2 filas de 3
CHIPS = {
    "es-ES": [("W", "Wikipedia"), ("+", "180+ guías"), ("P", "Mapas offline"),
              ("N", "Mensajes sin red"), ("B", "IA y traductor"), ("D", "Centinela")],
    "en-US": [("W", "Wikipedia"), ("+", "180+ guides"), ("P", "Offline maps"),
              ("N", "Off-grid messages"), ("B", "AI & translator"), ("D", "Sentinel mode")],
    "fr-FR": [("W", "Wikipédia"), ("+", "180+ guides"), ("P", "Cartes hors ligne"),
              ("N", "Messages hors ligne"), ("B", "IA et traducteur"), ("D", "Mode sentinelle")],
    "pt-BR": [("W", "Wikipédia"), ("+", "180+ guias"), ("P", "Mapas offline"),
              ("N", "Mensagens sem rede"), ("B", "IA e tradutor"), ("D", "Modo sentinela")],
}
FOOT = {
    "es-ES": "Sin internet · Sin cobertura · Sin anuncios",
    "en-US": "No internet · No signal · No ads",
    "fr-FR": "Sans internet · Sans réseau · Sans pub",
    "pt-BR": "Sem internet · Sem sinal · Sem anúncios",
}
TINT = {"W": posters.TINTS["W"], "+": posters.TINTS["+"], "P": posters.TINTS["G"],
        "N": posters.TINTS["L"], "B": posters.TINTS["V"], "D": posters.TINTS["A"]}


def icon(d, key, cx, cy, tint):
    if key == "P":      # chincheta de mapa
        d.ellipse([cx - 26, cy - 38, cx + 26, cy + 14], fill=tint)
        d.polygon([(cx - 22, cy - 2), (cx + 22, cy - 2), (cx, cy + 38)], fill=tint)
        d.ellipse([cx - 10, cy - 22, cx + 10, cy - 2], fill=posters.CARD)
    elif key == "B":    # bocadillo
        d.rounded_rectangle([cx - 36, cy - 30, cx + 36, cy + 18], 14, fill=tint)
        d.polygon([(cx - 18, cy + 14), (cx - 2, cy + 14), (cx - 22, cy + 36)], fill=tint)
        for x in (-18, 0, 18):
            d.ellipse([cx + x - 6, cy - 12, cx + x + 6, cy], fill=posters.CARD)
    elif key == "D":    # escudo del centinela
        posters._shield(d, cx, cy, 38, tint)
        d.rounded_rectangle([cx - 5, cy - 22, cx + 5, cy + 8], 4, fill=posters.CARD)
        d.ellipse([cx - 6, cy + 14, cx + 6, cy + 26], fill=posters.CARD)
    else:
        posters._icon(d, key, cx, cy, tint)


def thumbnail(lang, out):
    S = 2
    W, H = 1280 * S, 720 * S
    canvas = msi.gradient(W, H, msi.BG_TOP, (8, 30, 35)).convert("RGBA")

    # móvil con la pantalla de inicio, a la derecha y saliendo por abajo
    shot = Image.open(msi.RAW / lang / "1_home.jpg").convert("RGB")
    ph = msi.phone(shot, 600).rotate(-8, resample=Image.BICUBIC, expand=True)
    canvas.alpha_composite(msi.shadow(ph, 30, (0, 20), 170), (1760 - 60, 150 - 60))
    canvas.alpha_composite(ph, (1760, 150))

    d = ImageDraw.Draw(canvas)
    x0 = 110
    # logo + nombre
    canvas.alpha_composite(msi.dark_logo(170), (x0, 90))
    f_name = ImageFont.truetype(msi.BOLD, 112)
    d.text((x0 + 200, 175), "Off", font=f_name, fill=msi.TEXT, anchor="lm")
    d.text((x0 + 200 + d.textlength("Off", font=f_name), 175), "Ark", font=f_name, fill=msi.ACCENT, anchor="lm")

    # titular
    title = msi.FEATURE[lang][0].split("\n")
    f_t = msi.fit_font(d, title, msi.BOLD, 150, 1560, 90)
    y = 330
    for i, line in enumerate(title):
        d.text((x0, y), line, font=f_t, fill=msi.TEXT if i == 0 else msi.ACCENT)
        y += round(f_t.size * 1.12)

    # 6 funciones en 2 filas de 3
    cw, ch, gap = 548, 170, 22
    y = 760
    chips = CHIPS[lang]
    f_c = msi.fit_font(d, [t for _, t in chips], msi.BOLD, 54, cw - 200, 34)
    for i, (key, text) in enumerate(chips):
        cx0 = x0 + (i % 3) * (cw + gap)
        cy0 = y + (i // 3) * (ch + gap)
        tint = TINT[key]
        mid = cy0 + ch // 2
        d.rounded_rectangle([cx0, cy0, cx0 + cw, cy0 + ch], 40, fill=posters.CARD, outline=posters.LINE, width=3)
        d.ellipse([cx0 + 24, mid - 58, cx0 + 140, mid + 58], fill=tuple(round(c * .28) for c in tint))
        icon(d, key, cx0 + 82, mid, tint)
        d.text((cx0 + 164, mid), text, font=f_c, fill=msi.TEXT, anchor="lm")

    # pie
    d.text((x0, y + 2 * (ch + gap) + 36), FOOT[lang], font=ImageFont.truetype(msi.REG, 58), fill=msi.MUTED)

    canvas.convert("RGB").resize((1280, 720), Image.LANCZOS).save(out, quality=92)


def main(argv):
    OUT.mkdir(parents=True, exist_ok=True)
    for lang in argv or list(CHIPS):
        out = OUT / f"miniatura-{lang}.jpg"
        thumbnail(lang, out)
        print(lang, out, f"{out.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main(sys.argv[1:])
