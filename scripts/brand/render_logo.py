"""
Renders the EfAi brand mark: a black hole seen from slightly above, its accretion disk tilted in the
same perspective as the in-app scene, with the lensed far side of the disk arching over the shadow.
Procedural (no third-party art). Writes every size the app and the store need:

    python scripts/brand/render_logo.py

  app/src/main/res/mipmap-*/ic_launcher_foreground.png   adaptive-icon foreground (108dp canvas)
  core/designsystem/src/main/res/drawable-nodpi/efai_mark.png   in-app mark, transparent
  docs/brand/efai-mark-1024.png, docs/brand/efai-icon-512.png (store icon), previews
"""
import os
import numpy as np
from PIL import Image, ImageFilter

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
TILT = np.radians(-13.0)      # whole mark leans like the scene camera
FLAT = 0.30                   # disk ellipse flattening = viewing inclination
SS = 4                        # supersampling


def smooth(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def ramp(t):
    """Disk colour by radius: white-gold inside -> amber -> coral -> violet -> cold teal at the rim."""
    stops = np.array([0.0, 0.18, 0.45, 0.72, 1.0])
    cols = np.array([[1.00, 0.97, 0.88], [1.00, 0.80, 0.48], [0.98, 0.52, 0.36], [0.62, 0.42, 0.86], [0.36, 0.78, 0.86]])
    out = np.empty(t.shape + (3,))
    for c in range(3):
        out[..., c] = np.interp(t, stops, cols[:, c])
    return out


def mark(size, scale=1.0):
    """Returns an RGBA float image (premultiplied-free) of the mark on transparency."""
    n = size * SS
    y, x = np.mgrid[0:n, 0:n].astype(np.float64)
    x = (x + 0.5) / n * 2 - 1
    y = (y + 0.5) / n * 2 - 1
    x /= scale; y /= scale
    # Rotate into the tilted frame.
    u = x * np.cos(TILT) + y * np.sin(TILT)
    v = -x * np.sin(TILT) + y * np.cos(TILT)
    R = 0.30                                   # shadow radius
    rgb = np.zeros((n, n, 3)); a = np.zeros((n, n))

    def over(col, alpha):
        nonlocal rgb, a
        alpha = np.clip(alpha, 0, 1)
        rgb = col * alpha[..., None] + rgb * (1 - alpha[..., None])
        a = alpha + a * (1 - alpha)

    # Disk in its own plane: ellipse radius.
    re = np.sqrt(u ** 2 + (v / FLAT) ** 2)
    r_in, r_out = R * 1.18, R * 2.55
    band = smooth(r_in - 0.012, r_in + 0.03, re) * (1 - smooth(r_out - 0.30, r_out, re))
    t = np.clip((re - r_in) / (r_out - r_in), 0, 1)
    ang = np.arctan2(v / FLAT, u)
    doppler = 1.0 + 0.55 * np.cos(ang - np.pi)        # approaching (left) side brighter
    streaks = 0.82 + 0.18 * np.sin(re * 95.0 + 1.3 * np.sin(ang * 3)) ** 2
    disk_int = band * (1.6 - 1.25 * t ** 0.7) * doppler * streaks
    disk_col = ramp(t)
    back = v < 0                                       # far half (upper on screen)

    # 1. Far half of the disk.
    over(disk_col, np.where(back, disk_int, 0) * 0.85)
    # 2. Lensed image of the far disk: an arc hugging the shadow, mostly above it.
    rr = np.sqrt(u ** 2 + v ** 2)
    lens = smooth(R * 1.02, R * 1.10, rr) * (1 - smooth(R * 1.28, R * 1.62, rr))
    above = smooth(0.35, -0.75, v / np.maximum(rr, 1e-6))        # strongest on top, fades below
    lens_ang = np.arctan2(v, u)
    lens_int = lens * (0.25 + 0.95 * above) * (1.0 + 0.45 * np.cos(lens_ang - np.pi))
    over(ramp(np.clip((rr - R) / (R * 0.9), 0, 1) * 0.55), lens_int)
    # 3. Shadow with a soft inner falloff (never a flat sticker).
    shadow = 1 - smooth(R * 0.985, R * 1.02, rr)
    over(np.zeros_like(rgb) + np.array([0.004, 0.005, 0.012]), shadow)
    # 4. Photon ring: thin, bright, slightly brighter on the approaching side.
    ring = np.exp(-((rr - R * 1.03) / (R * 0.014)) ** 2) * (0.35 + 0.55 * smooth(0.6, -0.6, v / np.maximum(rr, 1e-6)))
    over(np.array([1.0, 0.93, 0.80]) + np.zeros_like(rgb), ring)
    # 5. Near half of the disk crosses in front of the shadow.
    over(disk_col, np.where(~back, disk_int, 0))

    img = np.dstack([rgb, a])
    # Downsample (box) for anti-aliasing.
    img = img.reshape(size, SS, size, SS, 4).mean(axis=(1, 3))
    return img


def to_pil(img):
    return Image.fromarray((np.clip(img, 0, 1) * 255 + 0.5).astype(np.uint8), 'RGBA')


def with_glow(im, radius):
    """Adds a soft bloom from the bright parts (screen blend), keeps transparency."""
    arr = np.asarray(im).astype(np.float64) / 255
    bright = arr.copy()
    lum = arr[..., :3].mean(axis=2) * arr[..., 3]
    bright[..., 3] = np.clip((lum - 0.45) * 1.6, 0, 1)
    glow = np.asarray(to_pil(bright).filter(ImageFilter.GaussianBlur(radius))).astype(np.float64) / 255
    g_a = glow[..., 3:4] * 0.55
    rgb = 1 - (1 - arr[..., :3] * arr[..., 3:4]) * (1 - glow[..., :3] * g_a)
    a = np.clip(arr[..., 3:4] + g_a * (1 - arr[..., 3:4]), 0, 1)
    rgb = np.where(a > 1e-4, rgb / np.maximum(a, 1e-4), 0)
    return to_pil(np.dstack([rgb, a[..., 0]]))


def background(size):
    y, x = np.mgrid[0:size, 0:size].astype(np.float64)
    x = (x + 0.5) / size - 0.5; y = (y + 0.5) / size - 0.42
    d = np.sqrt(x * x + y * y)
    inner = np.array([0.075, 0.085, 0.20]); outer = np.array([0.012, 0.016, 0.045])
    t = np.clip(d / 0.75, 0, 1)[..., None]
    rgb = inner * (1 - t) + outer * t
    rng = np.random.default_rng(7)
    stars = np.zeros((size, size))
    for _ in range(int(size * 0.09)):
        sx, sy = rng.integers(0, size, 2)
        stars[sy, sx] = rng.uniform(0.25, 0.8)
    stars = np.asarray(Image.fromarray((stars * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(size / 900))).astype(np.float64) / 255
    rgb = np.clip(rgb + stars[..., None] * 1.6, 0, 1)
    return Image.fromarray((rgb * 255).astype(np.uint8), 'RGB').convert('RGBA')


def save(im, *parts):
    p = os.path.join(ROOT, *parts)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im.save(p, optimize=True)
    return p


def main():
    big = with_glow(to_pil(mark(1024, scale=1.18)), 10)
    save(big, 'docs', 'brand', 'efai-mark-1024.png')
    save(big.resize((512, 512), Image.LANCZOS), 'core', 'designsystem', 'src', 'main', 'res', 'drawable-nodpi', 'efai_mark.png')
    # Adaptive foreground: 108dp canvas, the mark kept inside the 66dp safe circle (scale ~0.58).
    for dens, px in [('mdpi', 108), ('hdpi', 162), ('xhdpi', 216), ('xxhdpi', 324), ('xxxhdpi', 432)]:
        fg = with_glow(to_pil(mark(px * 2, scale=0.76)), px * 2 / 110).resize((px, px), Image.LANCZOS)
        save(fg, 'app', 'src', 'main', 'res', f'mipmap-{dens}', 'ic_launcher_foreground.png')
    # Store icon 512: background + mark, full square (Play applies its own mask).
    icon = background(512)
    icon.alpha_composite(with_glow(to_pil(mark(1024, scale=1.0)), 12).resize((512, 512), Image.LANCZOS))
    save(icon.convert('RGB'), 'docs', 'brand', 'efai-icon-512.png')
    # Previews: small sizes on dark and light, circle-masked like launchers.
    prev = Image.new('RGB', (560, 170), (245, 245, 247))
    dark = Image.new('RGB', (560, 170), (18, 18, 22))
    for row, base in [(0, prev), (1, dark)]:
        xo = 10
        for s in (144, 96, 64, 48, 32):
            ic = icon.resize((s, s), Image.LANCZOS)
            m = Image.new('L', (s, s), 0)
            from PIL import ImageDraw
            ImageDraw.Draw(m).ellipse((0, 0, s - 1, s - 1), fill=255)
            base.paste(ic, (xo, (170 - s) // 2), m)
            xo += s + 20
    both = Image.new('RGB', (560, 340)); both.paste(prev, (0, 0)); both.paste(dark, (0, 170))
    save(both, 'docs', 'brand', 'icon-preview-sizes.png')
    print('ok')


if __name__ == '__main__':
    main()
