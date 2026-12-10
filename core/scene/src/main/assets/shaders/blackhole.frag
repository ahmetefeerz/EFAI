// EfAi black hole: physically *inspired* real-time render (not a scientific simulation).
//
// Rays are bent with the classic Schwarzschild photon-orbit approximation
//     d2x/dt2 = -1.5 * h^2 * x / |x|^5      (Rs = 1, h = |x x v|)
// which reproduces the shadow (~2.6 Rs) and a photon ring at r = 1.5 Rs. The thin accretion disk
// lies in the y = 0 plane; every crossing is shaded with a Shakura-Sunyaev-like temperature
// profile, Keplerian differential rotation, relativistic Doppler beaming and gravitational
// redshift. Because rays curve, disk light naturally appears over and under the shadow.
//
// Compile-time knobs (injected per quality tier): RAY_STEPS, OCTAVES, STAR_LAYERS, NEBULA, ANALYTIC_GLOW.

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
uniform float uShape;        // 0 plain, 1 crystal, 2 nebula, 3 constellation
uniform float uShapeAmt;
uniform float uLdr;          // 1 when rendering straight to an 8-bit target
uniform float uExposure;
uniform int uDebug;          // developer ablation: 1 no march, 2 no stars, 3 no portals, 4 half steps

const float RS = 1.0;
const float R_IN = 3.0;
const float R_OUT = 13.5;
const float TAU = 6.2831853;

// Disk turbulence, baked once into a tiling mipmapped RG texture (disk_bake.frag): R = filaments,
// G = finer second layer, both over q = (7.5 log r, 22 turns), q.x in [7, 20], q.y tiling every 22.
uniform sampler2D uDiskNoise;
uniform vec2 uDiskNoiseSize;   // texels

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
vec4 diskSample(vec3 h, vec3 v, float w, float k) {
    float r = length(h.xz);
    if (r < R_IN * 0.9 || r > R_OUT) return vec4(0.0);

    float th = atan(h.z, h.x);
    float omega = 0.9 * pow(r, -1.5);                   // Keplerian: inner rings lap the outer ones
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

    // Relativistic Doppler beaming + gravitational redshift.
    vec3 tang = normalize(vec3(-h.z, 0.0, h.x));
    float beta = 0.9 * sqrt(0.5 / r);
    float gamma = inversesqrt(1.0 - beta * beta);
    float D = 1.0 / (gamma * (1.0 - beta * dot(tang, -v)));
    float g = D * sqrt(max(1.0 - RS / r, 0.0));
    float beam = mix(1.0, g * g * g, 0.72);

    // Cooler colours reach further in so the outer disk reads amber -> violet -> blue, not muddy brown.
    float t = clamp(pow(temp, 1.6) * mix(0.85, 1.2, fil) * (0.7 + 0.4 * g), 0.0, 1.15);
    vec3 col = hueRotate(palette(t), uHueShift);
    float I = (0.2 + 1.9 * temp * temp) * beam * uDiskEnergy * (0.45 + 0.95 * fil);
    float alpha = clamp(edge * (0.22 + 0.8 * fil) * 0.9, 0.0, 0.94);
    return vec4(col * I * alpha, alpha);
}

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
    float band = exp(-pow(dot(d, normalize(vec3(0.25, 1.0, 0.35))), 2.0) * 9.0);
    col += vec3(0.45, 0.55, 0.85) * band * 0.012;
#if NEBULA
    float neb = vnoise3(d * 2.2 + uStarSeed) * 0.6 + vnoise3(d * 4.7 + 3.1) * 0.4;
    col += uNebula * (0.012 + 0.05 * band) * smoothstep(0.38, 0.92, neb);
#endif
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
vec3 photonRing(float b, float bc, float bw, float alpha, vec3 rd) {
    // Point on the photon sphere seen at this pixel's position angle, and the photon's direction
    // when it leaves toward the camera.
    vec3 side = rd - uCamFwd * dot(rd, uCamFwd);
    float sl = length(side);
    if (sl < 1e-5) return vec3(0.0);
    vec3 ps = side / sl * (1.5 * RS * uLens);
    vec3 nPhoton = -uCamFwd;
    // Disk matter at that azimuth: inner disk (near the temperature peak), Keplerian speed.
    float rr = R_IN * 1.35;
    vec2 az = normalize(ps.xz + vec2(1e-5, 0.0));
    vec3 tang = vec3(-az.y, 0.0, az.x);
    float beta = 0.9 * sqrt(0.5 / rr);
    float gamma = inversesqrt(1.0 - beta * beta);
    float D = 1.0 / (gamma * (1.0 - beta * dot(tang, nPhoton)));
    float g = D * sqrt(1.0 - RS / rr);
    float beam = mix(1.0, g * g * g, 0.72);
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
        vec3 p = uCamPos;
        vec3 v = rd;
        vec3 L = cross(p, v);
        float h2 = dot(L, L);
        vec3 acc = vec3(0.0);
        float alpha = 0.0;
        bool captured = false;
        bool march = true;
        float crossings = 0.0;
        // Far camera (launch intro): bending is negligible out there, so fly straight to r = 40
        // first; the march budget is then spent where the lensing actually happens.
        float c0 = dot(p, p) - 1600.0;
        if (c0 > 0.0) {
            float b0 = dot(p, v);
            float disc = b0 * b0 - c0;
            if (disc < 0.0 || b0 > 0.0) march = false; else p += v * (-b0 - sqrt(disc));
        }
        // Exact shadow edge: a ray is captured iff its impact parameter b = |x * v| is below the
        // critical b_c = 3*sqrt(3)/2 Rs (uLens scales Rs). Softening it over one pixel's footprint
        // anti-aliases the horizon independently of step budget and camera framing.
        float b = sqrt(h2);
        float bc = 2.598 * RS * uLens;
        float bw = uPixelAngle * length(uCamPos) * 1.2;
        float bgVis = smoothstep(bc - bw, bc + bw, b);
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
            if (r < RS) { captured = true; break; }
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
                vec4 dc = diskSample(mix(p, pn, t), normalize(mix(v, vn, t)), uPixelAngle * (path + dt * t), crossings);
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
        // Background (stars) is weighted by the analytic shadow mask; rays well inside it skip the
        // star field entirely.
        // Readability over strict physics: the thin band of lensed sky between the shadow edge and the
        // disk's inner image reads as "inside the hole", so stars fade out across it and the centre
        // stays fully dark.
        float starVis = bgVis * smoothstep(bc * 1.03, bc * 1.45, b);
        vec3 bg = (starVis > 0.0 && alpha < 0.97 && uDebug != 2) ? starField(normalize(v)) * starVis : vec3(0.0);
        if (bgVis < 1.0) captured = true;
        col = acc + bg * (1.0 - alpha);
        occl = max(alpha, 1.0 - bgVis);
        vec2 hp = pc - uHolePc;
        col += photonRing(b, bc, bw, alpha, rd);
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

    if (uTunnel > 0.0) col = mix(col, tunnel(pc), uTunnel);
    col = thoughtShape(pc - uHolePc, col);
    col = mix(col, vec3(dot(col, vec3(0.299, 0.587, 0.114))), uDesat);
    if (uLdr > 0.5) col = tonemapAces(col * uExposure);
    fragColor = vec4(col, max(occl, uTunnel));
}
