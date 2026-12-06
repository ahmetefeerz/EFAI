// Shading of one home-scene body, lit by the black hole's disk from its true 3D direction (bodies
// beyond the hole show their full lit face, bodies between the camera and the hole a backlit
// crescent with an atmospheric rim), or of a conversation being pulled into the hole.
// Output is premultiplied (blend ONE, ONE_MINUS_SRC_ALPHA).
in vec2 vD;
flat in int vI;
out vec4 fragColor;

uniform vec4 uPortals[12];
uniform vec4 uPortalCol[12];  // rgb, seed
uniform vec4 uLight[12];
uniform float uTime;
uniform vec3 uPal1;
uniform float uLdr;
uniform float uExposure;

vec3 finish(vec3 c) { return uLdr > 0.5 ? tonemapAces(c * uExposure) : c; }

void main() {
    vec4 P = uPortals[vI];
    vec4 L = uLight[vI];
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

    float dist = length(vD);
    vec3 rgb;
    float k;
    float bodyLight = 1.15;
    if (dist < 1.0) {
        vec2 n2 = vD;
        float nz = sqrt(max(1.0 - dot(n2, n2), 0.0));
        vec3 n = vec3(n2, -nz);                       // view space, +z away from the camera
        float seed = uPortalCol[vI].w;
        // Self-rotating world: latitude bands drift with longitude so each one visibly turns.
        float tilt = 0.25 + fract(seed * 0.37) * 0.3;
        vec2 r = vec2(n2.x * cos(tilt) - n2.y * sin(tilt), n2.x * sin(tilt) + n2.y * cos(tilt));
        float lon = atan(r.x, nz) + uTime * (0.10 + 0.05 * fract(seed)) + seed * 6.2831;
        float lat = asin(clamp(r.y, -1.0, 1.0));
        float turb = sin(lon * 3.0 + lat * 5.0) * 0.5 + sin(lon * 7.0 - lat * 3.0 + seed * 9.0) * 0.25;
        float bands = 0.80 + 0.20 * sin(lat * (9.0 + fract(seed * 0.71) * 6.0) + turb * 0.9);
        float ndl = dot(n, L.xyz);
        // The disk is a large area light, not a point: wrapped diffuse keeps the night side readable.
        float diff = pow(max((ndl + 0.45) / 1.45, 0.0), 1.6);
        float rim = pow(1.0 - nz, 2.6);
        // Backlit atmosphere: forward scattering is strongest when the light is behind the body.
        float back = max(L.z, 0.0);
        vec3 atmo = mix(base, uPal1, 0.5) * rim * (0.25 + 1.1 * back) * 0.6;
        // A distant, cool star on the observer's side keeps the near worlds' faces readable.
        float key2 = max(dot(n, normalize(vec3(-0.45, 0.55, -0.7))), 0.0);
        vec3 lit = base * (0.03 + bodyLight * diff * uPal1 + key2 * vec3(0.42, 0.48, 0.6)) * bands + atmo;
        k = pa * smoothstep(1.0, 0.95, dist);
        rgb = lit * k;
    } else {
        k = 0.0;
        float back = max(L.z, 0.0);
        rgb = mix(base, uPal1, 0.4) * exp(-(dist - 1.0) / 0.22) * (0.08 + 0.18 * back) * pa;
    }
    fragColor = vec4(finish(rgb), k);
}
