#version 300 es
// Screen-space quad around the avatar; the fragment shader ray-marches an SDF inside it.
uniform vec4 uRect; // x0, y0, x1, y1 in NDC
out vec2 vLocal;
void main() {
    vec2 c = vec2(float((gl_VertexID & 1)), float((gl_VertexID >> 1) & 1));
    vLocal = c * 2.0 - 1.0;
    gl_Position = vec4(mix(uRect.xy, uRect.zw, c), 0.0, 1.0);
}
