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
float wisp(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * noise(p);
        p = mat2(1.6, 1.2, -1.2, 1.6) * p + 3.1;
        a *= 0.5;
    }
    return v * 1.06;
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
#if defined(METAL)
    vec2 q = p * 0.22 + vec2(t * 0.05, t * 0.09);
    q += 0.8 * vec2(noise(q + t * 0.07), noise(q + 9.1));
    float h = noise(q) + 0.4 * noise(q * 2.3), e = noise(q + vec2(0.0, 0.08)) + 0.4 * noise((q + vec2(0.0, 0.08)) * 2.3) - h;
    float sky = 0.5 + e * 3.2 + n.y * 0.15, band = smoothstep(0.40, 0.52, sky) * (1.0 - 0.5 * smoothstep(0.58, 0.85, sky)) + 0.08;
    col = mix(first, second, band) * band * 1.35 + vec3(pow(max(0.0, 1.0 - abs(sky - 0.60) * 7.0), 3.0)) * 0.8;
#elif defined(PLASMA)
    float a = noise(p * 0.35 + vec2(t * 0.25, 0.0)), b = noise(p * 0.6 + 7.0 - vec2(0.0, t * 0.35));
    float strand = 0.045 / (abs(sin((a * 2.0 + b) * 5.0 + t * 0.6)) + 0.05) + 0.03 / (abs(sin((b * 2.4 - a) * 6.0 - t * 0.45)) + 0.05);
    col = first * 0.10;
    light = mix(first, second, a) * strand * 0.9 + vec3(pow(min(strand, 1.0), 3.0)) * 0.5;
#elif defined(CRYSTAL)
    vec2 c = floor(p * 0.5), f = fract(p * 0.5);
    float near = 9.0, next = 9.0, id = 0.0;
    for (int y = -1; y <= 1; y++) for (int x = -1; x <= 1; x++) {
        vec2 o = vec2(x, y);
        vec2 r = o + 0.5 + 0.4 * sin(6.283 * vec2(hash(c + o), hash(c + o + 17.3))) - f;
        float d = dot(r, r);
        if (d < near) { next = near; near = d; id = hash(c + o + 3.7); } else next = min(next, d);
    }
    float cut = 1.0 - smoothstep(0.0, 0.10, sqrt(next) - sqrt(near)), flash = pow(0.5 + 0.5 * sin(t * 0.8 + id * 40.0 + dot(v, vec3(9.0))), 8.0);
    col = mix(first, second, id) * (0.35 + 0.75 * id) + cut * 0.35;
    light = vec3(flash) * 0.6 * second;
#elif defined(LAVA)
    vec2 q = p * 0.28 + vec2(0.0, -t * 0.05);
    float m = wisp(q + wisp(q + t * 0.03) * 1.6), crust = smoothstep(0.42, 0.62, m);
    col = vec3(0.07, 0.06, 0.06) * crust * 1.5;
    light = mix(second, first, smoothstep(0.25, 0.5, m)) * (1.0 - crust) * (1.1 + 0.25 * sin(t * 0.9 + p.x * 0.3));
#elif defined(GALAXY)
    // The stars stay behind the armour as it moves, like a window into somewhere else.
    vec2 s = gl_FragCoord.xy * 0.010;
    float cloud = wisp(s * 0.8 + t * 0.02), dust = wisp(s * 1.7 - t * 0.015 + 4.0);
    col = vec3(0.012, 0.014, 0.025);
    light = first * pow(cloud, 2.6) * 1.5 + second * pow(dust, 4.0) * 1.9;
    vec2 g = gl_FragCoord.xy / 7.0;
    float star = step(0.955, hash(floor(g))) * smoothstep(0.42, 0.0, length(fract(g) - 0.5));
    light += star * (0.5 + 0.5 * sin(t * 2.0 + hash(floor(g) + 5.0) * 40.0));
    plate = 0.8 + plate * 0.2;
#else
    // Circuit: thin lines along the pixels with pulses running through them.
    vec2 c = floor(p), f = fract(p);
    float way = step(0.5, hash(c * 0.5 + 0.3)), along = way > 0.5 ? p.x : p.y, across = way > 0.5 ? f.y : f.x;
    float line = 1.0 - smoothstep(0.10, 0.20, abs(across - 0.5)), node = step(0.86, hash(c + 2.0)) * (1.0 - smoothstep(0.18, 0.30, length(f - 0.5)));
    float run = pow(0.5 + 0.5 * sin(along * 0.7 - t * 3.0 + hash(vec2(way, c.x + c.y)) * 6.0), 10.0);
    col = vec3(0.045, 0.048, 0.055);
    light = mix(first, second, run) * (line * (0.18 + 1.1 * run) + node * 0.9);
#endif
    col = col * plate * shade * day + light * (0.45 + 0.55 * min(plate, 1.0)) + second * rim * 0.45;
    fragColor = apply_fog(vec4(col, 1.0), sphericalVertexDistance, cylindricalVertexDistance, FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
