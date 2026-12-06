// EfAi avatar: four original procedural families rendered as signed distance fields.
// 0 ORB (polished sphere with a luminous seam), 1 PRISM (faceted crystal), 2 GYRO (glass core in
// precision rings), 3 LOTUS (abstract petals around a core). No faces: state is expressed with light. Lit by the black hole's disk colour so it belongs to the scene.
precision highp float;
in vec2 vLocal;
out vec4 fragColor;

uniform float uTime;
uniform int uFamily;
uniform vec3 uBase;        // albedo (linear)
uniform int uMaterial;     // 0 matte, 1 glossy, 2 metal, 3 glow
uniform int uExpression;   // light tone: 0 vivid, 1 focused, 2 calm, 3 dim
uniform int uAccessory;    // 0 none, 1 halo, 2 moons, 3 visor
uniform int uMotion;       // 0 float, 1 bounce, 2 orbit
uniform int uMood;         // AvatarMood ordinal
uniform float uMoodTime;   // seconds since mood change
uniform vec3 uKeyCol;      // disk light colour
uniform vec3 uRimCol;
uniform vec2 uKeyDir;      // screen direction from avatar toward the hole
uniform float uLdr;
uniform float uExposure;
uniform float uAlpha;

const int MOOD_CALM = 0;
const int MOOD_NOTICE = 1;
const int MOOD_LISTENING = 2;
const int MOOD_THINKING = 3;
const int MOOD_ANSWERING = 4;
const int MOOD_DELIGHT = 5;
const int MOOD_ERROR = 6;
const int MOOD_OFFLINE = 7;
const int MOOD_PLAYING = 8;

float sdSphere(vec3 p, float r) { return length(p) - r; }
float sdEllipsoid(vec3 p, vec3 r) {
    float k0 = length(p / r);
    float k1 = length(p / (r * r));
    return k0 * (k0 - 1.0) / k1;
}
float sdRoundBox(vec3 p, vec3 b, float r) {
    vec3 q = abs(p) - b + r;
    return length(max(q, 0.0)) + min(max(q.x, max(q.y, q.z)), 0.0) - r;
}
float sdCapsule(vec3 p, vec3 a, vec3 b, float r) {
    vec3 pa = p - a, ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    return length(pa - ba * h) - r;
}
float sdTorus(vec3 p, vec2 t) { vec2 q = vec2(length(p.xz) - t.x, p.y); return length(q) - t.y; }
float sdOcta(vec3 p, float s) { p = abs(p); return (p.x + p.y + p.z - s) * 0.57735027; }
float smin(float a, float b, float k) { float h = clamp(0.5 + 0.5 * (b - a) / k, 0.0, 1.0); return mix(b, a, h) - k * h * (1.0 - h); }
mat2 rot(float a) { float c = cos(a), s = sin(a); return mat2(c, -s, s, c); }

float moodSpeed() {
    if (uMood == MOOD_THINKING) return 1.6;
    if (uMood == MOOD_ANSWERING) return 1.35;
    if (uMood == MOOD_PLAYING || uMood == MOOD_DELIGHT) return 1.5;
    if (uMood == MOOD_OFFLINE) return 0.5;
    return 1.0;
}

// Body transform from the chosen motion style. Motion is deliberately restrained: a slow drift,
// a gentle "breath" (scale pulse) or a slow turntable orbit. No hopping or squash.
vec3 animate(vec3 p, out float squash) {
    float t = uTime * moodSpeed();
    squash = 1.0;
    if (uMotion == 0) {
        p.y -= sin(t * 0.9) * 0.04;
        p.xz *= rot(sin(t * 0.35) * 0.3);
    } else if (uMotion == 1) {
        squash = 1.0 + sin(t * 1.4) * 0.025;
        p.xz *= rot(t * 0.15);
    } else {
        p.xz *= rot(t * 0.45);
        p.yz *= rot(0.18);
    }
    if (uMood == MOOD_NOTICE) p.xy *= rot(sin(uMoodTime * 5.0) * 0.06 * exp(-uMoodTime * 2.0));
    return p;
}

// Returns distance; id: 0 body, 1 emissive seam/core, 2 accessory, 3 dark glass
vec2 body(vec3 p) {
    float squash;
    p = animate(p, squash);
    p /= squash;
    float d;
    float id = 0.0;
    if (uFamily == 0) {
        // ORB: polished sphere split by a luminous equatorial seam, with a fine tilted ring.
        d = sdSphere(p, 0.52);
        float seam = max(abs(p.y) - 0.012, sdSphere(p, 0.525));
        if (seam < d + 0.004) { d = min(d, seam); id = 1.0; }
        vec3 r = p; r.xy *= rot(0.32);
        float ring = sdTorus(r, vec2(0.78, 0.012));
        if (ring < d) { d = ring; id = 2.0; }
    } else if (uFamily == 1) {
        // PRISM: elongated faceted crystal with a glowing inner core visible at the girdle.
        vec3 q = p;
        q.xz *= rot(0.785398);
        d = sdOcta(q * vec3(1.15, 0.72, 1.15), 0.62) - 0.01;
        float girdle = max(abs(p.y) - 0.01, d - 0.006);
        if (girdle < d + 0.004) { id = 1.0; }
        float shard = sdOcta((p - vec3(0.0, 1.08, 0.0)) * 4.0, 0.5) / 4.0;
        if (shard < d) { d = shard; id = 1.0; }
    } else if (uFamily == 2) {
        // GYRO: a dark glass core held by two precision rings on different axes.
        d = sdSphere(p, 0.26);
        id = 3.0;
        float t = uTime * 0.6 * moodSpeed();
        vec3 a = p; a.yz *= rot(1.5708); a.xz *= rot(t);
        vec3 b = p; b.xy *= rot(1.5708 + 0.5); b.xz *= rot(-t * 0.8);
        float r1 = sdTorus(a, vec2(0.56, 0.03));
        float r2 = sdTorus(b, vec2(0.7, 0.022));
        float rings = min(r1, r2);
        if (rings < d) { d = rings; id = 0.0; }
        float pin = min(sdSphere(p - vec3(0.0, 0.7, 0.0), 0.035), sdSphere(p + vec3(0.0, 0.7, 0.0), 0.035));
        if (pin < d) { d = pin; id = 1.0; }
    } else {
        // LOTUS: five slender petals around a luminous core.
        d = 1e5;
        float sway = sin(uTime * 0.8) * 0.05;
        for (int i = 0; i < 5; i++) {
            vec3 q = p;
            q.xz *= rot(float(i) * 1.2566);
            q.xy *= rot(0.55 + sway);
            q -= vec3(0.0, 0.34, 0.0);
            d = min(d, sdEllipsoid(q, vec3(0.1, 0.36, 0.05)));
        }
        d = smin(d, sdEllipsoid(p + vec3(0.0, 0.08, 0.0), vec3(0.34, 0.1, 0.34)), 0.06);
        float core = sdSphere(p - vec3(0.0, 0.12, 0.0), 0.12);
        if (core < d) { d = core; id = 1.0; }
    }

    // Accessories.
    if (uAccessory == 1) {
        float halo = sdTorus(p - vec3(0.0, 0.92, 0.0), vec2(0.24, 0.012));
        if (halo < d) { d = halo; id = 2.0; }
    } else if (uAccessory == 2) {
        float t = uTime * 0.7;
        vec3 m1 = vec3(cos(t) * 0.9, 0.12, sin(t) * 0.9);
        vec3 m2 = vec3(cos(t + 3.1) * 0.78, -0.08, sin(t + 3.1) * 0.78);
        float moons = min(sdSphere(p - m1, 0.05), sdSphere(p - m2, 0.035));
        if (moons < d) { d = moons; id = 2.0; }
    } else if (uAccessory == 3) {
        vec3 r = p; r.xy *= rot(-0.2);
        float band = sdTorus(r - vec3(0.0, 0.05, 0.0), vec2(0.64, 0.008));
        if (band < d) { d = band; id = 1.0; }
    }
    return vec2(d, id);
}

vec3 normalAt(vec3 p) {
    vec2 e = vec2(0.0015, 0.0);
    return normalize(vec3(
        body(p + e.xyy).x - body(p - e.xyy).x,
        body(p + e.yxy).x - body(p - e.yxy).x,
        body(p + e.yyx).x - body(p - e.yyx).x));
}

// Light pattern ("tone"): brightness and pulse of the emissive seams. No faces: the avatar
// expresses state through light only.
float toneLevel() {
    float base = uExpression == 0 ? 1.25 : (uExpression == 1 ? 1.0 : (uExpression == 2 ? 0.8 : 0.45));
    float speed = uExpression == 0 ? 1.6 : (uExpression == 1 ? 1.0 : (uExpression == 2 ? 0.5 : 0.3));
    if (uMood == MOOD_THINKING || uMood == MOOD_ANSWERING) speed *= 2.5;
    float pulse = 0.85 + 0.15 * sin(uTime * speed * 2.0);
    if (uMood == MOOD_DELIGHT) pulse += 0.6 * exp(-uMoodTime * 1.5);
    if (uMood == MOOD_OFFLINE || uMood == MOOD_ERROR) base *= 0.4;
    return base * pulse;
}

void main() {
    vec3 ro = vec3(0.0, 0.05, 3.4);
    vec3 rd = normalize(vec3(vLocal * 0.42, -1.45));
    float t = 0.0;
    vec2 hit = vec2(1e5, -1.0);
    float minD = 1e5;
    for (int i = 0; i < AVATAR_STEPS; i++) {
        vec3 p = ro + rd * t;
        vec2 h = body(p);
        minD = min(minD, h.x);
        if (h.x < 0.0015) { hit = vec2(t, h.y); break; }
        t += h.x * 0.9;
        if (t > 5.0) break;
    }
    if (hit.y < 0.0) {
        // Soft contact glow so the avatar sits in the light of the disk.
        // Fade to zero before the quad edge, otherwise the glow outlines the quad as a box.
        float edgeFade = smoothstep(1.0, 0.6, max(abs(vLocal.x), abs(vLocal.y)));
        float g = exp(-minD * 12.0) * 0.08 * edgeFade;
        fragColor = vec4(uKeyCol * g * uAlpha, 0.0);
        return;
    }

    vec3 p = ro + rd * hit.x;
    vec3 n = normalAt(p);
    vec3 v = -rd;
    vec3 L = normalize(vec3(uKeyDir, 0.65));
    vec3 R = normalize(vec3(-uKeyDir * 0.8, -0.4));
    float diff = max(dot(n, L), 0.0);
    float wrap = max((dot(n, L) + 0.35) / 1.35, 0.0);
    float rim = pow(1.0 - max(dot(n, v), 0.0), 3.0);

    vec3 albedo = uBase;
    float rough = uMaterial == 0 ? 0.85 : (uMaterial == 1 ? 0.3 : (uMaterial == 2 ? 0.22 : 0.5));
    float metal = uMaterial == 2 ? 1.0 : 0.0;
    vec3 emissive = vec3(0.0);
    if (hit.y == 1.0) { emissive = mix(uKeyCol, uBase, 0.4) * 1.6; albedo = vec3(0.9); }
    if (hit.y == 2.0) { albedo = vec3(0.86, 0.84, 0.8); metal = 1.0; rough = 0.18; emissive = uKeyCol * 0.08; }
    if (hit.y == 3.0) { albedo = vec3(0.04, 0.06, 0.09); rough = 0.08; }

    float shininess = mix(140.0, 6.0, rough);
    vec3 H = normalize(L + v);
    float spec = pow(max(dot(n, H), 0.0), shininess) * mix(0.5, 1.6, 1.0 - rough);
    vec3 specCol = mix(vec3(1.0), albedo, metal) * uKeyCol;
    vec3 col = albedo * (1.0 - metal * 0.85) * (uKeyCol * wrap * 1.1 + vec3(0.05, 0.06, 0.09))
             + specCol * spec
             + uRimCol * rim * 0.55
             + albedo * max(dot(n, R), 0.0) * uRimCol * 0.25;

    if (hit.y == 1.0) emissive *= toneLevel();
    if (hit.y == 3.0) {
        // Dark glass core: a soft inner light and a crisp reflection.
        float squash;
        vec3 q = animate(p, squash);
        float inner = smoothstep(0.26, 0.0, length(q.xy)) * toneLevel();
        col += mix(uKeyCol, uBase, 0.5) * inner * 1.2;
        col += vec3(1.0) * pow(max(dot(reflect(-v, n), L), 0.0), 90.0);
    }
    if (uMaterial == 3) emissive += albedo * 0.45 * (0.85 + 0.15 * sin(uTime * 2.0));
    col += emissive;
    if (uMood == MOOD_OFFLINE || uMood == MOOD_ERROR) col = mix(col, vec3(dot(col, vec3(0.33))), 0.35);

    // Edge anti-aliasing from the closest approach.
    float a = uAlpha;
    if (uLdr > 0.5) col = tonemapAces(col * uExposure);
    fragColor = vec4(col * a, a);
}
