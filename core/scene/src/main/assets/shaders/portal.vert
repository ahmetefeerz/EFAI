// Home-scene bodies (section planets, moon, gas giant) and conversations falling into the hole,
// one instance each: a quad covering only that body and its glow, never the whole screen.
uniform vec4 uPortals[12];  // x, y (gl uv), radius (viewport-height units), alpha
uniform vec4 uLight[12];    // body: light direction (view space), 0 | infall: path dir xy, stretch, 1
uniform float uAspect;
uniform int uFirst;          // instance offset (far and near groups are separate draws)
out vec2 vD;                // offset from the centre, in body radii
flat out int vI;
const float EXTENT = 3.6;   // glow falls below 1e-4 by then
void main() {
    int id = gl_InstanceID + uFirst;
    vec4 P = uPortals[id];
    vec4 L = uLight[id];
    float ext = EXTENT * (L.w > 0.5 ? max(L.z * 1.4, 1.6) : 1.0);
    vec2 c = vec2(float(gl_VertexID & 1), float((gl_VertexID >> 1) & 1)) * 2.0 - 1.0;
    vD = c * ext;
    vec2 uv = P.xy + vD * P.z / vec2(uAspect, 1.0);
    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
    vI = id;
}
