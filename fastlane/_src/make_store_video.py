"""Vídeo de la ficha de Google Play: 30 s, 1920x1080, sin sonido, con rótulos en cada idioma.

Reutiliza textos, capturas en bruto y dibujos de make_store_images.py y posters.py. El vídeo queda FUERA del repo, en
../entrega-video/ (o en OFFARK_STORE_VIDEO); Play lo pide como enlace de YouTube.

    python -I fastlane/_src/make_store_video.py es-ES             # un idioma
    python -I fastlane/_src/make_store_video.py es-ES --stills    # solo una hoja con fotogramas de muestra

Necesita Pillow, numpy, OpenCV y ffmpeg en el PATH.
"""
import os
import subprocess
import sys
from pathlib import Path

import cv2
import numpy as np
from PIL import Image, ImageDraw

sys.path.insert(0, str(Path(__file__).resolve().parent))
import make_store_images as S  # noqa: E402
import posters as P  # noqa: E402

cv2.setNumThreads(2)
W, H, FPS, TOTAL = 1920, 1080, 30, 30.0
OUT = Path(os.environ.get("OFFARK_STORE_VIDEO") or S.REPO.parent / "entrega-video")
KIT = dict(gradient=S.gradient, fit=S.fit_font, logo=S.dark_logo, bold=S.BOLD, reg=S.REG, text=S.TEXT, muted=S.MUTED, accent=S.ACCENT)
# escena: (nombre, inicio, fin)
SCENES = [("home", 0, 3.6), ("library", 3.6, 8.4), ("guides", 8.4, 12.2), ("sentinel", 12.2, 16.0), ("map", 16.0, 18.6),
          ("tools", 18.6, 21.8), ("ai", 21.8, 24.2), ("drive", 24.2, 27.6), ("end", 27.6, TOTAL)]
# pantalla que enseña el móvil y cuándo entra deslizándose: dos tramos con móvil
PHONE = [(0, 3.6, [("1_home", 0)]),
         (8.4, 12.2, [("2_cortes", 8.4), ("3_guia", 10.2)]),
         (16.0, 24.2, [("4_mapa", 16.0), ("5_herramientas", 18.5), ("6_brujula", 20.2), ("7_traducir", 21.7)])]
SCREEN_W, PX, PY = 468, 1400, 540


def ease(t):
    t = min(1.0, max(0.0, t))
    return 1 - (1 - t) ** 3


def smooth(t):
    t = min(1.0, max(0.0, t))
    return t * t * (3 - 2 * t)


def layer(im):
    """RGBA de Pillow a matriz con el color ya multiplicado por su transparencia."""
    a = np.asarray(im.convert("RGBA")).astype(np.float32)
    a[..., :3] *= a[..., 3:] / 255
    return a


def put(frame, lay, cx, cy, scale=1.0, alpha=1.0):
    """Pega una capa centrada en (cx, cy), con posición y escala sin redondear para que no tiemble."""
    if alpha <= 0.003:
        return
    h, w = lay.shape[:2]
    x, y = cx - w * scale / 2, cy - h * scale / 2
    x0, y0 = max(0, int(x) - 1), max(0, int(y) - 1)
    x1, y1 = min(W, int(x + w * scale) + 2), min(H, int(y + h * scale) + 2)
    if x1 <= x0 or y1 <= y0:
        return
    m = np.float32([[scale, 0, x - x0], [0, scale, y - y0]])
    part = cv2.warpAffine(lay, m, (x1 - x0, y1 - y0), flags=cv2.INTER_LINEAR) * alpha
    roi = frame[y0:y1, x0:x1]
    roi *= 1 - part[..., 3:] / 255
    roi += part[..., :3]


def with_shadow(im, blur=26):
    sh = S.shadow(im, blur)
    sh.alpha_composite(im, (2 * blur, 2 * blur))
    return sh


def text_block(title, sub, width):
    """Titular en dos colores y subtítulo, alineados a la izquierda."""
    lines = title.replace("{tools}", S.TOOLS_COUNT).split("\n")
    im = Image.new("RGBA", (width, 460), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    f = S.fit_font(d, lines, S.BOLD, 100, width - 10)
    subs = [sub]
    if d.textlength(sub, font=P._font(S.REG, 38)) > width - 10:     # no cabe a buen tamaño: en dos líneas parejas
        w = sub.split(" ")
        cut = min(range(1, len(w)), key=lambda i: abs(len(" ".join(w[:i])) - len(" ".join(w[i:]))))
        subs = [" ".join(w[:cut]), " ".join(w[cut:])]
    f_sub = S.fit_font(d, subs, S.REG, 46, width - 10, 26)
    y = (460 - (2 * f.size * 1.14 + 30 + len(subs) * f_sub.size * 1.2)) / 2
    for i, line in enumerate(lines):
        d.text((0, y), line, font=f, fill=S.TEXT if i == 0 else S.ACCENT)
        y += f.size * 1.14
    for i, line in enumerate(subs):
        d.text((2, y + 30 + i * f_sub.size * 1.2), line, font=f_sub, fill=S.MUTED)
    return layer(im)


def card_layers(cards):
    out = []
    for c in cards:
        im = Image.new("RGBA", (1080, 200), (0, 0, 0, 0))
        P._cards(KIT, ImageDraw.Draw(im), [c], 8, 194)
        out.append(layer(im.resize((960, 178), Image.LANCZOS)))
    return out


def step_layers(steps):
    out = []
    for i, (name, text) in enumerate(steps):
        im = Image.new("RGBA", (960, 190), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        d.rounded_rectangle([6, 6, 954, 184], 40, fill=P.CARD, outline=P.LINE, width=3)
        d.ellipse([36, 43, 140, 147], fill=S.ACCENT)
        d.text((88, 95), str(i + 1), font=P._font(S.BOLD, 64), fill=P.DARK, anchor="mm")
        d.text((172, 66), name, font=S.fit_font(d, [name], S.BOLD, 54, 750, 34), fill=S.TEXT, anchor="lm")
        d.text((172, 128), text, font=S.fit_font(d, [text], S.REG, 40, 750, 26), fill=S.MUTED, anchor="lm")
        out.append(layer(im))
    return out


class Video:
    def __init__(self, lang):
        self.lang = lang
        self.bg = np.asarray(S.gradient(W, H)).astype(np.float32)
        shots = {raw: (t, s) for raw, t, s in S.SHOTS[lang]}
        lib, sen, drive = P.LIBRARY[lang], P.SENTINEL[lang], P.DRIVE[lang]
        self.texts = {"home": text_block(*shots["1_home"], 940), "library": text_block(lib[0], lib[1], 740),
                      "guides": text_block(*shots["3_guia"], 940), "sentinel": text_block(sen[0], sen[1], 740),
                      "map": text_block(*shots["4_mapa"], 940), "tools": text_block(*shots["5_herramientas"], 940),
                      "ai": text_block(*shots["7_traducir"], 940), "drive": text_block(drive[0], drive[1], 740)}
        self.library, self.steps = card_layers(lib[2]), step_layers(drive[2])
        # 0.1.3: the sentinel instead of the farm; its two phones, the guard's waiting and then in alarm
        pair = lambda alarm: layer(P.sentinel_pair(KIT, lang, alarm).resize((900, round(900 * P.sentinel_pair(KIT, lang).height / 1080)), Image.LANCZOS))
        self.sen_wait, self.sen_alarm = pair(False), pair(True)
        self.usb = layer(with_shadow(P.usb(KIT, 720, S.BOLD).rotate(5, resample=Image.BICUBIC, expand=True), 16))
        self.screens = {}
        for raw in {r for _, _, seq in PHONE for r, _ in seq}:
            im = Image.open(S.RAW / lang / f"{raw}.jpg").convert("RGB")
            self.sh = round(im.height * SCREEN_W / im.width)
            self.screens[raw] = np.asarray(im.resize((SCREEN_W, self.sh), Image.LANCZOS))
        self.mask = S.rounded(Image.new("RGB", (SCREEN_W, self.sh)), round(SCREEN_W * .08)).split()[3]
        blank = S.phone(Image.new("RGB", (SCREEN_W, self.sh)), SCREEN_W)
        self.frame_im = with_shadow(blank)
        self.off = 52 + round(SCREEN_W * 0.035)
        self.phones = {}
        brand = Image.new("RGBA", (320, 80), (0, 0, 0, 0))
        brand.alpha_composite(S.dark_logo(64), (0, 8))
        d, f = ImageDraw.Draw(brand), P._font(S.BOLD, 40)
        d.text((80, 40), "Off", font=f, fill=S.TEXT, anchor="lm")
        d.text((80 + d.textlength("Off", font=f), 40), "Ark", font=f, fill=S.ACCENT, anchor="lm")
        self.brand = layer(brand)
        self.logo = layer(with_shadow(S.dark_logo(300), 20))
        end = Image.new("RGBA", (1700, 480), (0, 0, 0, 0))
        d, f = ImageDraw.Draw(end), P._font(S.BOLD, 130)
        a, b = d.textlength("Off", font=f), d.textlength("Ark", font=f)
        d.text((850 - (a + b) / 2, 0), "Off", font=f, fill=S.TEXT)
        d.text((850 - (a + b) / 2 + a, 0), "Ark", font=f, fill=S.ACCENT)
        title, sub = S.FEATURE[lang]
        title = title.replace("\n", " ")
        d.text((850, 200), title, font=S.fit_font(d, [title], S.BOLD, 72, 1680), fill=S.TEXT, anchor="ma")
        for i, line in enumerate(sub.split("\n")):
            d.text((850, 318 + i * 60), line, font=P._font(S.REG, 44), fill=S.MUTED, anchor="ma")
        self.end = layer(end)

    def phone(self, a, b, shift):
        """Móvil con la pantalla a, o a medio deslizar hacia la b (shift de 0 a 1)."""
        px = round(shift * SCREEN_W)
        key = (a, b, px)
        if px in (0, SCREEN_W) and key in self.phones:
            return self.phones[key]
        scr = self.screens[a] if px == 0 else np.concatenate([self.screens[a][:, px:], self.screens[b][:, :px]], axis=1)
        im = self.frame_im.copy()
        im.paste(Image.fromarray(scr), (self.off, self.off), self.mask)
        lay = layer(im)
        if px in (0, SCREEN_W):
            self.phones[key] = lay
        return lay

    def stack(self, f, layers, t, dur, top, pitch):
        for i, lay in enumerate(layers):
            p = ease((t - .25 - i * .22) / .5) * (1 - smooth((t - dur + .3) / .3))
            put(f, lay, 1370 + 90 * (1 - ease((t - .25 - i * .22) / .5)), top + i * pitch, 1, p)

    def frame(self, now):
        f = self.bg.copy()
        name, start, stop = next(s for s in SCENES if s[1] <= now < s[2])
        t, dur = now - start, stop - start
        if name == "end":
            p = ease(t / .6)
            put(f, self.logo, W / 2, 270, .85 + .15 * p + .01 * t, p)
            put(f, self.end, W / 2, 720 + 40 * (1 - ease((t - .2) / .6)), 1, ease((t - .2) / .6))
            return f
        put(f, self.brand, 100 + 160, 90)
        # el texto entra deprisa, y en el primer fotograma ya se ve: es la miniatura
        p_in = 1 if name == "home" else ease(t / .45)
        lay = self.texts[name]
        put(f, lay, 100 + lay.shape[1] / 2 - 50 * (1 - p_in), 540, 1, p_in * (1 - smooth((t - dur + .25) / .25)))
        for a, b, seq in PHONE:
            if a <= now < b:
                i = max(k for k, (_, at) in enumerate(seq) if at <= now)
                if self.lang == "fr-FR" and b == 12.2:      # su captura de cortes lleva un aviso de «sin voz instalada»
                    seq, i = [("3_guia", a)], 0
                cur, at = seq[i]
                prev = seq[i - 1][0] if i else cur
                lay = self.phone(prev, cur, smooth((now - at) / .5)) if i else self.phone(cur, cur, 0)
                enter = 1 if a == 0 else ease((now - a) / .6)
                leave = smooth((now - b + .3) / .3)
                z = 1 + .012 * (now - a) if b - a < 5 else 1 + .005 * (now - a)
                put(f, lay, PX + 140 * (1 - enter), PY + 10, z, enter * (1 - leave))
        if name == "library":
            self.stack(f, self.library, t, dur, 168, 186)
        elif name == "sentinel":
            p = ease(t / .6) * (1 - smooth((t - dur + .3) / .3))
            x = 1370 + 120 * (1 - ease(t / .6))
            alarm = smooth((t - 1.3) / .25)
            put(f, self.sen_wait, x, 560, 1, p * (1 - alarm))
            put(f, self.sen_alarm, x, 560, 1 + .02 * alarm, p * alarm)
        elif name == "drive":
            p = ease(t / .6)
            put(f, self.usb, 1370 + 300 * (1 - p), 225, 1, p * (1 - smooth((t - dur + .3) / .3)))
            self.stack(f, self.steps, t - .15, dur - .15, 500, 200)
        return f


def main(argv):
    stills = "--stills" in argv
    OUT.mkdir(parents=True, exist_ok=True)
    for lang in [a for a in argv if not a.startswith("--")] or list(S.SHOTS):
        v = Video(lang)
        img = lambda now: np.clip(v.frame(now), 0, 255).astype(np.uint8)
        if stills:
            sheet = Image.new("RGB", (3 * 640, 4 * 360))
            for i, now in enumerate([0, 4.5, 7.5, 9.5, 10.45, 14.5, 17.5, 19.5, 21, 23, 26.5, 29.5]):
                sheet.paste(Image.fromarray(img(now)).resize((640, 360), Image.LANCZOS), (i % 3 * 640, i // 3 * 360))
            sheet.save(OUT / f"muestra-{lang}.jpg", quality=90)
            continue
        tmp, out = OUT / f"offark-{lang}.part.mp4", OUT / f"offark-{lang}.mp4"
        ff = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS),
                               "-i", "-", "-vf", "scale=out_color_matrix=bt709:out_range=tv", "-c:v", "libx264", "-preset", "medium", "-crf", "16",
                               "-pix_fmt", "yuv420p", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
                               "-movflags", "+faststart", str(tmp)], stdin=subprocess.PIPE)
        for n in range(int(TOTAL * FPS)):
            ff.stdin.write(img(n / FPS).tobytes())
        ff.stdin.close()
        if ff.wait():
            raise SystemExit(f"ffmpeg ha fallado en {lang}")
        tmp.replace(out)
        print(lang, "ok", flush=True)


if __name__ == "__main__":
    main(sys.argv[1:])
