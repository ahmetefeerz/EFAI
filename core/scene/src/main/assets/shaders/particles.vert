#version 300 es
// Disk dust / plasma motes. Fully deterministic from gl_VertexID: no CPU simulation, no buffers.
precision highp float;
uniform mat4 uViewProj;
uniform vec2 uCenterNdc;     // shift that puts the hole at its viewport position
uniform float uTime;
uniform float uDiskTime;
uniform float uFlow;         // 0..1 particles streaming past the camera (approach)
uniform float uEnergy;
uniform float uPointScale;
uniform float uShadowB;      // critical impact parameter 3*sqrt(3)/2 Rs * lens
uniform vec3 uCamPos;
uniform vec3 uCamFwd;
uniform vec3 uPal0;
uniform vec3 uPal1;
uniform vec3 uPal2;
uniform float uHueShift;
uniform float uVortex;       // 0..1 launch intro: motes spiral down into the hole
uniform float uInflow;       // 0..1 share of motes continuously spiralling in (the hole's pull)
out vec3 vCol;
out float vAlpha;

float h(float n) { return fract(sin(n * 12.9898) * 43758.5453); }

void main() {
    float id = float(gl_VertexID) + 1.0;
    float r = mix(3.3, 15.5, pow(h(id * 1.7), 0.85));
    float a0 = h(id * 3.1) * 6.2831853;
    float y = (h(id * 5.3) - 0.5) * 0.28 * (r / 7.0);
    float a = a0 + 2.0 * pow(r, -1.5) * uDiskTime;     // same visual Keplerian rate as the disk
    vec3 p = vec3(cos(a) * r, y, sin(a) * r);
    float fade = 1.0;

    // The pull: some motes lose angular momentum and spiral in. They drift slowly at first and
    // accelerate as they fall (r ~ r0 (1 - s^3)), winding faster and faster (the angle follows the
    // Keplerian rate at the current radius), flattening onto the disk plane, then vanish at the
    // plunge inside the inner edge. Deterministic from the clock: no CPU simulation.
    if (uInflow > 0.0 && h(id * 6.7) < uInflow) {
        float s = fract(h(id * 8.9) + uTime * (0.035 + 0.035 * h(id * 3.7)));
        float r0 = r;
        float rr = mix(r0, 2.4, s * s * s);
        float extra = 3.0 * (pow(rr, -0.5) - pow(r0, -0.5)) * 6.0;
        float ai = a0 + 2.0 * pow(rr, -1.5) * uDiskTime + extra;
        p = vec3(cos(ai) * rr, y * (rr / r0), sin(ai) * rr);
        r = rr;
        fade = smoothstep(0.0, 0.08, s) * (1.0 - smoothstep(2.9, 2.4, rr) * 0.0) * smoothstep(2.4, 3.1, rr);
    }

    // During the approach some motes peel off and stream past the camera.
    float streamer = step(0.45, h(id * 2.3)) * uFlow;
    if (streamer > 0.0) {
        float s = fract(h(id * 9.7) + uTime * (0.35 + 0.4 * h(id * 6.1)));
        vec3 side = p - dot(p, uCamFwd) * uCamFwd;
        vec3 q = uCamPos + uCamFwd * mix(14.0, 0.6, s) + side * 0.25;
        p = mix(p, q, streamer);
    }

    // Launch intro: matter is pulled in along tightening spirals; deeper motes fall faster (parallax).
    if (uVortex > 0.0) {
        float s = fract(h(id * 8.3) + uTime * (0.45 + 0.55 * h(id * 1.9)));
        float r0 = 6.0 + 34.0 * h(id * 2.9);
        float rr = mix(r0, 1.1, s * s);
        float av = a0 + (1.0 - rr / r0) * 7.5 + uDiskTime * 0.2;
        vec3 pv = vec3(cos(av) * rr, (h(id * 5.9) - 0.5) * 0.35 * rr, sin(av) * rr);
        p = mix(p, pv, uVortex);
    }

    vec4 clip = uViewProj * vec4(p, 1.0);
    clip.xy += uCenterNdc * clip.w;

    // Never draw dust on top of the shadow when it is behind the hole. Same criterion as the main
    // pass: the sight line from the camera is captured when its impact parameter about the hole
    // (at the origin) is below the critical b_c. Works wherever the hole sits on screen (look-around).
    vec3 toP = p - uCamPos;
    float tp = length(toP);
    vec3 dir = toP / max(tp, 1e-4);
    float tc = -dot(uCamPos, dir);                 // distance along the sight line to closest approach
    float b = length(cross(uCamPos, dir));
    // Fades across the same dark band the main pass keeps star-free (b_c .. 1.45 b_c).
    float inShadow = tp > tc ? smoothstep(uShadowB * 1.05, uShadowB * 1.45, b) : 1.0;

    gl_Position = clip;
    gl_PointSize = clamp(uPointScale * (0.5 + 1.8 * h(id * 7.7)) / max(clip.w, 0.4), 1.0, 14.0);
    float t = smoothstep(3.3, 14.0, r);
    vCol = mix(mix(uPal0, uPal1, smoothstep(0.0, 0.5, t)), uPal2, smoothstep(0.5, 1.0, t));
    vAlpha = fade * (0.2 + 0.8 * h(id * 4.4)) * uEnergy * inShadow * smoothstep(0.25, 1.5, clip.w) * (0.35 + 0.65 * (1.0 - t));
}
