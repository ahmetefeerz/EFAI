// EfAi black hole: physically *inspired* real-time render (not a scientific simulation).
//
// Rays are bent with the classic Schwarzschild photon-orbit approximation
//     d2x/dt2 = -1.5 * h^2 * x / |x|^5      (Rs = 1, h = |x x v|)
// which reproduces the shadow (~2.6 Rs) and a photon ring at r = 1.5 Rs. The thin accretion disk
// lies in the y = 0 plane; every crossing is shaded with a Shakura-Sunyaev-like temperature
// profile, Keplerian differential rotation, relativistic Doppler beaming and gravitational
// redshift. Because rays curve, disk light naturally appears over and under the shadow.
//
// The camera is a static observer at finite r: a pixel's local direction is converted to the orbit's
// (dr/dl, r dphi/dl) by dividing its tangential part by sqrt(1 - Rs/r), so the shadow has its exact
// size at every distance (checked against the Blender geodesic reference: -0.02 % at 26 Rs).
// Redshift is exact for a circular Keplerian emitter: g = sqrt(1 - 1.5 Rs/r) / (1 - Omega L_z).
//
// Two ways to find the rays (same physics):
//   LUT_GEODESICS 1: exact Schwarzschild orbits precomputed in the Blender lab (geodesic_v2.bin):
//                    every disk crossing is found analytically, no marching (all tiers; they differ
//                    in LUT_CROSSINGS, i.e. how many lensed images are drawn).
//   LUT_GEODESICS 0: velocity-Verlet march with RAY_STEPS steps, only if the table failed to load.
//
// Compile-time knobs (injected per quality tier): RAY_STEPS, OCTAVES, STAR_LAYERS, NEBULA, ANALYTIC_GLOW,
// LUT_GEODESICS, LUT_CROSSINGS.

precision highp float;

in vec2 vUv;
out vec4 fragColor;

uniform float uAspect;
uniform vec2 uCenter;        // black hole centre in viewport uv (GL convention, y up)
uniform float uFov;          // tan(half vertical fov)
uniform float uPixelAngle;   // angular size of one render-target pixel (anti-aliases stars)
uniform vec3 uCamPos;
uniform vec3 uCamRight;
uniform vec3 uCamUp;
uniform vec3 uCamFwd;
uniform float uTime;
uniform float uDiskTime;     // disk rotation phase, advanced by energy * clamped dt
uniform float uLens;
uniform float uTunnel;
uniform float uDiskEnergy;
uniform float uHueShift;
uniform float uStarSeed;
uniform float uDesat;
uniform float uRingBoost;
uniform float uShadowR;      // shadow radius in viewport-height units (for glow)
uniform vec2 uHolePc;        // where the hole projects (same units as pc); moves when the user looks around
uniform vec3 uPal0;          // hottest (inner)
uniform vec3 uPal1;
uniform vec3 uPal2;
uniform vec3 uPal3;          // coolest (outer)
uniform vec3 uNebula;
uniform vec3 uGrade;         // ambient theme colour grade (multiplier, ~1)
uniform float uSnow;         // ambient theme: drifting snow amount
uniform float uShape;        // 0 plain, 1 crystal, 2 nebula, 3 constellation
uniform float uShapeAmt;
uniform float uLdr;          // 1 when rendering straight to an 8-bit target
uniform float uExposure;
uniform int uDebug;          // developer ablation: 1 no march, 2 no stars, 3 no portals, 4 half steps

const float RS = 1.0;
const float R_IN = 3.0;
const float R_OUT = 13.5;
const float TAU = 6.2831853;
const float PI = 3.1415926;
// Visual Keplerian rate (rad per unit uDiskTime at r = 1): the inner disk laps in ~20 s, the outer
// edge in ~2 min, so the differential shear of the orbiting plasma is clearly visible.
const float DISK_OMEGA = 2.0;

// Disk turbulence, baked once into a tiling mipmapped RG texture (disk_bake.frag): R = filaments,
// G = finer second layer, both over q = (7.5 log r, 22 turns), q.x in [7, 20], q.y tiling every 22.
uniform sampler2D uDiskNoise;
uniform vec2 uDiskNoiseSize;   // texels

// Galactic band baked in the Blender lab (equirect, y-up: lon = atan(z, x), lat = asin(y)).
uniform sampler2D uSkyBand;
uniform float uSkyBandLevels;  // mip count, for the footprint-based LOD

#if LUT_GEODESICS
// Geodesic lookup table (see Pagae_Blender_Lab/Scripts/make_geodesic_lut.py, geodesic_v2.bin).
uniform highp sampler2D uLutU;    // R16F, NC x NB: u(psi)/u_end on psi = psi_end * i/(NC-1)
uniform highp sampler2D uLutPsi;  // R16F, NC x NB: psi(q)/psi_end on u = u_end (1 - q^2)
uniform highp sampler2D uLutRow;  // RG32F, NB x 1: (u_end, psi_end)
uniform vec4 uLutMeta;            // (b_c, b_max, x_c, d0) in Rs units
uniform vec2 uLutN;               // (rows NB, columns NC)
#endif

float redshift(float r, float Ly) {
    float rs = RS * uLens;
    float om = sqrt(0.5 * rs / (r * r * r));
    return sqrt(max(1.0 - 1.5 * rs / r, 0.02)) / max(1.0 - om * Ly, 0.05);
}

vec3 palette(float t) {
    vec3 c = mix(uPal3, uPal2, smoothstep(0.0, 0.28, t));
    c = mix(c, uPal1, smoothstep(0.22, 0.58, t));
    c = mix(c, uPal0, smoothstep(0.55, 1.0, t));
    return c;
}

// Shades one disk crossing. Returns premultiplied colour and coverage.
// [w] is the world-space size of this pixel at the hit (ray path length x pixel angle).
// [k] counts earlier disk crossings: light that already wrapped around the hole (the lensed arc
// over and under the shadow) arrives through a diverging beam, so its footprint is larger than
// the straight-path estimate and it gets a coarser mip.
vec4 diskSample(vec3 h, vec3 v, float w, float k, float Ly) {
    float r = length(h.xz);
    if (r < R_IN * 0.9 || r > R_OUT) return vec4(0.0);

    float th = atan(h.z, h.x);
    float omega = DISK_OMEGA * pow(r, -1.5);            // Keplerian: inner rings lap the outer ones
    float turns = (th - omega * uDiskTime) / TAU;

    // Orbit-aligned turbulence: high radial frequency, low azimuthal -> sheared plasma filaments.
    vec2 q = vec2(log(r) * 7.5, turns * 22.0);
    // Footprint in lattice units along each axis (d log r = w / r; d turns = w / (2 pi r)).
    // The grazing view of the disk plane stretches the footprint; |v.y| is the foreshortening.
    float fs = w / (r * max(abs(v.y), 0.12));
    // One trilinear lookup; the mip level comes from this pixel's footprint on the disk, so fine
    // filaments fade to their average instead of aliasing into moire.
    vec2 tuv = vec2((q.x - 7.0) / 13.0, q.y / 22.0);
    float lod = log2(max(7.5 * fs * uDiskNoiseSize.x / 13.0, 22.0 / TAU * fs * uDiskNoiseSize.y / 22.0) + 1e-6);
    lod += float(DISK_LOD_BIAS_X10) * 0.1 + k * 0.75;
    vec2 nn = textureLod(uDiskNoise, tuv, max(lod, 0.0)).rg;
    float n1 = nn.r;
    float n2 = nn.g;
    // The contrast curve would re-sharpen what the mip just averaged, so it relaxes as the
    // footprint grows. Only where aliasing was actually seen: the lensed images (k > 0) and the
    // low-resolution tiers. The direct image on High/Ultra keeps the full filament contrast.
    float soften = clamp(lod * 0.08, 0.0, 0.22) * min(1.0, k + float(DISK_LOD_BIAS_X10) * 0.2);
    float fil = smoothstep(0.32 - soften, 0.92 + soften, n1 * 0.62 + n2 * 0.55);

    // Temperature: T ~ r^-3/4 * (1 - sqrt(r_in / r))^1/4, normalised to ~1 at its peak.
    float x = R_IN / r;
    float temp = 2.05 * pow(x, 0.75) * pow(max(1.0 - sqrt(x * 0.985), 0.0), 0.25);
    float edge = smoothstep(R_IN * 0.9, R_IN * 1.12, r) * (1.0 - smoothstep(R_OUT * 0.62, R_OUT, r));

    // Doppler + gravitational redshift, exact for a circular Keplerian emitter seen from far away:
    // g = sqrt(1 - 1.5 Rs/r) / (1 - Omega L_z), Omega = sqrt(0.5 Rs / r^3), L_z the photon's
    // angular momentum about the disk's spin axis (the disk turns about -y, so L_z = L.y of the
    // traced ray). Bolometric intensity scales as g^4: the approaching side is much brighter.
    float g = redshift(r, Ly);
    float beam = g * g * g * g;

    // Cooler colours reach further in so the outer disk reads amber -> violet -> blue, not muddy brown.
    float t = clamp(pow(temp, 1.6) * mix(0.85, 1.2, fil) * (0.7 + 0.4 * g), 0.0, 1.15);
    vec3 col = hueRotate(palette(t), uHueShift);
    float I = (0.2 + 1.9 * temp * temp) * beam * uDiskEnergy * (0.45 + 0.95 * fil);
    float alpha = clamp(edge * (0.22 + 0.8 * fil) * 0.9, 0.0, 0.94);
    return vec4(col * I * alpha, alpha);
}

// vnoise3 (trilinear value noise) comes from common.glsl.

vec3 starField(vec3 d) {
    vec3 col = vec3(0.0);
    for (int l = 0; l < STAR_LAYERS; l++) {
        float fl = float(l);
        float s = 85.0 + fl * 75.0;
        vec3 p = d * s + uStarSeed * 13.1 + fl * 41.0;
        vec3 c = floor(p);
        vec3 f = fract(p);
        vec3 h = hash33(c);
        float dist = length(f - (0.2 + 0.6 * h));
        float b = pow(hash13(c + 17.0), 16.0 - fl * 4.0);
        float size = max(0.05 + 0.09 * b, uPixelAngle * s * 0.75);
        float star = smoothstep(size, 0.0, dist) * (0.12 + b * 3.2);
        float twinkle = 0.82 + 0.18 * sin(uTime * (0.8 + h.x * 2.5) + h.y * 20.0);
        vec3 tint = mix(vec3(0.72, 0.8, 1.0), vec3(1.0, 0.8, 0.6), h.z);
        col += star * twinkle * tint * (1.0 - fl * 0.22);
    }
#if NEBULA
    // Galactic band and faint emission nebulae, baked once in the Blender lab (make_starmap.py):
    // one texture lookup instead of two 3D noise evaluations. The theme's nebula colour tints it.
    vec2 suv = vec2(atan(d.z, d.x) * (1.0 / TAU) + 0.5, 0.5 - asin(clamp(d.y, -1.0, 1.0)) * (1.0 / 3.1415926));
    float slod = clamp(log2(max(uPixelAngle * 512.0 / 3.1415926, 1e-4)), 0.0, uSkyBandLevels - 1.0);
    vec3 sb = textureLod(uSkyBand, suv, slod).rgb;
    sb *= sb;                                     // stored with gamma 1/2 -> linear
    float sl = dot(sb, vec3(0.2126, 0.7152, 0.0722));
    // Ambient theme: a soft, very large-scale mist in the theme's colour, densest around the band
    // (its blurred mips) and broken up by two octaves of low-frequency noise, so the whole sky takes
    // the theme's mood without lifting the black levels behind the UI.
    vec3 sbb = textureLod(uSkyBand, suv, min(slod + 3.0, uSkyBandLevels - 1.0)).rgb;
    float glow = dot(sbb * sbb, vec3(0.2126, 0.7152, 0.0722));
    float m = vnoise3(d * 2.3 + uStarSeed * 0.37) * 0.65 + vnoise3(d * 5.1 - uStarSeed * 0.21) * 0.35;
    float mist = smoothstep(0.42, 0.95, m);
    col += sb * 0.045 + uNebula * (sl * 0.09 + glow * 0.22 + mist * mist * 0.034);
#else
    float band = exp(-pow(dot(d, normalize(vec3(0.25, 1.0, 0.35))), 2.0) * 9.0);
    col += vec3(0.45, 0.55, 0.85) * band * 0.012;
#endif
    return col;
}

// Ambient theme "Snowfall": three parallax layers of soft flakes drifting down and sideways in
// screen space. Sparse (about one cell in three holds a flake) and dim, so text stays readable.
vec3 snow(vec2 uv) {
    vec3 col = vec3(0.0);
    vec2 q = vec2(uv.x * uAspect, uv.y);
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float n = 7.0 + fi * 6.0;                      // far layers: smaller cells, smaller flakes
        float speed = 0.07 - fi * 0.017;
        vec2 p = q * n + vec2(sin(uTime * 0.21 + fi * 1.7) * 0.6, uTime * speed * n);
        vec2 c = floor(p);
        float h1 = hash12(c + fi * 19.3);
        float h2 = hash12(c + fi * 7.7 + 3.1);
        if (h1 < 0.66) continue;
        vec2 at = vec2(0.2 + 0.6 * h2, 0.2 + 0.6 * fract(h1 * 7.13));
        at.x += 0.12 * sin(uTime * (0.6 + h2) + h1 * 30.0);
        float d = length(fract(p) - at);
        float size = 0.05 + 0.05 * h2 - fi * 0.012;
        float flake = smoothstep(size, size * 0.2, d);
        col += vec3(0.86, 0.91, 1.0) * flake * (0.22 - fi * 0.055);
    }
    return col;
}

// Wormhole transit: radial star streaks flying past toward a ring portal.
vec3 tunnel(vec2 pc) {
    float r = length(pc);
    float a = atan(pc.y, pc.x) / TAU + 0.5;
    float z = 0.32 / max(r, 0.015);
    vec3 col = vec3(0.0);
    for (int i = 0; i < 3; i++) {
        float fi = float(i);
        float N = 80.0 + fi * 66.0;
        float bin = floor(a * N);
        float h1 = hash12(vec2(bin, fi * 7.1));
        float h2 = hash12(vec2(bin, fi * 3.7 + 1.0));
        float seg = fract((z * (0.6 + 0.8 * h1) + uTime * (2.2 + 1.8 * h2)) * 0.33 + h1 * 9.0);
        float streak = smoothstep(0.0, 0.04, seg) * smoothstep(0.45 + 0.4 * h2, 0.0, seg);
        float thin = smoothstep(0.5, 0.12, abs(fract(a * N) - 0.5));
        vec3 tint = h1 > 0.93 ? vec3(1.0, 0.55, 0.22) : mix(vec3(0.2, 0.45, 1.0), vec3(0.65, 0.82, 1.0), h2);
        col += tint * streak * thin * (0.15 + 2.4 * h2 * h2 * h2) * smoothstep(0.02, 0.22, r);
    }
    float ring = exp(-pow((r - 0.15) / 0.011, 2.0));
    float inner = smoothstep(0.16, 0.0, r);
    float nb = vnoise2(pc * 9.0 + vec2(uTime * 0.15, 0.0));
    col += vec3(0.32, 0.58, 1.0) * ring * 1.5;
    col += vec3(0.1, 0.2, 0.42) * inner * (0.35 + nb);
    col += vec3(0.015, 0.04, 0.1) * smoothstep(1.2, 0.15, r);
    return col;
}

// "Thought physics": a purely decorative echo of the answer's shape around the disk.
vec3 thoughtShape(vec2 pc, vec3 col) {
    if (uShapeAmt <= 0.001) return col;
    float r = length(pc);
    float a = atan(pc.y, pc.x);
    float band = smoothstep(uShadowR * 1.6, uShadowR * 2.2, r) * smoothstep(uShadowR * 4.2, uShadowR * 2.8, r);
    vec3 add = vec3(0.0);
    if (uShape < 1.5) {
        add = uPal0 * pow(abs(cos(3.0 * a + uTime * 0.2)), 60.0) * 0.5;
    } else if (uShape < 2.5) {
        add = mix(uPal2, uPal3, 0.5) * smoothstep(0.45, 0.9, vnoise2(vec2(a * 2.0, r * 8.0 - uTime * 0.3))) * 0.35;
    } else {
        float k = floor((a / TAU + 0.5) * 18.0);
        float s = step(0.6, hash12(vec2(k, 3.0)));
        float ang = (k + 0.5) / 18.0 * TAU - 3.1415926;
        vec2 dotPos = vec2(cos(ang), sin(ang)) * uShadowR * 3.1;
        add = uPal1 * s * smoothstep(0.012, 0.0, length(pc - dotPos)) * 2.0;
        band = 1.0;
    }
    return col + add * band * uShapeAmt;
}

// Photon ring: light that orbited the photon sphere (r = 1.5 Rs) once or more before escaping.
// These higher-order images of the disk pile up in an exponentially thin band just outside the
// critical impact parameter b_c (each extra half-orbit shrinks the band by e^-pi in Schwarzschild).
// No step budget resolves that band, so it is shaded analytically, but only from what is physically
// there: the inner disk's own emission, Doppler-beamed by the disk's motion where the grazing
// photons last skimmed it. No disk light, no ring; never a uniform painted circle.
vec3 photonRing(float b, float bc, float bw, float alpha, vec3 rd, float Ly) {
    // Point on the photon sphere seen at this pixel's position angle, and the photon's direction
    // when it leaves toward the camera.
    vec3 side = rd - uCamFwd * dot(rd, uCamFwd);
    float sl = length(side);
    if (sl < 1e-5) return vec3(0.0);
    // Disk matter feeding the ring: inner disk (near the temperature peak), Keplerian speed; the
    // grazing photon keeps this pixel's angular momentum, so the redshift is exact for it.
    float rr = R_IN * 1.35;
    float g = redshift(rr, Ly);
    float beam = g * g * g * g;
    float x = R_IN / rr;
    float temp = 2.05 * pow(x, 0.75) * pow(max(1.0 - sqrt(x * 0.985), 0.0), 0.25);
    float I = (0.2 + 1.9 * temp * temp) * beam * uDiskEnergy;
    vec3 c = hueRotate(palette(clamp(pow(temp, 1.6) * (0.7 + 0.4 * g), 0.0, 1.15)), uHueShift);
    // Band profile in impact-parameter space: one-sided (nothing escapes below b_c). The second-order
    // image is about e^-pi of the first-order arc's width, ~0.6% of b_c. Never narrower than one pixel
    // footprint, with height scaled down to keep its energy, so it neither breaks up nor stair-steps
    // at low render scales. The band carries only the inner disk's filaments, so its effective
    // coverage is low (0.12): a faint thread at the shadow's edge, never a painted outline.
    float w = max(0.006, bw / bc);
    float u = max(b - bc, 0.0) / (bc * w);
    float band = smoothstep(bc - bw, bc + bw, b) * exp(-u * u) * (0.006 / w) * 0.12;
    // Disk matter in front hides the ring completely; the answer's arrival brightens this same ring.
    float clear = (1.0 - alpha) * (1.0 - alpha);
    clear *= clear; clear *= clear;
    return c * I * band * clear * (1.0 + 0.6 * uRingBoost);
}

void main() {
    vec2 uv = vUv;
    vec2 pc = (uv - uCenter) * vec2(uAspect, 1.0);
    vec3 col = vec3(0.0);
    // Alpha carries how much the hole/disk occludes what lies beyond it (bodies behind the hole are
    // composited under the disk's light by the body pass).
    float occl = 1.0;

    if (uTunnel < 0.995) {
        vec3 rd = normalize(uCamFwd + (uCamRight * pc.x + uCamUp * pc.y) * 2.0 * uFov);
        float k = RS * uLens;                      // the lens strength scales Rs
        float r0 = length(uCamPos);
        vec3 e1 = uCamPos / r0;
        // Static observer: the tangential part of the local direction is divided by sqrt(1 - Rs/r)
        // so that the impact parameter is b = r sin(alpha) / sqrt(1 - Rs/r), with unit speed at infinity.
        float fobs = sqrt(max(1.0 - k / r0, 0.05));
        float vr = dot(rd, e1);
        vec3 v = vr * e1 + (rd - vr * e1) / fobs;
        vec3 L = cross(uCamPos, v);
        float h2 = dot(L, L);
        vec3 acc = vec3(0.0);
        float alpha = 0.0;
        bool captured = false;
        // Exact shadow edge: a ray is captured iff its impact parameter b = |x * v| is below the
        // critical b_c = 3*sqrt(3)/2 Rs. Softening it over one pixel's footprint anti-aliases the
        // horizon independently of step budget and camera framing.
        float b = sqrt(h2);
        float bc = 2.5980762 * k;
        float bw = uPixelAngle * r0 / fobs * 1.2;
        float bgVis = smoothstep(bc - bw, bc + bw, b);
        vec3 escDir = normalize(v);

#if LUT_GEODESICS
        // Exact Schwarzschild orbit from the lookup table (units of Rs = k). The orbit is planar:
        // position at in-plane angle phi from the camera is r(phi) (cos phi e1 + sin phi e2).
        float bt = b / k;
        float u0 = k / r0;
        bool inward = vr < 0.0;
        if (bt < 1e-4) {
            captured = inward;                     // radial ray: straight in or straight out
        } else if (bt > uLutMeta.y) {
            // Beyond the table: periapsis > 100 Rs, no disk in reach; first-order deflection
            // (Rs/b)(1 + cos chi) still bends the sky.
            vec3 vn = normalize(v);
            float dl = (1.0 / bt) * (1.0 + dot(vn, -e1));
            escDir = cos(dl) * vn + sin(dl) * cross(L / b, vn);
        } else {
            vec3 e2 = cross(L / b, e1);
            bool capRow = bt < uLutMeta.x;
            float nb = uLutN.x;
            // Rows are spaced logarithmically in |b - b_c| (scale d0), where the winding diverges.
            float d0 = uLutMeta.w;
            float rowX = bt < uLutMeta.x
                ? uLutMeta.z * (1.0 - log(1.0 + (uLutMeta.x - bt) / d0) / log(1.0 + uLutMeta.x / d0))
                : uLutMeta.z + (1.0 - uLutMeta.z) * min(log(1.0 + (bt - uLutMeta.x) / d0) / log(1.0 + (uLutMeta.y - uLutMeta.x) / d0), 1.0);
            rowX *= nb - 1.0;
            // Never blend a captured row with an escaping one (their orbits differ in kind).
            float lastCap = floor(uLutMeta.z * (nb - 1.0));
            rowX = capRow ? min(rowX, lastCap) : max(rowX, lastCap + 1.0);
            float rowT = (rowX + 0.5) / nb;
            int ri = int(rowX);
            vec2 re = mix(texelFetch(uLutRow, ivec2(ri, 0), 0).rg,
                          texelFetch(uLutRow, ivec2(min(ri + 1, int(nb) - 1), 0), 0).rg, rowX - float(ri));
            float uEnd = re.x, psiE = re.y;
            float cs = (uLutN.y - 1.0) / uLutN.y, co = 0.5 / uLutN.y;
            if (!capRow && u0 > uEnd * 1.002) {
                captured = true;                   // inside the photon sphere's inner branch: falls in
            } else {
                float qc = sqrt(clamp(1.0 - u0 / uEnd, 0.0, 1.0));
                float psi0 = psiE * texture(uLutPsi, vec2(qc * cs + co, rowT)).r;
                // sigma: angle along the orbit from its incoming asymptote; folded at periapsis.
                float sig0 = inward ? psi0 : 2.0 * psiE - psi0;
                float sigEnd = (inward && capRow) ? psiE : 2.0 * psiE;
                captured = inward && capRow;
                float A = e1.y, B = e2.y;
                float imageFade = smoothstep(bc * 1.03, bc * 1.45, b);
                if (A * A + B * B > 1e-8) {
                    float phi1 = mod(atan(B, A) + 0.5 * PI, PI);
                    for (int i = 0; i < LUT_CROSSINGS; i++) {
                        float ph = phi1 + float(i) * PI;
                        float sig = sig0 + ph;
                        if (sig >= sigEnd) break;
                        float sf = sig <= psiE ? sig : 2.0 * psiE - sig;
                        float u = uEnd * texture(uLutU, vec2(clamp(sf / psiE, 0.0, 1.0) * cs + co, rowT)).r;
                        float rr = k / max(u, 1e-4);
                        vec3 rh = cos(ph) * e1 + sin(ph) * e2;
                        vec3 hit = rr * rh;
                        float up = sqrt(max(1.0 / (bt * bt) - u * u + u * u * u, 0.0)) * (sig <= psiE ? 1.0 : -1.0);
                        vec3 dir = normalize(-up * rh + u * (cos(ph) * e2 - sin(ph) * e1));
                        // Path length: straight distance, plus the arc once the ray wraps the hole.
                        float path = length(hit - uCamPos) + rr * max(ph - 0.5 * PI, 0.0);
                        vec4 dc = diskSample(hit, dir, uPixelAngle * path, float(i), L.y);
                        // Art direction (same rule as the star-free band below): the thin wrapped
                        // images that hug the shadow would break its round silhouette, so images
                        // after the first crossing fade out inside b < 1.45 b_c. Geometry stays exact.
                        if (i > 0) dc *= imageFade;
                        acc += (1.0 - alpha) * dc.rgb;
                        alpha += (1.0 - alpha) * dc.a;
                        if (alpha > 0.97) break;
                    }
                }
                float phiEnd = sigEnd - sig0;      // the asymptotic direction is radial at infinity
                escDir = cos(phiEnd) * e1 + sin(phiEnd) * e2;
            }
        }
#else
        vec3 p = uCamPos;
        bool march = true;
        float crossings = 0.0;
        // Far camera (launch intro): bending is negligible out there, so fly straight to r = 40
        // first; the march budget is then spent where the lensing actually happens.
        float c0 = dot(p, p) - 1600.0;
        if (c0 > 0.0) {
            float va = dot(v, v);
            float b0 = dot(p, v);
            float disc = b0 * b0 - va * c0;
            if (disc < 0.0 || b0 > 0.0) march = false; else p += v * ((-b0 - sqrt(disc)) / va);
        }
        float path = length(p - uCamPos);
        const float STEP_K = 5.6 / float(RAY_STEPS);
        if (uDebug == 1) march = false;
        float rp2 = dot(p, p);
        vec3 ag = -1.5 * h2 * p / (rp2 * rp2 * sqrt(rp2)) * uLens;
        int steps = uDebug == 4 ? RAY_STEPS / 2 : RAY_STEPS;
        for (int i = 0; i < RAY_STEPS; i++) {
            if (!march || i >= steps) break;
            float r2 = dot(p, p);
            float r = sqrt(r2);
            if (r < k) { captured = true; break; }
            // Below the critical impact parameter an ingoing ray has no turning point: inside the
            // disk's inner edge it can never cross the disk again, so it is done.
            if (r < R_IN * 0.9 && b < bc && dot(p, v) < 0.0) { captured = true; break; }
            // Step length varies smoothly with r. (A stepwise factor made neighbouring rays take
            // differently sized steps, so their integration errors jumped from pixel to pixel and
            // the lensed arcs' edges came out saw-toothed.)
            float dt = clamp(STEP_K * r * mix(0.55, 1.0, smoothstep(3.0, 5.0, r)) * mix(1.0, 1.7, smoothstep(8.0, 10.0, r)), 0.012, 3.0);
            // Velocity Verlet (kick-drift-kick): second order for the same single acceleration per
            // step as Euler. Checked against a fine RK4 reference of the same camera: the lensed
            // image's disk radius error drops ~20x (High: median 0.27 -> 0.015 Rs; Low: 0.84 -> 0.10).
            vec3 vh = v + ag * (0.5 * dt);
            vec3 pn = p + vh * dt;
            float rn2 = dot(pn, pn);
            vec3 agn = -1.5 * h2 * pn / (rn2 * rn2 * sqrt(rn2)) * uLens;
            vec3 vn = vh + agn * (0.5 * dt);
            if (p.y * pn.y < 0.0) {
                float t = p.y / (p.y - pn.y);
                vec4 dc = diskSample(mix(p, pn, t), normalize(mix(v, vn, t)), uPixelAngle * (path + dt * t), crossings, L.y);
                if (crossings > 0.0) dc *= smoothstep(bc * 1.03, bc * 1.45, b);
                crossings += 1.0;
                acc += (1.0 - alpha) * dc.rgb;
                alpha += (1.0 - alpha) * dc.a;
                if (alpha > 0.97) break;
            }
            path += dt;
            p = pn;
            v = vn;
            ag = agn;
            // Outgoing and beyond the disk: nothing left to hit and the remaining bend is < 1 degree.
            if (r > R_OUT + 2.0 && dot(p, v) > 0.0) break;
        }
        escDir = normalize(v);
#endif
        // Background (stars) is weighted by the analytic shadow mask; rays well inside it skip the
        // star field entirely.
        // Readability over strict physics: the thin band of lensed sky between the shadow edge and the
        // disk's inner image reads as "inside the hole", so stars fade out across it and the centre
        // stays fully dark.
        float starVis = bgVis * smoothstep(bc * 1.03, bc * 1.45, b);
        vec3 bg = (starVis > 0.0 && alpha < 0.97 && uDebug != 2) ? starField(escDir) * starVis : vec3(0.0);
        if (bgVis < 1.0) captured = true;
        col = acc + bg * (1.0 - alpha);
        occl = max(alpha, 1.0 - bgVis);
        vec2 hp = pc - uHolePc;
        col += photonRing(b, bc, bw, alpha, rd, L.y);
#if ANALYTIC_GLOW
        // No bloom pass on this tier: fold a cheap halo into the main pass.
        // Never inside the shadow: captured rays stay black (the event horizon must read as dark).
        // The halo starts outside the dark band (not at the shadow edge): a glow hugging the edge
        // and cut hard by the shadow read as a murky dark-green rim above the hole.
        float g = captured ? 0.0 : exp(-max(length(hp) - uShadowR, 0.0) / (uShadowR * 0.6));
        g *= smoothstep(bc * 1.15, bc * 1.7, b);
        col += uPal1 * g * 0.025 * uDiskEnergy * (1.0 - alpha);
#endif
    }

    col *= uGrade;
    if (uSnow > 0.0) col += snow(uv) * uSnow * (1.0 - uTunnel);
    if (uTunnel > 0.0) col = mix(col, tunnel(pc), uTunnel);
    col = thoughtShape(pc - uHolePc, col);
    col = mix(col, vec3(dot(col, vec3(0.299, 0.587, 0.114))), uDesat);
    if (uLdr > 0.5) col = tonemapAces(col * uExposure);
    fragColor = vec4(col, max(occl, uTunnel));
}
