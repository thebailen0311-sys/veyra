#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:globals.glsl>

// Worn armour made of something else. The game's texture still decides where there is armour and how its
// plates are shaded; the material on top moves.

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 tint;
layout(location = 3) in vec3 lamp;
layout(location = 4) in vec3 at;
layout(location = 5) in vec3 facing;
layout(location = 6) in vec2 uv;

layout(location = 0) out vec4 fragColor;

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
float cloud(vec2 p) {
    return noise(p) * 0.55 + noise(p * 2.1 + 3.1) * 0.29 + noise(p * 4.3 + 7.7) * 0.16;
}
float vein(vec2 p, float thin) {
    return pow(1.0 - abs(noise(p) * 2.0 - 1.0), thin);
}

void main() {
    vec4 own = texture(Sampler0, uv);
    if (own.a < 0.1) discard;
    vec3 first = texture(Sampler1, vec2(0.25, 0.5)).rgb, second = texture(Sampler1, vec2(0.75, 0.5)).rgb;
    float t = GameTime * 1200.0, plate = 0.35 + 1.1 * dot(own.rgb * tint.rgb, vec3(0.30, 0.59, 0.11));
    vec2 p = uv * vec2(64.0, 32.0);
    vec3 n = normalize(facing), v = normalize(-at);
    float rim = pow(1.0 - abs(dot(n, v)), 2.5), day = 0.35 + 0.65 * max(lamp.r, max(lamp.g, lamp.b));
    float shade = 0.55 + 0.45 * abs(dot(n, normalize(vec3(0.3, 0.85, 0.4))));
    vec3 col, light = vec3(0.0);
#if defined(PLASMA)
    float a = noise(p * 0.35 + vec2(t * 0.25, 0.0)), b = noise(p * 0.6 + 7.0 - vec2(0.0, t * 0.35));
    float strand = 0.045 / (abs(sin((a * 2.0 + b) * 5.0 + t * 0.6)) + 0.05) + 0.03 / (abs(sin((b * 2.4 - a) * 6.0 - t * 0.45)) + 0.05);
    col = first * 0.10;
    light = mix(first, second, a) * strand * 0.9 + vec3(pow(min(strand, 1.0), 3.0)) * 0.5;
#else
    // Every other material is smooth: the texture only darkens it a little where plates meet.
    plate = 0.80 + 0.30 * clamp(plate, 0.0, 1.0);
    vec2 q = p * 0.17;
    vec3 wob = vec3(noise(q + vec2(0.0, t * 0.12)), noise(q + vec2(9.0, -t * 0.10)), noise(q + vec2(21.0 + t * 0.08, 0.0))) - 0.5;
    vec3 b = normalize(n + wob * 0.95), m = reflect(-v, b);
    float face = abs(dot(b, v)), edge = pow(1.0 - face, 2.2);
#if defined(CHROME)
    // Poured metal in a studio: a dark floor, a bright horizon and two long lamps.
    float line = smoothstep(-0.10, 0.03, m.y) * (1.0 - 0.80 * smoothstep(0.06, 0.70, m.y));
    float lamps = smoothstep(0.10, 0.03, abs(m.x - 0.45)) + 0.6 * smoothstep(0.06, 0.01, abs(m.x + 0.30));
    vec3 steel = mix(vec3(0.86, 0.90, 0.97), mix(first, second, 0.5 + 0.5 * m.x), 0.35);
    col = vec3(0.02, 0.022, 0.028) + steel * (line * 0.95 + 0.22 * smoothstep(0.0, -0.8, m.y)) + vec3(lamps * 0.75 * smoothstep(-0.2, 0.3, m.y));
    light = steel * edge * 0.25;
#elif defined(VOID)
    // No surface at all. Only the outline is lit, and cracks of light open and close.
    float beat = pow(0.5 + 0.5 * sin(p.y * 0.22 - t * 1.7 + noise(q * 2.0) * 5.0), 5.0);
    float crack = vein(p * 0.16 + noise(p * 0.22) * 1.3, 22.0);
    col = vec3(0.004);
    light = second * (edge * 0.8 + pow(edge, 4.0) * 1.2) + mix(first, vec3(1.0), 0.4 * beat) * crack * (0.10 + 1.5 * beat);
#elif defined(PRISM)
    // Glass with a film of every colour on it.
    float film = face * 1.35 + cloud(q * 0.9 + t * 0.05) * 1.5;
    vec3 rainbow = 0.5 + 0.5 * cos(6.2832 * (film + vec3(0.0, 0.33, 0.67)));
    float glint = pow(max(dot(m, normalize(vec3(0.35, 0.80, 0.45))), 0.0), 26.0);
    col = mix(vec3(0.03, 0.035, 0.06), first, 0.12) + rainbow * (0.12 + 0.50 * edge) + second * smoothstep(-0.2, 0.9, m.y) * 0.16;
    light = rainbow * (edge * 0.65 + 0.45 * vein(q * 0.8 + 3.0, 16.0)) + vec3(glint * 0.9);
#elif defined(INFERNO)
    // Flames that climb; the armour under them is black.
    vec2 f = vec2(p.x * 0.30, p.y * 0.15 + t * 0.85);
    float bend = noise(f * 0.9 + 4.0), flame = cloud(f + vec2(bend * 1.5, bend * 0.6)), hot = smoothstep(0.44, 0.92, flame + 0.12 * edge);
    col = vec3(0.022, 0.014, 0.012);
    light = first * pow(hot, 1.2) * 0.9 + second * pow(hot, 2.6) * 1.0 + vec3(1.0, 0.9, 0.7) * pow(hot, 6.0) * 0.9 + first * edge * 0.45;
#elif defined(NEBULA)
    // A window into space; near and far clouds slide against each other as it turns.
    vec2 far = gl_FragCoord.xy * 0.0045 + m.xy * 0.25, near = gl_FragCoord.xy * 0.0075 + m.xy * 0.8;
    float a = cloud(far + t * 0.015), c = cloud(near * 1.3 - t * 0.02 + a * 1.3);
    col = vec3(0.006, 0.008, 0.018);
    light = first * pow(a, 4.2) * 2.6 + second * pow(c, 5.0) * 3.0;
    for (int i = 0; i < 2; i++) {
        vec2 g = gl_FragCoord.xy / (i == 0 ? 13.0 : 7.0) + m.xy * (i == 0 ? 3.0 : 1.2) + float(i) * 31.0;
        float id = hash(floor(g)), d = length(fract(g) - 0.5);
        light += step(0.93, id) * (smoothstep(0.30, 0.0, d) + 0.05 / (d * 8.0 + 0.2) * smoothstep(0.5, 0.2, d)) * (0.55 + 0.45 * sin(t * 2.0 + id * 400.0));
    }
    light += second * edge * 0.35;
#else
    // Energy: a clear shell of honeycomb with waves running down it.
    vec2 h = p * 0.42 * vec2(1.0, 0.57735), i0 = floor(h + 0.5), i1 = floor(h) + 0.5;
    vec2 d0 = (h - i0) * vec2(1.0, 1.73205), d1 = (h - i1) * vec2(1.0, 1.73205), d = dot(d0, d0) < dot(d1, d1) ? d0 : d1, id = dot(d0, d0) < dot(d1, d1) ? i0 : i1;
    d = abs(d);
    float cell = max(d.x, dot(d, vec2(0.5, 0.86603))), wall = smoothstep(0.40, 0.50, cell), k = hash(id * 2.0 + 0.5);
    float wave = pow(0.5 + 0.5 * sin(p.y * 0.30 - t * 2.4 + p.x * 0.08), 8.0), blink = pow(0.5 + 0.5 * sin(t * 1.3 + k * 40.0), 10.0);
    col = first * 0.05;
    light = mix(first, second, wave) * (wall * (0.22 + 1.1 * wave) + 0.16 * wave + 0.35 * blink * (1.0 - wall)) + second * edge * 0.9;
#endif
#endif
    col = col * plate * shade * day + light * (0.45 + 0.55 * min(plate, 1.0)) + second * rim * 0.45;
    fragColor = apply_fog(vec4(col, 1.0), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
