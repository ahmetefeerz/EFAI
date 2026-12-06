#version 300 es
precision mediump float;
in vec3 vCol;
in float vAlpha;
out vec4 fragColor;
uniform float uIntensity;
void main() {
    vec2 d = gl_PointCoord - 0.5;
    float f = exp(-dot(d, d) * 14.0);
    fragColor = vec4(vCol * f * vAlpha * uIntensity, 0.0);
}
