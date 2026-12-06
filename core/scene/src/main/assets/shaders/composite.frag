// Final pass at display resolution: approach streaks, bloom, tonemap, grading, vignette, dither.
precision highp float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform float uBloomAmt;
uniform float uExposure;
uniform vec2 uCenter;
uniform float uStreak;
uniform float uDim;
uniform float uChroma;
uniform float uAspect;
uniform float uTime;
uniform float uLdr;
uniform vec4 uTouch;   // x, y (gl uv), age seconds, strength
uniform vec3 uTouchCol;
uniform vec4 uIntro;   // launch cinematic: blackout radius, reveal 0..1, distortion, fade (idle: 0,1,0,1)

void main() {
    vec2 uv = vUv;
    vec3 col;
    vec2 asp = vec2(uAspect, 1.0);
    if (uIntro.z > 0.001) {
        // Space-time pull near the horizon: the view is drawn and twisted toward the centre.
        vec2 d0 = (uv - uCenter) * asp;
        float r0 = length(d0);
        float pull = uIntro.z * exp(-r0 * 2.2);
        float ang = pull * 1.6;
        float c = cos(ang), s = sin(ang);
        d0 = mat2(c, -s, s, c) * d0 * (1.0 + pull * 0.9);
        uv = uCenter + d0 / asp;
    }
    if (uStreak > 0.002) {
        // Radial streak toward the centre sells speed during the approach (camera-motion blur).
        vec2 dir = uv - uCenter;
        vec3 s = vec3(0.0);
        float w = 0.0;
        for (int i = 0; i < STREAK_SAMPLES; i++) {
            float t = float(i) / float(STREAK_SAMPLES - 1);
            float wi = 1.0 - 0.55 * t;
            s += texture(uScene, uCenter + dir * (1.0 - t * 0.14 * uStreak)).rgb * wi;
            w += wi;
        }
        col = s / w;
    } else if (uChroma > 0.0) {
        vec2 d = (uv - uCenter) * uChroma;
        col = vec3(texture(uScene, uv + d).r, texture(uScene, uv).g, texture(uScene, uv - d).b);
    } else {
        col = texture(uScene, uv).rgb;
    }

    if (uLdr < 0.5) {
        col += texture(uBloom, uv).rgb * uBloomAmt;
        col = tonemapAces(col * uExposure);
    }

    // Touch acknowledgement: one soft expanding ring, fades within ~1.2 s.
    if (uTouch.w > 0.0 && uTouch.z < 1.2) {
        float r = length((uv - uTouch.xy) * vec2(uAspect, 1.0));
        float rad = 0.02 + uTouch.z * 0.11;
        float ring = exp(-pow((r - rad) / 0.008, 2.0)) * (1.0 - uTouch.z / 1.2);
        col += uTouchCol * ring * 0.35 * uTouch.w;
    }

    // Event horizon swallows the view, then the darkness opens (iris) onto the home scene.
    float dc = length((vUv - uCenter) * asp);
    if (uIntro.x > 0.0) col *= smoothstep(uIntro.x * 0.82, uIntro.x, dc);
    if (uIntro.y < 0.999) {
        float rr = uIntro.y * 1.75;
        col *= 1.0 - smoothstep(rr * 0.7, rr, dc);
        col += uTouchCol * exp(-pow((dc - rr * 0.85) / 0.012, 2.0)) * 0.10 * (1.0 - uIntro.y) * step(0.001, uIntro.y);
    }
    col *= uIntro.w;

    vec2 vv = vUv - vec2(0.5, 0.55);
    col *= 1.0 - dot(vv, vv) * 0.5;
    col *= 1.0 - uDim;
    col += (hash12(gl_FragCoord.xy + fract(uTime) * 61.0) - 0.5) / 255.0;
    fragColor = vec4(col, 1.0);
}
