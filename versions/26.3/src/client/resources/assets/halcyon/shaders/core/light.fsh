#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// One file for every glowing thing; a define picks the shape.
// Output is premultiplied: COVER decides how much of the background is hidden,
// so effects stay visible against a bright sky instead of washing out.

layout(location = 0) in vec2 uv;
layout(location = 1) in vec4 tint;

layout(location = 0) out vec4 fragColor;

#define TAU 6.2831853

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

float fbm(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = mat2(1.6, 1.2, -1.2, 1.6) * p;
        a *= 0.5;
    }
    return v;
}

vec2 turn(vec2 p, float a) {
    float s = sin(a), c = cos(a);
    return vec2(c * p.x - s * p.y, s * p.x + c * p.y);
}

// Thin glowing stroke around a distance of zero.
float stroke(float d, float width) {
    float aa = fwidth(d);
    float line = 1.0 - smoothstep(width, width + aa * 1.5, abs(d));
    return line + 0.35 * exp(-abs(d) * 26.0);
}

float polygon(vec2 p, float sides, float inner) {
    float a = atan(p.y, p.x), seg = TAU / sides;
    return cos(floor(0.5 + a / seg) * seg - a) * length(p) - inner;
}

void main() {
    float time = GameTime * 1200.0;
    vec3 rgb = tint.rgb;
    float a = 0.0, white = 0.0, cover = 0.5;

#ifdef ORB
    float d = length(uv);
    float core = exp(-d * d * 26.0);
    a = core + pow(max(0.0, 1.0 - d), 2.6) * 0.6;
    white = core * 0.9;
#endif

#ifdef FLARE
    float d = length(uv);
    float fall = max(0.0, 1.0 - d);
    float rays = exp(-abs(uv.x) * 38.0) + exp(-abs(uv.y) * 38.0);
    vec2 q = turn(uv, 0.785);
    rays += 0.45 * (exp(-abs(q.x) * 46.0) + exp(-abs(q.y) * 46.0));
    float core = exp(-d * d * 40.0);
    a = core + rays * fall * fall * 0.8 + pow(fall, 3.0) * 0.45;
    white = clamp(core + rays * fall * 0.45, 0.0, 1.0);
#endif

#ifdef RIBBON
    float v = abs(uv.y);
    float flow = fbm(vec2(uv.x * 2.4 - time * 2.2, uv.y * 1.4 + 7.0));
    float core = exp(-v * v * 70.0);
    a = core + pow(max(0.0, 1.0 - v), 2.4) * (0.2 + 0.75 * flow);
    white = core * 0.75;
#endif

#ifdef SIGIL
    float r = length(uv), ang = atan(uv.y, uv.x);
    if (r > 1.0) discard;
    float s = stroke(r - 0.955, 0.006) + stroke(r - 0.79, 0.004) * 0.8 + stroke(r - 0.40, 0.005);

    // Band of runes: every cell lights up a few strokes of a small grid.
    float cells = 26.0, spin = ang / TAU + time * 0.018;
    vec2 cell = vec2(fract(spin * cells), (r - 0.81) / 0.125);
    float id = mod(floor(spin * cells), cells);
    if (cell.y > 0.0 && cell.y < 1.0) {
        vec2 g = (cell - 0.5) * vec2(1.5, 1.25) + 0.5;
        if (g.x > 0.0 && g.x < 1.0 && g.y > 0.0 && g.y < 1.0) {
            vec2 k = g * vec2(2.0, 3.0), e = abs(fract(k + 0.5) - 0.5), n = floor(k + 0.5);
            float up = step(0.42, hash(vec2(id * 7.1 + n.x, floor(k.y) * 3.7)));
            float side = step(0.55, hash(vec2(id * 5.3 + floor(k.x) + 40.0, n.y * 9.1)));
            s += (smoothstep(0.17, 0.06, e.x) * up + smoothstep(0.17, 0.06, e.y) * side) * (0.65 + 0.35 * sin(time * 2.0 + id));
        }
    }

    // Two triangles turning against each other, and a slow hexagon.
    vec2 p1 = turn(uv, time * 0.35), p2 = turn(uv, -time * 0.35 + 3.14159);
    float inside = 1.0 - smoothstep(0.785, 0.80, r);
    s += (stroke(polygon(p1, 3.0, 0.395), 0.005) + stroke(polygon(p2, 3.0, 0.395), 0.005)) * inside;
    s += stroke(polygon(turn(uv, time * 0.2), 6.0, 0.30), 0.003) * 0.7;

    float dots = length(vec2(fract(ang / TAU * 12.0 - time * 0.05) - 0.5, (r - 0.72) * 6.0));
    s += smoothstep(0.17, 0.08, dots) * 0.8;
    float haze = fbm(uv * 3.0 + vec2(time * 0.25, -time * 0.18));
    float sweep = pow(0.5 + 0.5 * cos(ang - time * 1.6), 10.0) * smoothstep(0.35, 0.95, r);
    a = s * (0.75 + 0.6 * sweep) + haze * haze * 0.55 * (1.0 - r * 0.5) + sweep * 0.18 + exp(-r * r * 22.0) * 0.5;
    a *= smoothstep(1.0, 0.975, r);
    white = clamp(s * 0.28 + sweep * s * 0.4, 0.0, 0.8);
    cover = 0.55;
#endif

#ifdef SHOCK
    // The ring sits at radius 1; the quad reaches to 1.4.
    float r = length(uv);
    if (r >= 1.4) discard;
    vec2 round = r > 0.0 ? uv / r : vec2(1.0, 0.0);
    float rough = fbm(round * 3.2 + time * 0.8) - 0.5;
    float rr = r + rough * 0.16;
    float front = exp(-pow((rr - 1.0) * 20.0, 2.0));
    float wake = smoothstep(0.1, 1.0, rr) * (1.0 - smoothstep(0.98, 1.05, rr));
    if (wake > 0.0) wake *= 0.12 + fbm(vec2(fbm(round * 9.0) * 14.0, r * 2.4 - time * 1.5)) * 0.75;
    a = front * 1.1 + exp(-abs(rr - 1.0) * 9.0) * 0.45 + wake * 0.65;
    white = front * 0.7;
    a *= 1.0 - smoothstep(1.25, 1.4, r);
#endif

#ifdef VEIL
    // uv.x is the angle, uv.y runs from the bright edge (0) to the faded end (1).
    vec2 round = vec2(cos(uv.x), sin(uv.x)) * 2.1;
    float y = uv.y;
    float n = fbm(round + vec2(0.0, y * 1.8 - time * 1.1)) * 0.65 + fbm(round * 2.3 - vec2(y * 2.5 - time * 1.7, 0.0)) * 0.5;
    float flame = smoothstep(y * 0.75, y * 0.75 + 0.35, n);
    a = flame * pow(max(0.0, 1.0 - y), 1.4) * 0.7 + exp(-y * 26.0) * 0.9;
    white = exp(-y * 34.0) * 0.6;
    cover = 0.4;
#endif

#ifdef FACET
    a = 1.0;
    cover = 0.85;
#endif

#ifdef SOLID
    a = 1.0;
    cover = 1.0;
#endif

#ifdef FLAME
    // One tongue of fire. The whole part of uv.x is its own seed, so no two burn alike.
    float seed = floor(uv.x / 4.0 + 0.5), x = uv.x - seed * 4.0, y = uv.y;
    vec2 drift = vec2(seed * 7.3, -time * 1.9);
    float bend = fbm(vec2(x * 1.1, y * 1.7) + drift) - 0.47;
    x += bend * y * 1.7;
    float body = 0.62 * pow(1.0 - y, 0.75) * smoothstep(-0.02, 0.14, y);
    // Even the strongest flicker does not reach this far out.
    if ((body - abs(x)) / 0.62 + 0.39 * (0.5 + y * 1.4) <= 0.0) discard;
    float tear = fbm(vec2(x * 2.6, y * 2.3) + drift * 1.45);
    float heat = (body - abs(x)) / 0.62 + (tear - 0.55) * (0.5 + y * 1.4);
    float fire = smoothstep(0.0, 0.42, heat);
    a = fire * (1.15 - y * 0.35);
    // White hot at the root, the colour in the middle, dark red at the torn tips.
    white = smoothstep(0.42, 1.0, heat) * (1.0 - y) * 0.55;
    rgb = mix(rgb * vec3(0.75, 0.32, 0.22), rgb, smoothstep(0.05, 0.40, heat));
    cover = 0.85;
#endif

#ifdef GUIDE
    // Planned block: a hairline all round, strong corners, a light that runs along the rim and a slow scan upwards.
    vec2 px = max(fwidth(uv), vec2(1e-5)), side = min(uv, 1.0 - uv), e = side / px;
    float near = min(side.x, side.y), thin = 1.0 - smoothstep(0.7, 1.9, min(e.x, e.y));
    float corner = 1.0 - smoothstep(0.20, 0.26, max(side.x, side.y));
    float thick = (1.0 - smoothstep(0.022, 0.034, near)) * corner;
    float ang = atan(uv.y - 0.5, uv.x - 0.5) / TAU;
    float run = pow(0.5 + 0.5 * cos((ang - time * 0.32) * TAU), 12.0);
    float rim = exp(-near * 10.0), up = fract(uv.y * 0.8 - time * 0.38);
    a = thin * (0.45 + 0.8 * run) + thick * 1.1 + rim * (0.12 + 0.40 * run) + pow(up, 9.0) * 0.16 * (1.0 - uv.y * 0.6) + 0.03;
    white = thick * 0.40 + thin * run * 0.6;
    cover = 0.40;
#endif

#ifdef RETICLE
    // Four round corners that lock on. A thin dark rim keeps them readable on any background.
    vec2 p = abs(uv), q = p - 0.78 + 0.24;
    float d = abs(length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 0.24), aa = fwidth(uv.x) + fwidth(uv.y);
    float cut = smoothstep(0.40 - aa, 0.40 + aa, min(p.x, p.y) + max(0.0, max(p.x, p.y) - 0.78) * 0.0);
    float body = (1.0 - smoothstep(0.045 - aa, 0.045 + aa, d)) * cut;
    float rim = (1.0 - smoothstep(0.085 - aa, 0.085 + aa, d)) * smoothstep(0.36 - aa, 0.36 + aa, min(p.x, p.y));
    float alpha = max(body, rim * 0.55) * tint.a;
    if (alpha < 0.004) discard;
    fragColor = vec4(rgb * body * tint.a, alpha);
    return;
#endif

#ifdef BOX
    cover = 0.8;
    // A face of an ESP box: lines stay the same width at any distance.
    vec2 px = max(fwidth(uv), vec2(1e-5)), rim = min(uv, 1.0 - uv) / px;
    float e = min(rim.x, rim.y);
    float line = 1.0 - smoothstep(0.9, 2.1, e);
    float inner = exp(-min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y)) * 9.0);
#ifdef EDGE
    a = line;
#elif defined(HOLO)
    float sweep = pow(0.5 + 0.5 * sin(uv.y * 6.0 - time * 2.4), 12.0);
    float rows = smoothstep(0.30, 0.5, abs(fract(uv.y * 14.0 + time * 0.4) - 0.5));
    a = line + inner * 0.18 + rows * 0.13 + sweep * 0.28 + 0.04;
#else
    a = line + inner * 0.22 + 0.10;

#endif
#endif

    a *= tint.a;
    if (a < 0.002) discard;
    rgb = mix(rgb, vec3(1.0), clamp(white, 0.0, 1.0));
    float k = min(a, 1.6);
    fragColor = vec4(rgb * k, min(1.0, k * cover));
}
