"""Compares frozen home-scene captures against the committed baseline.

    python scripts/visual/compare.py <capture-dir> [--baseline docs/visual-baseline] [--update]

The black-hole region is cropped and downscaled to 540 px wide (the baseline's format) before the
comparison, so status-bar clock and UI text outside the scene do not count. Reports, per tier, the
mean absolute difference (0-255) and the share of pixels that moved by more than 24 levels. Exits 1
when any tier exceeds the thresholds. --update rewrites the baseline from the captures (do this
only for an intended, reviewed visual change and say so in docs/QUALITY_REPORT.md).
Also checks tier consistency: every tier against ULTRA of the same capture.
"""
import argparse, os, sys
import numpy as np
from PIL import Image

CROP = (0, 420, 1080, 1420)       # 1080x2400 portrait: disk, shadow, lensed arcs
MEAN_MAX, MOVED_MAX = 4.0, 3.0    # per-tier thresholds vs baseline
TIERS = ["ULTRA", "HIGH", "MEDIUM", "LOW"]

def load(path):
    im = Image.open(path).convert("RGB")
    if im.size != (540, 500):
        sx = im.width / 1080
        im = im.crop(tuple(int(v * sx) for v in CROP)).resize((540, 500), Image.LANCZOS)
    return np.asarray(im, dtype=float)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("captures"); ap.add_argument("--baseline", default="docs/visual-baseline")
    ap.add_argument("--update", action="store_true")
    a = ap.parse_args()
    if a.update:
        os.makedirs(a.baseline, exist_ok=True)
        for t in TIERS:
            p = os.path.join(a.captures, t + ".png")
            if os.path.exists(p):
                Image.fromarray(load(p).astype(np.uint8)).save(os.path.join(a.baseline, t + ".png"), optimize=True)
                print("baseline updated:", t)
        return 0
    fail = False
    ultra = load(os.path.join(a.captures, "ULTRA.png")) if os.path.exists(os.path.join(a.captures, "ULTRA.png")) else None
    for t in TIERS:
        p = os.path.join(a.captures, t + ".png"); b = os.path.join(a.baseline, t + ".png")
        if not os.path.exists(p):
            continue
        cur = load(p)
        line = t
        if os.path.exists(b):
            d = np.abs(cur - load(b)).mean(axis=2)
            mean, moved = d.mean(), 100 * (d > 24).mean()
            ok = mean <= MEAN_MAX and moved <= MOVED_MAX
            fail |= not ok
            line += f"  vs baseline: mean {mean:.2f}, moved {moved:.2f}%  {'OK' if ok else 'CHANGED'}"
        if ultra is not None and t != "ULTRA":
            line += f"  | vs ULTRA: mean {np.abs(cur - ultra).mean():.2f}"
        print(line)
    return 1 if fail else 0

if __name__ == "__main__":
    sys.exit(main())
