"""Accuracy of the black-hole shader's ray integrator against a fine RK4 reference.

    python scripts/visual/geodesic_check.py [width=160]

Same equations as core/scene/src/main/assets/shaders/blackhole.frag:
    d2x/dt2 = -1.5 h^2 x / |x|^5      (Schwarzschild photon orbits, Rs = 1)
with the shader's step rule, step budgets per tier (RAY_STEPS) and termination tests, for the home
camera (inclination ~8.7 degrees, distance ~26 Rs, values logged by a frozen frame). For every pixel
it records where the ray crosses the disk plane (the direct image n0 and the first lensed image n1)
and reports how far, in disk radius, the shader puts each crossing from the reference.

It compares the old integrator (semi-implicit Euler with a stepwise step factor) with the current one
(velocity Verlet with a smooth step factor). Output is the evidence quoted in docs/QUALITY_REPORT.md.
No rendering, no colour: only geometry, so the result does not depend on art direction.
"""
import sys
import numpy as np

CAM = np.array([0.1099, 3.9173, 25.6812])
RIGHT = np.array([0.99999, 0.0, -0.00428])
UP = np.array([-0.000645, 0.98857, -0.15079])
FWD = np.array([-0.00423, -0.15079, -0.98856])
ASPECT, FOV_TAN, CENTER = 0.45, 0.5, (0.5, 0.6)
RS, R_IN, R_OUT, BC = 1.0, 3.0, 13.5, 2.598
TIERS = (("ULTRA", 110), ("HIGH", 80), ("MEDIUM", 56), ("LOW", 34))
MAXC = 2

W = int(sys.argv[1]) if len(sys.argv) > 1 else 160
H = int(W / ASPECT * 0.5)                       # screen band uv.y in [0.35, 0.85]
xs = (np.arange(W) + 0.5) / W
ys = 0.35 + 0.5 * (np.arange(H) + 0.5) / H
ux, uy = np.meshgrid(xs, ys[::-1])
pcx, pcy = (ux - CENTER[0]) * ASPECT, uy - CENTER[1]
rd = FWD + (RIGHT * pcx[..., None] + UP * pcy[..., None]) * 2 * FOV_TAN
rd = (rd / np.linalg.norm(rd, axis=-1, keepdims=True)).reshape(-1, 3)
N = len(rd)
P0 = np.repeat(CAM[None], N, 0)
L = np.cross(P0, rd)
H2 = (L * L).sum(1)
B = np.sqrt(H2)


def accel(p):
    r = np.linalg.norm(p, axis=1)
    return -1.5 * H2[:, None] * p / (r ** 5)[:, None]


def smoothstep(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def record(cr, cnt, hit, mask):
    rr = np.linalg.norm(hit[:, [0, 2]], axis=1)
    mask = mask & (rr >= R_IN * 0.9) & (rr <= R_OUT)
    for k in range(MAXC):
        m = mask & (cnt == k)
        cr[m, k] = rr[m]
    cnt[mask] += 1


def captured(p, v, r):
    return (r < RS) | ((r < R_IN * 0.9) & (B < BC) & ((p * v).sum(1) < 0))


def reference():
    p, v = P0.copy(), rd.copy()
    alive = np.ones(N, bool)
    cr = np.full((N, MAXC), np.nan); cnt = np.zeros(N, int)
    for _ in range(40000):
        r = np.linalg.norm(p, axis=1)
        alive &= ~captured(p, v, r) & ~((r > R_OUT + 2) & ((p * v).sum(1) > 0))
        if not alive.any():
            break
        dt = np.clip(0.004 * r, 0.0005, 0.05)[:, None]
        k1v, k1p = accel(p), v
        k2v, k2p = accel(p + k1p * dt / 2), v + k1v * dt / 2
        k3v, k3p = accel(p + k2p * dt / 2), v + k2v * dt / 2
        k4v, k4p = accel(p + k3p * dt), v + k3v * dt
        pn = p + (k1p + 2 * k2p + 2 * k3p + k4p) * dt / 6
        vn = v + (k1v + 2 * k2v + 2 * k3v + k4v) * dt / 6
        cross = alive & (p[:, 1] * pn[:, 1] < 0)
        t = (p[:, 1] / (p[:, 1] - pn[:, 1] + 1e-30))[:, None]
        record(cr, cnt, p + (pn - p) * t, cross)
        p = np.where(alive[:, None], pn, p); v = np.where(alive[:, None], vn, v)
    return cr


def shader(steps, verlet):
    k = 5.6 / steps
    p, v = P0.copy(), rd.copy()
    a = accel(p)
    alive = np.ones(N, bool)
    cr = np.full((N, MAXC), np.nan); cnt = np.zeros(N, int)
    for _ in range(steps):
        r = np.linalg.norm(p, axis=1)
        alive &= ~captured(p, v, r)
        if verlet:
            f = (0.55 + 0.45 * smoothstep(3, 5, r)) * (1 + 0.7 * smoothstep(8, 10, r))
        else:
            f = np.where(r < 4, 0.55, np.where(r > 9, 1.7, 1.0))
        dt = np.clip(k * r * f, 0.012, 3.0)[:, None]
        if verlet:
            vh = v + a * dt / 2; pn = p + vh * dt; an = accel(pn); vn = vh + an * dt / 2
        else:
            vn = v + accel(p) * dt; pn = p + vn * dt; an = a
        cross = alive & (p[:, 1] * pn[:, 1] < 0)
        t = (p[:, 1] / (p[:, 1] - pn[:, 1] + 1e-30))[:, None]
        record(cr, cnt, p + (pn - p) * t, cross)
        p = np.where(alive[:, None], pn, p); v = np.where(alive[:, None], vn, v); a = np.where(alive[:, None], an, a)
        r2 = np.linalg.norm(p, axis=1)
        alive &= ~((r2 > R_OUT + 2) & ((p * v).sum(1) > 0))
    return cr


def report(ref, cr):
    out = []
    for k, name in ((0, "direct"), (1, "lensed")):
        a, c = ref[:, k], cr[:, k]
        both = ~np.isnan(a) & ~np.isnan(c)
        d = np.abs(a[both] - c[both])
        miss = 100 * (np.isnan(a) != np.isnan(c)).mean()
        out.append(f"{name}: |dr| p50 {np.median(d):.3f} p95 {np.percentile(d, 95):.3f} Rs, presence mismatch {miss:.2f}%")
    return " | ".join(out)


if __name__ == "__main__":
    ref = reference()
    print(f"{W}x{H} rays; reference: RK4, dt = 0.004 r")
    for tier, steps in TIERS:
        for verlet in (False, True):
            print(f"{tier:6} {steps:3} steps {'verlet' if verlet else 'euler '}  {report(ref, shader(steps, verlet))}")
