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
uniform vec3 uPal0;          // hottest (inner)
uniform vec3 uPal1;
uniform vec3 uPal2;
uniform vec3 uPal3;          // coolest (outer)
uniform vec3 uNebula;
uniform vec4 uPortals[5];    // x, y (gl uv), radius (viewport-height units), alpha
uniform vec4 uPortalCol[5];  // rgb, seed
uniform float uPortalAlpha;
uniform float uShape;        // 0 plain, 1 crystal, 2 nebula, 3 constellation
uniform float uShapeAmt;
uniform float uLdr;          // 1 when rendering straight to an 8-bit target
uniform float uExposure;

const float RS = 1.0;
const float R_IN = 3.0;
const float R_OUT = 13.5;
const float TAU = 6.2831853;

float fbmTiled(vec2 x, float P) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < OCTAVES; i++) {
        s += a * vnoiseTiled(x, P);
        x = vec2(x.x * 2.03 + 1.7, x.y * 2.0);
        P *= 2.0;
        a *= 0.5;
    }
    return s;
}

vec3 palette(float t) {
    vec3 c = mix(uPal3, uPal2, smoothstep(0.0, 0.28, t));
    c = mix(c, uPal1, smoothstep(0.22, 0.58, t));
    c = mix(c, uPal0, smoothstep(0.55, 1.0, t));
    return c;
}

// Shades one disk crossing. Returns premultiplied colour and coverage.
vec4 diskSample(vec3 h, vec3 v) {
    float r = length(h.xz);
    if (r < R_IN * 0.9 || r > R_OUT) return vec4(0.0);

    float th = atan(h.z, h.x);
    float omega = 0.9 * pow(r, -1.5);                   // Keplerian: inner rings lap the outer ones
    float turns = (th - omega * uDiskTime) / TAU;

    // Orbit-aligned turbulence: high radial frequency, low azimuthal -> sheared plasma filaments.
    vec2 q = vec2(log(r) * 7.5, turns * 22.0);
    float n1 = fbmTiled(q, 22.0);
    // Second layer at a lower radial multiplier: 2.3x aliased into moire stripes on the emulator at Ultra.
    float n2 = fbmTiled(q * vec2(1.5, 2.0) + vec2(5.1, 0.0), 44.0);
    float fil = smoothstep(0.32, 0.92, n1 * 0.62 + n2 * 0.55);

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

vec3 portals(vec2 uv, vec3 col) {
    for (int i = 0; i < 5; i++) {
        vec4 P = uPortals[i];
        float pa = P.w * uPortalAlpha;
        if (pa <= 0.001) continue;
        vec2 d = (uv - P.xy) * vec2(uAspect, 1.0);
        float dist = length(d);
        vec3 base = uPortalCol[i].rgb;
        if (dist < P.z) {
            // Self-rotating planet: latitude bands drift with longitude so each world visibly turns.
            vec2 n2 = d / P.z;
            float nz = sqrt(max(1.0 - dot(n2, n2), 0.0));
            float seed = uPortalCol[i].w;
            float tilt = 0.25 + seed * 0.3;
            vec2 r = vec2(n2.x * cos(tilt) - n2.y * sin(tilt), n2.x * sin(tilt) + n2.y * cos(tilt));
            float lon = atan(r.x, nz) + uTime * (0.10 + 0.05 * seed) + seed * 6.2831;
            float lat = asin(clamp(r.y, -1.0, 1.0));
            float turb = sin(lon * 3.0 + lat * 5.0) * 0.5 + sin(lon * 7.0 - lat * 3.0 + seed * 9.0) * 0.25;
            float bands = 0.80 + 0.20 * sin(lat * (9.0 + seed * 6.0) + turb * 0.9);
            vec2 toC = normalize((uCenter - P.xy) * vec2(uAspect, 1.0) + 1e-4);
            float diff = max(dot(vec3(n2, nz), normalize(vec3(toC, 0.45))), 0.0);
            float rim = pow(1.0 - nz, 3.0);
            vec3 lit = base * (0.035 + 1.15 * diff * uPal1) * bands + mix(base, uPal1, 0.4) * rim * 0.45 * (0.3 + diff);
            float aa = smoothstep(P.z, P.z * 0.95, dist);
            col = mix(col, lit, pa * aa);
        } else {
            col += base * exp(-(dist - P.z) / (P.z * 0.25)) * 0.12 * pa;
        }
    }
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

void main() {
    vec2 uv = vUv;
    vec2 pc = (uv - uCenter) * vec2(uAspect, 1.0);
    vec3 col = vec3(0.0);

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
        // Far camera (launch intro): bending is negligible out there, so fly straight to r = 40
        // first; the march budget is then spent where the lensing actually happens.
        float c0 = dot(p, p) - 1600.0;
        if (c0 > 0.0) {
            float b0 = dot(p, v);
            float disc = b0 * b0 - c0;
            if (disc < 0.0 || b0 > 0.0) march = false; else p += v * (-b0 - sqrt(disc));
        }
        const float STEP_K = 5.6 / float(RAY_STEPS);
        for (int i = 0; i < RAY_STEPS; i++) {
            if (!march) break;
            float r2 = dot(p, p);
            float r = sqrt(r2);
            if (r < RS) { captured = true; break; }
            float dt = clamp(STEP_K * r * (r < 4.0 ? 0.55 : (r > 9.0 ? 1.7 : 1.0)), 0.012, 3.0);
            vec3 a = -1.5 * h2 * p / (r2 * r2 * r) * uLens;
            vec3 vn = v + a * dt;
            vec3 pn = p + vn * dt;
            if (p.y * pn.y < 0.0) {
                float t = p.y / (p.y - pn.y);
                vec4 dc = diskSample(mix(p, pn, t), normalize(vn));
                acc += (1.0 - alpha) * dc.rgb;
                alpha += (1.0 - alpha) * dc.a;
                if (alpha > 0.97) break;
            }
            p = pn;
            v = vn;
            // Outgoing and beyond the disk: nothing left to hit and the remaining bend is < 1 degree.
            if (r > R_OUT + 2.0 && dot(p, v) > 0.0) break;
        }
        // Budget ran out while still falling inward near the photon sphere: on a small step
        // budget (Low tier, far intro camera) such rays would otherwise show a ragged star patch.
        if (!captured && march && alpha < 0.97 && dot(p, v) < 0.0 && dot(p, p) < 9.0 * RS * RS) captured = true;
        vec3 bg = captured ? vec3(0.0) : starField(normalize(v));
        col = acc + bg * (1.0 - alpha);
        // Photon-ring emphasis when the user's answer arrives (soft, never a flash).
        float ringD = abs(length(pc) - uShadowR * 1.02);
        col += uPal0 * exp(-ringD / (uShadowR * 0.035)) * 0.25 * uRingBoost;
#if ANALYTIC_GLOW
        // No bloom pass on this tier: fold a cheap halo into the main pass.
        // Never inside the shadow: captured rays stay black (the event horizon must read as dark).
        float g = captured ? 0.0 : exp(-max(length(pc) - uShadowR, 0.0) / (uShadowR * 0.6));
        col += uPal1 * g * 0.025 * uDiskEnergy * (1.0 - alpha);
#endif
    }

    if (uTunnel > 0.0) col = mix(col, tunnel(pc), uTunnel);
    col = portals(uv, col);
    col = thoughtShape(pc, col);
    col = mix(col, vec3(dot(col, vec3(0.299, 0.587, 0.114))), uDesat);
    if (uLdr > 0.5) col = tonemapAces(col * uExposure);
    fragColor = vec4(col, 1.0);
}
