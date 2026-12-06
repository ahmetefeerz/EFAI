// Dual-filter (Kawase) upsample: 8-tap tent; blended additively onto the next-larger level.
precision mediump float;
in vec2 vUv;
out vec4 fragColor;
uniform sampler2D uSrc;
uniform vec2 uTexel;

void main() {
    vec2 o = uTexel;
    vec3 s = texture(uSrc, vUv + vec2(-2.0 * o.x, 0.0)).rgb;
    s += texture(uSrc, vUv + vec2(2.0 * o.x, 0.0)).rgb;
    s += texture(uSrc, vUv + vec2(0.0, -2.0 * o.y)).rgb;
    s += texture(uSrc, vUv + vec2(0.0, 2.0 * o.y)).rgb;
    s += texture(uSrc, vUv + vec2(-o.x, -o.y)).rgb * 2.0;
    s += texture(uSrc, vUv + vec2(o.x, -o.y)).rgb * 2.0;
    s += texture(uSrc, vUv + vec2(-o.x, o.y)).rgb * 2.0;
    s += texture(uSrc, vUv + vec2(o.x, o.y)).rgb * 2.0;
    fragColor = vec4(s / 12.0, 1.0);
}
