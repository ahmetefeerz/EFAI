"""Builds Google Play listing graphics from real emulator screenshots.

Input : <raw>/<lang>/{01_home,02_chat,03_games,04_runner,05_studio,06_settings}.png
        (1080x2400 captures of the debug build, one set per app locale)
Output: docs/play/<lang>/icon-512.png, feature-graphic-1024x500.jpg, phone-0N-<slot>.jpg (1080x1920)

Run: python scripts/play/make_store_assets.py <raw-dir>
Only Pillow is needed. Arabic is shaped here with Unicode presentation forms because the
Pillow build has no libraqm; text is laid out right-to-left with LTR runs kept intact.
"""
import math
import pathlib
import random
import re
import sys

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/play"
BRAND = ROOT / "docs/brand"
FONTS = pathlib.Path("C:/Windows/Fonts")
W, H = 1080, 1920

SLOTS = ["01_home", "02_chat", "03_games", "04_runner", "05_studio", "06_settings"]

COPY = {
    "en": {
        "tag": "Don't just chat — explore your own AI universe.",
        "s": [
            ("A living black hole at the heart of your AI", "Real-time 3D scene that reacts while EfAi thinks"),
            ("Ask anything, in your language", "Answers stream in from free Groq models via a secure server"),
            ("Short games. No ads, no pressure.", "Optional daily missions — missing a day costs nothing"),
            ("Run toward the event horizon", "Three lanes, five zones, fully offline"),
            ("Design a real 3D astronaut", "Rotate 360°, save several characters, export as GLB"),
            ("Tuned for your phone", "Ultra, High, Medium, Low — and it eases off when hot"),
        ],
    },
    "tr": {
        "tag": "Sadece konuşma; kendi yapay zekâ dünyanı keşfet.",
        "s": [
            ("Yapay zekânın kalbinde yaşayan bir kara delik", "EfAi düşünürken tepki veren gerçek zamanlı 3D sahne"),
            ("Her şeyi kendi dilinde sor", "Yanıtlar güvenli sunucu üzerinden ücretsiz Groq modellerinden akar"),
            ("Kısa oyunlar. Reklam yok, baskı yok.", "İsteğe bağlı günlük görevler; bir gün kaçırmak hiçbir şey kaybettirmez"),
            ("Olay ufkuna doğru koş", "Üç şerit, beş bölge, tamamen çevrimdışı"),
            ("Gerçek bir 3D astronot tasarla", "360° döndür, birden çok karakter kaydet, GLB olarak dışa aktar"),
            ("Telefonuna göre ayarlı", "Ultra, Yüksek, Orta, Düşük — ısınınca kendini yavaşlatır"),
        ],
    },
    "de": {
        "tag": "Nicht nur chatten – entdecke dein eigenes KI-Universum.",
        "s": [
            ("Ein lebendiges Schwarzes Loch im Herzen deiner KI", "Echtzeit-3D-Szene, die reagiert, während EfAi nachdenkt"),
            ("Frag alles – in deiner Sprache", "Antworten freier Groq-Modelle, sicher über einen eigenen Server"),
            ("Kurze Spiele. Keine Werbung, kein Druck.", "Freiwillige Tagesmissionen – ein verpasster Tag kostet nichts"),
            ("Lauf zum Ereignishorizont", "Drei Spuren, fünf Zonen, komplett offline"),
            ("Gestalte einen echten 3D-Astronauten", "360° drehen, mehrere Figuren speichern, als GLB exportieren"),
            ("Auf dein Handy abgestimmt", "Ultra, Hoch, Mittel, Niedrig – drosselt sich bei Hitze"),
        ],
    },
    "fr": {
        "tag": "Ne fais pas que discuter : explore ton propre univers IA.",
        "s": [
            ("Un trou noir vivant au cœur de ton IA", "Une scène 3D en temps réel qui réagit pendant qu'EfAi réfléchit"),
            ("Demande tout, dans ta langue", "Réponses de modèles Groq gratuits via un serveur sécurisé"),
            ("Des jeux courts. Sans pub, sans pression.", "Missions du jour facultatives : rater un jour ne coûte rien"),
            ("Cours vers l'horizon des événements", "Trois voies, cinq zones, entièrement hors ligne"),
            ("Crée un véritable astronaute 3D", "Rotation à 360°, plusieurs personnages, export GLB"),
            ("Réglé pour ton téléphone", "Ultra, Élevé, Moyen, Faible — il ralentit quand il chauffe"),
        ],
    },
    "es": {
        "tag": "No solo chatees: explora tu propio universo de IA.",
        "s": [
            ("Un agujero negro vivo en el corazón de tu IA", "Escena 3D en tiempo real que reacciona mientras EfAi piensa"),
            ("Pregunta lo que quieras, en tu idioma", "Respuestas de modelos gratuitos de Groq a través de un servidor seguro"),
            ("Juegos cortos. Sin anuncios, sin presión.", "Misiones diarias opcionales: saltarte un día no cuesta nada"),
            ("Corre hacia el horizonte de sucesos", "Tres carriles, cinco zonas, totalmente sin conexión"),
            ("Diseña un astronauta 3D de verdad", "Gíralo 360°, guarda varios personajes y expórtalo en GLB"),
            ("Ajustado a tu teléfono", "Ultra, Alto, Medio, Bajo — y se modera cuando se calienta"),
        ],
    },
    "ar": {
        "tag": "أكثر من محادثة: اكتشف عالمك الخاص في الذكاء الاصطناعي",
        "s": [
            ("ثقب أسود حي في قلب ذكائك الاصطناعي", "مشهد ثلاثي الأبعاد يتفاعل بينما يفكر EfAi"),
            ("اسأل عن أي شيء بلغتك", "إجابات من نماذج Groq المجانية عبر خادم آمن"),
            ("ألعاب قصيرة بلا إعلانات ولا ضغط", "مهام يومية اختيارية، وتفويت يوم لا يكلفك شيئا"),
            ("اركض نحو أفق الحدث", "ثلاثة مسارات وخمس مناطق، ويعمل دون اتصال"),
            ("صمم رائد فضاء ثلاثي الأبعاد حقيقيا", "أدره 360°، احفظ عدة شخصيات، وصدره بصيغة GLB"),
            ("مضبوط لهاتفك", "فائق، عال، متوسط، منخفض، ويخفف الجودة عند السخونة"),
        ],
    },
}

# ---------------------------------------------------------------- Arabic shaping
# letter: (isolated, final, initial, medial); None = form does not exist (right-joining letter)
_F = {
    0x0621: (0xFE80, None, None, None), 0x0622: (0xFE81, 0xFE82, None, None), 0x0623: (0xFE83, 0xFE84, None, None),
    0x0624: (0xFE85, 0xFE86, None, None), 0x0625: (0xFE87, 0xFE88, None, None), 0x0626: (0xFE89, 0xFE8A, 0xFE8B, 0xFE8C),
    0x0627: (0xFE8D, 0xFE8E, None, None), 0x0628: (0xFE8F, 0xFE90, 0xFE91, 0xFE92), 0x0629: (0xFE93, 0xFE94, None, None),
    0x062A: (0xFE95, 0xFE96, 0xFE97, 0xFE98), 0x062B: (0xFE99, 0xFE9A, 0xFE9B, 0xFE9C), 0x062C: (0xFE9D, 0xFE9E, 0xFE9F, 0xFEA0),
    0x062D: (0xFEA1, 0xFEA2, 0xFEA3, 0xFEA4), 0x062E: (0xFEA5, 0xFEA6, 0xFEA7, 0xFEA8), 0x062F: (0xFEA9, 0xFEAA, None, None),
    0x0630: (0xFEAB, 0xFEAC, None, None), 0x0631: (0xFEAD, 0xFEAE, None, None), 0x0632: (0xFEAF, 0xFEB0, None, None),
    0x0633: (0xFEB1, 0xFEB2, 0xFEB3, 0xFEB4), 0x0634: (0xFEB5, 0xFEB6, 0xFEB7, 0xFEB8), 0x0635: (0xFEB9, 0xFEBA, 0xFEBB, 0xFEBC),
    0x0636: (0xFEBD, 0xFEBE, 0xFEBF, 0xFEC0), 0x0637: (0xFEC1, 0xFEC2, 0xFEC3, 0xFEC4), 0x0638: (0xFEC5, 0xFEC6, 0xFEC7, 0xFEC8),
    0x0639: (0xFEC9, 0xFECA, 0xFECB, 0xFECC), 0x063A: (0xFECD, 0xFECE, 0xFECF, 0xFED0), 0x0641: (0xFED1, 0xFED2, 0xFED3, 0xFED4),
    0x0642: (0xFED5, 0xFED6, 0xFED7, 0xFED8), 0x0643: (0xFED9, 0xFEDA, 0xFEDB, 0xFEDC), 0x0644: (0xFEDD, 0xFEDE, 0xFEDF, 0xFEE0),
    0x0645: (0xFEE1, 0xFEE2, 0xFEE3, 0xFEE4), 0x0646: (0xFEE5, 0xFEE6, 0xFEE7, 0xFEE8), 0x0647: (0xFEE9, 0xFEEA, 0xFEEB, 0xFEEC),
    0x0648: (0xFEED, 0xFEEE, None, None), 0x0649: (0xFEEF, 0xFEF0, None, None), 0x064A: (0xFEF1, 0xFEF2, 0xFEF3, 0xFEF4),
}
_LAM_ALEF = {0x0622: (0xFEF5, 0xFEF6), 0x0623: (0xFEF7, 0xFEF8), 0x0625: (0xFEF9, 0xFEFA), 0x0627: (0xFEFB, 0xFEFC)}


def _joins_left(c):  # can connect to the following letter
    f = _F.get(ord(c))
    return f is not None and f[2] is not None


def _shape_word(w: str) -> str:
    out, i = [], 0
    chars = list(w)
    while i < len(chars):
        c = chars[i]
        o = ord(c)
        if o not in _F:
            out.append(c); i += 1; continue
        prev_joins = i > 0 and ord(chars[i - 1]) in _F and _joins_left(chars[i - 1])
        if o == 0x0644 and i + 1 < len(chars) and ord(chars[i + 1]) in _LAM_ALEF:
            iso, fin = _LAM_ALEF[ord(chars[i + 1])]
            out.append(chr(fin if prev_joins else iso)); i += 2; continue
        nxt_ok = i + 1 < len(chars) and ord(chars[i + 1]) in _F
        iso, fin, ini, med = _F[o]
        if prev_joins and nxt_ok and med:
            g = med
        elif prev_joins:
            g = fin or iso
        elif nxt_ok and ini:
            g = ini
        else:
            g = iso
        out.append(chr(g)); i += 1
    return "".join(out)


_AR_LETTER = re.compile(r"[ء-ي]")


def visual_rtl(line: str) -> str:
    """Logical Arabic line -> visual order (words reversed, Arabic words shaped and reversed)."""
    words = line.split(" ")
    vis = []
    for w in words:
        if _AR_LETTER.search(w):
            vis.append(_shape_word(w)[::-1])
        else:
            # LTR run (digits, Latin): keep its order; trailing Arabic punctuation goes to its visual left
            core = w.rstrip("،؛؟")
            vis.append(w[len(core):][::-1] + core)
    return " ".join(reversed(vis))


# ---------------------------------------------------------------- text helpers
def font(lang, bold, size):
    if lang == "ar":
        return ImageFont.truetype(str(FONTS / ("tahomabd.ttf" if bold else "tahoma.ttf")), size)
    return ImageFont.truetype(str(FONTS / ("segoeuib.ttf" if bold else "segoeui.ttf")), size)


def wrap(lang, text, f, maxw):
    words, lines, cur = text.split(" "), [], ""
    meas = (lambda s: f.getlength(visual_rtl(s))) if lang == "ar" else f.getlength
    for w in words:
        t = (cur + " " + w).strip()
        if meas(t) <= maxw or not cur:
            cur = t
        else:
            lines.append(cur); cur = w
    lines.append(cur)
    return lines


def fit(lang, text, bold, size, maxw, max_lines):
    while size > 20:
        f = font(lang, bold, size)
        lines = wrap(lang, text, f, maxw)
        if len(lines) <= max_lines and all((f.getlength(visual_rtl(l)) if lang == "ar" else f.getlength(l)) <= maxw for l in lines):
            return f, lines
        size -= 2
    raise SystemExit(f"text does not fit: {text}")


def draw_lines(d, lang, lines, f, cx, y, fill, gap):
    for l in lines:
        s = visual_rtl(l) if lang == "ar" else l
        wdt = f.getlength(s)
        d.text((cx - wdt / 2, y), s, font=f, fill=fill)
        y += int(f.size * gap)
    return y


# ---------------------------------------------------------------- backgrounds
def space_bg(w, h, seed, glow_at):
    gx, gy = glow_at
    # vertical gradient
    grad = Image.new("RGB", (1, h))
    for y in range(h):
        t = y / h
        grad.putpixel((0, y), (int(4 + 10 * t), int(6 + 8 * t), int(16 + 26 * t)))
    img = grad.resize((w, h))
    # warm glow
    glow = Image.new("RGB", (w, h), (0, 0, 0))
    gd = ImageDraw.Draw(glow)
    r = int(min(w, h) * 0.55)
    gd.ellipse((gx - r, gy - r, gx + r, gy + r), fill=(120, 72, 30))
    glow = glow.filter(ImageFilter.GaussianBlur(r * 0.45))
    img = ImageChops.add(img, Image.eval(glow, lambda v: int(v * 0.35)))
    # stars
    rnd = random.Random(seed)
    d = ImageDraw.Draw(img)
    for _ in range(int(w * h / 5200)):
        x, y = rnd.random() * w, rnd.random() * h
        b = int(90 + rnd.random() * 150)
        s = 0.6 + rnd.random() ** 6 * 1.8
        d.ellipse((x - s, y - s, x + s, y + s), fill=(b, b, min(255, b + 18)))
    return img


def rounded(im, radius):
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, im.width - 1, im.height - 1), radius, fill=255)
    out = Image.new("RGBA", im.size)
    out.paste(im, (0, 0), mask)
    return out


def phone_slide(lang, idx, shot: Image.Image, title, sub):
    img = space_bg(W, H, seed=idx * 7 + 3, glow_at=(W // 2, 1250)).convert("RGBA")
    d = ImageDraw.Draw(img)
    rtl = lang == "ar"
    # copy
    tf, tl = fit(lang, title, True, 70, W - 140, 2)
    sf, sl = fit(lang, sub, False, 38, W - 160, 2)
    y = 110
    y = draw_lines(d, lang, tl, tf, W / 2, y, (244, 240, 232), 1.22)
    y += 14
    y = draw_lines(d, lang, sl, sf, W / 2, y, (200, 190, 172), 1.3)
    # phone
    top = max(y + 50, 430)
    ph = H - top + 260          # let the phone bleed off the bottom edge
    pw = int(ph * shot.width / shot.height)
    if pw > W - 200:
        pw = W - 200; ph = int(pw * shot.height / shot.width)
    screen = shot.convert("RGB").resize((pw, ph), Image.LANCZOS)
    bezel = 14
    body = Image.new("RGBA", (pw + bezel * 2, ph + bezel * 2), (0, 0, 0, 0))
    ImageDraw.Draw(body).rounded_rectangle((0, 0, body.width - 1, body.height - 1), 64, fill=(18, 20, 30, 255), outline=(90, 84, 74, 255), width=3)
    body.alpha_composite(rounded(screen, 52), (bezel, bezel))
    # soft shadow
    sh = Image.new("RGBA", (body.width + 120, body.height + 120), (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle((60, 70, 60 + body.width, 70 + body.height), 64, fill=(0, 0, 0, 170))
    sh = sh.filter(ImageFilter.GaussianBlur(28))
    x = (W - body.width) // 2
    img.alpha_composite(sh, (x - 60, top - 60))
    img.alpha_composite(body, (x, top))
    return img.convert("RGB")


def feature_graphic(lang, home: Image.Image, tag):
    fw, fh = 1024, 500
    img = space_bg(fw, fh, seed=11, glow_at=(700, 250)).convert("RGBA")
    # real black hole crop from the home screenshot
    crop = home.convert("RGB").crop((0, 380, 1080, 1420)).resize((540, 520), Image.LANCZOS)
    m = Image.new("L", crop.size, 0)
    md = ImageDraw.Draw(m)
    for i in range(60):  # feathered edges
        md.rounded_rectangle((i, i, crop.width - i, crop.height - i), 40, outline=int(255 * i / 60))
    md.rounded_rectangle((60, 60, crop.width - 60, crop.height - 60), 30, fill=255)
    m = m.filter(ImageFilter.GaussianBlur(18))
    rtl = lang == "ar"
    cx = -60 if rtl else fw - crop.width + 60
    img.paste(crop, (cx, -10), m)
    d = ImageDraw.Draw(img)
    mark = Image.open(BRAND / "efai-mark-1024.png").convert("RGBA").resize((132, 132), Image.LANCZOS)
    text_x0, text_x1 = (fw - 470, fw - 50) if rtl else (50, 470)
    cxt = (text_x0 + text_x1) / 2
    img.alpha_composite(mark, (int(cxt - 66), 70))
    name = font("en", True, 76)
    d.text((cxt - name.getlength("EfAi") / 2, 206), "EfAi", font=name, fill=(244, 240, 232))
    tf, tl = fit(lang, tag, False, 34, text_x1 - text_x0, 3)
    draw_lines(d, lang, tl, tf, cxt, 312, (214, 202, 182), 1.3)
    return img.convert("RGB")


def main(raw: pathlib.Path):
    icon = Image.open(BRAND / "efai-icon-512.png")
    assert icon.size == (512, 512)
    for lang, c in COPY.items():
        out = OUT / lang
        out.mkdir(parents=True, exist_ok=True)
        icon.convert("RGBA").save(out / "icon-512.png")
        shots = {s: Image.open(raw / lang / f"{s}.png") for s in SLOTS}
        feature_graphic(lang, shots["01_home"], c["tag"]).save(out / "feature-graphic-1024x500.jpg", quality=92)
        for i, (s, (t, sub)) in enumerate(zip(SLOTS, c["s"]), 1):
            phone_slide(lang, i, shots[s], t, sub).save(out / f"phone-{s}.jpg", quality=90)
        print(lang, "ok")


if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]))
