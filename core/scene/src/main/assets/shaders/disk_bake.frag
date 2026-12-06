// One-off bake of the accretion-disk turbulence into a tiling, mipmapped RG texture.
//
// The disk is shaded in orbit-aligned coordinates q = (7.5 * log r, 22 * turns). Both turbulence
// layers are functions of q alone, so they can be precomputed once; the march then does a single
// hardware-filtered lookup per disk crossing instead of ~30 hash evaluations, and the mip chain
// band-limits the filaments (no moire). Domain: q.x in [Q_X0, Q_X0 + Q_XW], q.y in [0, 22) (tiles).
precision highp float;

in vec2 vUv;
out vec4 fragColor;

const float Q_X0 = 7.0;
const float Q_XW = 13.0;

float fbmBake(vec2 x, float P) {
    float s = 0.0;
    float a = 0.5;
    for (int i = 0; i < BAKE_OCTAVES; i++) {
        s += a * vnoiseTiled(x, P);
        x = vec2(x.x * 2.03 + 1.7, x.y * 2.0);
        P *= 2.0;
        a *= 0.5;
    }
    // Normalise so every octave count has the same mean/range as the 3-octave original.
    return s / (1.0 - exp2(-float(BAKE_OCTAVES))) * 0.875;
}

void main() {
    vec2 q = vec2(Q_X0 + vUv.x * Q_XW, vUv.y * 22.0);
    float n1 = fbmBake(q, 22.0);
    float n2 = fbmBake(q * vec2(1.5, 2.0) + vec2(5.1, 0.0), 44.0);
    fragColor = vec4(n1, n2, 0.0, 1.0);
}
