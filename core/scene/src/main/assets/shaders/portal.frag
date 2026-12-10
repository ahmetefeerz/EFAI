// Shading of one home-scene body, lit by the black hole's disk from its true 3D direction (bodies
// beyond the hole show their full lit face, bodies between the camera and the hole a backlit
// crescent with an atmospheric rim), or of a conversation being pulled into the hole.
// Conversation planets add the user's look: surface, atmosphere, self-illumination and rings.
// Output is premultiplied (blend ONE, ONE_MINUS_SRC_ALPHA).
in vec2 vD;
flat in int vI;
out vec4 fragColor;

uniform vec4 uPortals[24];
uniform vec4 uPortalCol[24];  // rgb, seed
uniform vec4 uLight[24];
uniform vec4 uPortalLook[24]; // surface (-1 = section body: the original banded look), atmosphere, glow, rings
uniform float uTime;
uniform vec3 uPal1;
uniform float uLdr;
uniform float uExposure;

vec3 finish(vec3 c) { return uLdr > 0.5 ? tonemapAces(c * uExposure) : c; }

float fbm3(vec3 p) { return 0.58 * vnoise3(p) + 0.29 * vnoise3(p * 2.03 + 1.7) + 0.13 * vnoise3(p * 4.11 + 3.1); }

void main() {
    vec4 P = uPortals[vI];
    vec4 L = uLight[vI];
    vec4 look = uPortalLook[vI];
    float pa = P.w;
    if (pa <= 0.001) discard;
    vec3 base = uPortalCol[vI].rgb;

    if (L.w > 0.5) {
        // Infall: a hot knot stretched along its path (spaghettification), trailing a stream.
        vec2 dir = L.xy;
        float st = L.z;
        vec2 q = vec2(dot(vD, dir), dot(vD, vec2(-dir.y, dir.x)));
        float e = length(vec2(q.x / st, q.y * (1.0 + 0.25 * st)));
        float core = exp(-e * e * 1.4);
        float tail = q.x < 0.0 ? exp(-abs(q.y) * (2.5 + 0.6 * st)) * exp(q.x / (st * 1.2)) : 0.0;
        vec3 hot = mix(base, vec3(1.0, 0.9, 0.75), 0.35 * core);
        vec3 rgb = hot * (core * 1.8 + tail * 0.55) * pa;
        fragColor = vec4(finish(rgb), core * 0.6 * pa);
        return;
    }

    bool custom = look.x > -0.5;
    float atmoScale = custom ? 0.2 + 1.6 * look.y : 1.0;
    float glow = custom ? look.z : 0.0;
    float seed = uPortalCol[vI].w;
    float dist = length(vD);
    vec3 rgb;
    float k;
    float bodyLight = 1.15;
    if (dist < 1.0) {
        vec2 n2 = vD;
        float nz = sqrt(max(1.0 - dot(n2, n2), 0.0));
        vec3 n = vec3(n2, -nz);                       // view space, +z away from the camera
        // Self-rotating world: latitude bands drift with longitude so each one visibly turns.
        float tilt = 0.25 + fract(seed * 0.37) * 0.3;
        vec2 r = vec2(n2.x * cos(tilt) - n2.y * sin(tilt), n2.x * sin(tilt) + n2.y * cos(tilt));
        float lon = atan(r.x, nz) + uTime * (0.10 + 0.05 * fract(seed)) + seed * 6.2831;
        float lat = asin(clamp(r.y, -1.0, 1.0));
        float turb = sin(lon * 3.0 + lat * 5.0) * 0.5 + sin(lon * 7.0 - lat * 3.0 + seed * 9.0) * 0.25;
        float bands = 0.80 + 0.20 * sin(lat * (9.0 + fract(seed * 0.71) * 6.0) + turb * 0.9);
        vec3 albedo = base * bands;
        vec3 emis = vec3(0.0);
        if (custom) {
            // A point on the turning sphere, so features rotate with the world rather than slide.
            vec3 sp = vec3(cos(lat) * sin(lon), sin(lat), cos(lat) * cos(lon)) * 2.4 + vec3(seed * 1.3, seed * 0.7, 0.0);
            float nn = fbm3(sp * 1.6);
            int s = int(look.x + 0.5);
            if (s == 1) {        // rocky: mottled, with darker basins
                float basin = smoothstep(0.55, 0.72, vnoise3(sp * 4.0));
                albedo = base * (0.6 + 0.55 * nn) * (1.0 - 0.35 * basin);
            } else if (s == 2) { // ice: bright, low contrast
                albedo = mix(base, vec3(0.88, 0.94, 1.0), 0.62) * (0.86 + 0.2 * nn);
            } else if (s == 3) { // ocean: deep water and continents in the planet's colour
                float land = smoothstep(0.47, 0.55, nn);
                albedo = mix(vec3(0.04, 0.10, 0.26) + base * 0.12, base * 0.95, land);
            } else if (s == 4) { // lava: dark crust, glowing cracks
                float crack = smoothstep(0.07, 0.0, abs(nn - 0.5));
                albedo = base * 0.16;
                emis = mix(vec3(1.0, 0.42, 0.08), base, 0.25) * crack * 1.3;
            }
            emis += base * glow * 0.85;
        }
        float ndl = dot(n, L.xyz);
        // The disk is a large area light, not a point: wrapped diffuse keeps the night side readable.
        float diff = pow(max((ndl + 0.45) / 1.45, 0.0), 1.6);
        float rim = pow(1.0 - nz, 2.6);
        // Backlit atmosphere: forward scattering is strongest when the light is behind the body.
        float back = max(L.z, 0.0);
        vec3 atmo = mix(base, uPal1, 0.5) * rim * (0.25 + 1.1 * back) * 0.6 * atmoScale;
        // A distant, cool star on the observer's side keeps the near worlds' faces readable.
        float key2 = max(dot(n, normalize(vec3(-0.45, 0.55, -0.7))), 0.0);
        vec3 lit = albedo * (0.03 + bodyLight * diff * uPal1 + key2 * vec3(0.42, 0.48, 0.6)) + atmo + emis;
        k = pa * smoothstep(1.0, 0.95, dist);
        rgb = lit * k;
    } else {
        k = 0.0;
        float back = max(L.z, 0.0);
        float halo = exp(-(dist - 1.0) / 0.22);
        rgb = (mix(base, uPal1, 0.4) * halo * (0.08 + 0.18 * back) * atmoScale
            + base * glow * exp(-(dist - 1.0) / 0.4) * 0.35) * pa;
    }

    if (custom && look.w > 0.5) {
        // Rings: a thin tilted annulus seen from a little above. Its far half passes behind the
        // planet, its near half in front of it.
        float ra = 0.35 + fract(seed * 0.53) * 0.4;
        vec2 q = vec2(vD.x * cos(ra) + vD.y * sin(ra), -vD.x * sin(ra) + vD.y * cos(ra));
        float rr = length(vec2(q.x, q.y / 0.3));
        float band = smoothstep(1.3, 1.42, rr) * smoothstep(2.25, 2.08, rr) * (0.62 + 0.38 * sin(rr * 26.0 + seed * 5.0));
        bool far = q.y > 0.0;
        if (dist < 1.0 && far) band = 0.0;
        float ringA = band * 0.7 * pa;
        vec3 ringCol = mix(base, vec3(0.95, 0.9, 0.8), 0.55) * (0.12 + 0.8 * uPal1 * (0.4 + 0.6 * max(L.z, 0.0)) + glow * 0.4);
        rgb = ringCol * ringA + rgb * (1.0 - ringA);
        k = ringA + k * (1.0 - ringA);
    }
    fragColor = vec4(finish(rgb), k);
}
