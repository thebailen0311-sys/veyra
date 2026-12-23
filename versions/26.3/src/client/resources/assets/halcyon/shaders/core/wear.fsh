#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>

// Lighting for the sculpted cosmetics, worked out per pixel. The texture's alpha holds its height
// (feathers excepted), which tilts the surface so pores, veins and scratches catch the light.

uniform sampler2D Sampler0;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 tint;
layout(location = 3) in vec3 lamp;
layout(location = 4) in vec3 at;
layout(location = 5) in vec3 facing;
layout(location = 6) in vec2 uv;

layout(location = 0) out vec4 fragColor;

vec3 bumped(vec3 n, float h, float depth) {
    vec3 dx = dFdx(at), dy = dFdy(at);
    vec3 rx = cross(dy, n), ry = cross(n, dx);
    float det = dot(dx, rx);
    vec3 grad = sign(det) * (dFdx(h) * rx + dFdy(h) * ry);
    return normalize(abs(det) * n - grad * depth);
}

float highlight(vec3 n, vec3 l, vec3 v, float rough) {
    vec3 h = normalize(l + v);
    float a = rough * rough, d = dot(n, h);
    float k = d * d * (a * a - 1.0) + 1.0;
    return min(a * a / (3.14159 * k * k + 1e-5), 12.0) * max(dot(n, l), 0.0);
}

// What a polished surface would see: bright sky above, dark ground, a soft window of light.
vec3 surroundings(vec3 r) {
    vec3 c = mix(vec3(0.10, 0.09, 0.09), vec3(0.62, 0.70, 0.84), smoothstep(-0.25, 0.75, r.y));
    c += vec3(1.0, 0.95, 0.86) * (smoothstep(0.80, 0.96, dot(r, normalize(vec3(0.5, 0.75, 0.4)))) * 1.7 + smoothstep(0.86, 0.97, dot(r, normalize(vec3(-0.7, 0.4, -0.5)))) * 0.8);
    c += vec3(0.30, 0.22, 0.15) * smoothstep(0.25, 0.0, abs(r.y + 0.05));
    return c;
}

void main() {
    vec4 tex = texture(Sampler0, uv);
    float alpha = 1.0, height = tex.a;
#ifdef FEATHER
    float w = max(fwidth(tex.a), 0.02);
    alpha = smoothstep(0.5 - w, 0.5 + w, tex.a);
    height = tex.g;
#endif
#ifdef PERSON
    alpha = tex.a < 0.4 ? 0.0 : 1.0;
    height = 0.0;
#endif
    if (alpha < 0.05) discard;
    vec3 base = tex.rgb * tint.rgb;
    base *= base;
    vec3 v = normalize(-at), n = normalize(facing);
    if (dot(n, v) < 0.0) n = -n;
    vec3 l0 = normalize(Light0_Direction), l1 = normalize(Light1_Direction);
    vec3 col;
#ifdef SKIN
    n = bumped(n, height, 0.010);
    float d0 = max(dot(n, l0) * 0.8 + 0.2, 0.0), d1 = max(dot(n, l1) * 0.8 + 0.2, 0.0);
    col = base * (0.30 + 0.95 * d0 + 0.45 * d1);
    // Thin skin lets light through from the other side.
    float through = pow(max(dot(-n, l0), 0.0), 1.2) + 0.5 * pow(max(dot(-n, l1), 0.0), 1.2);
    col += base * vec3(1.5, 0.62, 0.42) * through * 0.55;
    float f = 0.04 + 0.5 * pow(1.0 - max(dot(n, v), 0.0), 5.0);
    col += vec3(1.0, 0.95, 0.9) * (highlight(n, l0, v, 0.46) + 0.5 * highlight(n, l1, v, 0.46)) * f * (0.5 + height);
#endif
#ifdef PERSON
    // Soft light that reaches a little around the edge, as on skin and cloth.
    float d0 = max(dot(n, l0) * 0.75 + 0.25, 0.0), d1 = max(dot(n, l1) * 0.75 + 0.25, 0.0);
    col = base * (0.40 + 0.52 * d0 + 0.30 * d1);
    col += base * vec3(0.10, 0.03, 0.02) * pow(1.0 - max(dot(n, v), 0.0), 3.0);
#endif
#ifdef FEATHER
    n = bumped(n, height, 0.003);
    float d0 = max(dot(n, l0) * 0.7 + 0.3, 0.0), d1 = max(dot(n, l1) * 0.7 + 0.3, 0.0);
    col = base * (0.34 + 0.62 * d0 + 0.34 * d1);
    col += base * max(dot(-n, l0), 0.0) * 0.22;
    col += vec3(0.05) * (highlight(n, l0, v, 0.55) + highlight(n, l1, v, 0.55));
#endif
#ifdef HORN
    n = bumped(n, height, 0.006);
    float d0 = max(dot(n, l0), 0.0), d1 = max(dot(n, l1), 0.0);
    col = base * (0.26 + 0.95 * d0 + 0.45 * d1);
    float f = 0.05 + 0.7 * pow(1.0 - max(dot(n, v), 0.0), 5.0);
    col += (highlight(n, l0, v, 0.34) + 0.6 * highlight(n, l1, v, 0.34)) * f * vec3(1.0, 0.96, 0.9);
    col += surroundings(reflect(-v, n)) * f * 0.35;
#endif
#ifdef GOLD
    n = bumped(n, height, 0.0012);
    vec3 r = reflect(-v, n), metal = vec3(1.0, 0.71, 0.29) * (0.55 + 0.6 * base);
    float f = pow(1.0 - max(dot(n, v), 0.0), 5.0);
    col = surroundings(r) * mix(metal, vec3(1.0, 0.93, 0.8), f);
    col += metal * (highlight(n, l0, v, 0.24) + highlight(n, l1, v, 0.24)) * 0.55;
#endif
#ifdef GEM
    float f = 0.08 + 0.92 * pow(1.0 - max(dot(n, v), 0.0), 4.0);
    vec3 inner = refract(-v, n, 0.6);
    col = base * (0.35 + 1.4 * pow(0.5 + 0.5 * dot(inner, -l0), 3.0) + 0.6 * pow(0.5 + 0.5 * inner.y, 2.0));
    col += surroundings(reflect(-v, n)) * f + vec3(highlight(n, l0, v, 0.16) + highlight(n, l1, v, 0.16)) * 0.25;
#endif
    col = sqrt(max(col * pow(lamp, vec3(1.35)) * 1.12, 0.0));
    fragColor = apply_fog(vec4(min(col, vec3(1.0)), alpha), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
