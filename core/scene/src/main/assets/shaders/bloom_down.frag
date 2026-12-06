// Dual-filter (Kawase) downsample. The first pass applies a soft-knee bright threshold.
precision mediump float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uSrc;
uniform vec2 uTexel;      // 1 / source size
uniform float uThreshold; // > 0 only on the first pass

vec3 bright(vec3 c) {
    if (uThreshold <= 0.0) return c;
    float l = max(c.r, max(c.g, c.b));
    float knee = uThreshold * 0.5;
    float soft = clamp(l - uThreshold + knee, 0.0, 2.0 * knee);
    soft = soft * soft / (4.0 * knee + 1e-4);
    float w = max(soft, l - uThreshold) / max(l, 1e-4);
    return c * w;
}

void main() {
    vec2 o = uTexel;
    vec3 s = bright(texture(uSrc, vUv).rgb) * 4.0;
    s += bright(texture(uSrc, vUv + vec2(-o.x, -o.y)).rgb);
    s += bright(texture(uSrc, vUv + vec2(o.x, -o.y)).rgb);
    s += bright(texture(uSrc, vUv + vec2(-o.x, o.y)).rgb);
    s += bright(texture(uSrc, vUv + vec2(o.x, o.y)).rgb);
    fragColor = vec4(s / 8.0, 1.0);
}
