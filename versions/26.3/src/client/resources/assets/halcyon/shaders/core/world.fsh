#version 330
#extension GL_ARB_separate_shader_objects : require

// Changes how everything in the world looks, from the picture and its depth. Patterns are fixed to the
// ground, so they stay where they are while you move.

uniform sampler2D InSampler;
#ifndef COPY
uniform sampler2D BlurSampler;

layout(std140) uniform WorldInfo {
    mat4 Inverse;
    vec4 First;
    vec4 Second;
    vec4 Look; // seconds, strength, clear distance, sky share
    vec4 Eye;  // where the camera is, wrapped
};
#endif

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

#ifdef COPY
void main() {
    fragColor = vec4(texture(InSampler, texCoord).rgb, 1.0);
}
#else
float hash(vec3 p) {
    p = fract(p * 0.3183099 + 0.1);
    p *= 17.0;
    return fract(p.x * p.y * p.z * (p.x + p.y + p.z));
}
float noise(vec3 x) {
    vec3 i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
        mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
float depth(vec2 uv) {
    return texture(BlurSampler, uv).r;
}
vec3 place(vec2 uv) {
    vec4 p = Inverse * vec4(uv * 2.0 - 1.0, depth(uv), 1.0);
    return p.xyz / p.w;
}
float hash2(vec2 p) {
    return hash(vec3(p, 1.7));
}
// Streaks falling through the picture in layers, near ones longer and faster.
float rain(vec2 uv, float t) {
    float sum = 0.0;
    for (int i = 0; i < 3; i++) {
        float size = 26.0 + float(i) * 22.0;
        vec2 p = uv * vec2(size, 2.2 + float(i)) + vec2(uv.y * 2.4, 0.0);
        p.y += t * (4.2 - float(i) * 0.8) + hash2(vec2(floor(p.x), float(i))) * 9.0;
        vec2 f = fract(p);
        sum += step(0.72, hash2(floor(p) + float(i) * 9.0)) * smoothstep(0.10, 0.0, abs(f.x - 0.5)) * smoothstep(0.0, 0.2, f.y) * smoothstep(0.75, 0.3, f.y) / (1.0 + float(i) * 0.7);
    }
    return sum;
}
float flakes(vec2 uv, float t) {
    float sum = 0.0;
    for (int i = 0; i < 3; i++) {
        float size = 9.0 + float(i) * 8.0;
        vec2 p = uv * size + vec2(sin(t * 0.5 + float(i) * 2.0) * 0.6, t * (1.5 - float(i) * 0.3));
        vec2 c = floor(p), f = fract(p) - 0.5 - 0.3 * (vec2(hash2(c), hash2(c + 5.0)) - 0.5);
        sum += step(0.45, hash2(c + 11.0)) * smoothstep(0.09, 0.02, length(f)) * (1.0 - float(i) * 0.22);
    }
    return sum;
}
// Distance to the nearest border between cells.
float cracks(vec3 p) {
    vec3 c = floor(p), f = fract(p);
    float a = 9.0, b = 9.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
        vec3 o = vec3(x, y, z), q = c + o;
        vec3 r = o + vec3(hash(q), hash(q + 7.7), hash(q + 13.1)) - f;
        float d = dot(r, r);
        if (d < a) { b = a; a = d; } else b = min(b, d);
    }
    return sqrt(b) - sqrt(a);
}

#if defined(FILM)
vec3 finish(vec3 c, float grey, vec2 uv, float t) {
    float frame = floor(t * 16.0), tone = smoothstep(0.02, 0.95, grey * 1.25);
    tone += (hash2(floor(gl_FragCoord.xy / 1.5) + frame * 7.0) - 0.5) * 0.17;
    tone *= 0.93 + 0.09 * hash2(vec2(frame, 1.0));
    float scratch = step(0.75, hash2(vec2(floor(t * 5.0), 4.0))) * smoothstep(0.0012, 0.0, abs(texCoord.x - hash2(vec2(floor(t * 5.0), 9.0)) - 0.002 * sin(uv.y * 9.0)));
    vec2 v = texCoord - 0.5;
    return First.rgb * 0.06 + mix(First.rgb, Second.rgb, tone) * tone * (1.0 - dot(v, v) * 1.35) + scratch * 0.35;
}
#elif defined(GAMEBOY)
vec3 finish(vec3 c, float grey, vec2 uv, float t) {
    // Four greens, big pixels, ordered dots between the steps.
    vec2 size = vec2(textureSize(InSampler, 0)), cell = floor(gl_FragCoord.xy / 4.0);
    float g = pow(dot(texture(InSampler, (cell * 4.0 + 2.0) / size).rgb, vec3(0.30, 0.59, 0.11)), 0.75);
    vec2 m = mod(cell, 4.0);
    float order = mod(m.x * 2.0 + m.y * 3.0 + floor(m.x / 2.0) * floor(m.y / 2.0) * 5.0 + mod(m.x + m.y, 2.0) * 8.0, 16.0) / 16.0 - 0.47;
    float shade = clamp(floor(g * 3.6 + order * 0.9) / 3.0, 0.0, 1.0);
    return mix(First.rgb, Second.rgb, shade);
}
#endif

void main() {
    vec4 own = texture(InSampler, texCoord);
    vec3 col = own.rgb;
    vec2 wide = vec2(texCoord.x * float(textureSize(InSampler, 0).x) / float(textureSize(InSampler, 0).y), texCoord.y);
    float t = Look.x, grey = dot(col, vec3(0.30, 0.59, 0.11));
    if (depth(texCoord) < 0.000001) {
        // The sky keeps its own picture and only takes on a little of the mood.
#if defined(STORM)
        float strike = step(0.965, hash2(vec2(floor(t * 0.55), 3.0))) * pow(max(0.0, 1.0 - fract(t * 0.55) * 3.0), 2.0) * (0.6 + 0.4 * sin(t * 70.0));
        col = mix(vec3(grey), col, 0.35) * vec3(0.42, 0.48, 0.56) + vec3(0.65, 0.75, 1.0) * strike * 0.55 + Second.rgb * rain(wide, t) * 0.20;
        fragColor = vec4(mix(own.rgb, col, Look.y), 1.0);
#elif defined(BLOOD)
        fragColor = vec4(mix(own.rgb, vec3(grey * 1.5, grey * 0.22, grey * 0.24) + vec3(0.05, 0.0, 0.005), Look.y), 1.0);
#elif defined(FROST)
        fragColor = vec4(mix(own.rgb, mix(vec3(grey), own.rgb, 0.6) * vec3(0.85, 1.0, 1.15) + flakes(wide, t) * 0.75, Look.y), 1.0);
#elif defined(MATRIX)
        fragColor = vec4(mix(own.rgb, First.rgb * grey * 1.3, Look.y * 0.85), 1.0);
#elif defined(FILM) || defined(GAMEBOY)
        fragColor = vec4(mix(own.rgb, finish(own.rgb, grey, wide, t), Look.y), 1.0);
#elif defined(INK)
        col = mix(vec3(0.93, 0.91, 0.86), vec3(0.10), smoothstep(0.55, 0.05, grey));
        fragColor = vec4(mix(own.rgb, col, Look.y), 1.0);
#else
        fragColor = vec4(mix(own.rgb, mix(vec3(grey), own.rgb, 0.7) * mix(vec3(1.0), First.rgb * 1.3, 0.35), Look.y * Look.w), 1.0);
#endif
        return;
    }
    vec2 px = 1.0 / vec2(textureSize(BlurSampler, 0));
    vec3 p = place(texCoord), w = p + Eye.xyz;
    float far = length(p);
    vec3 r = place(texCoord + vec2(px.x, 0.0)) - p, l = p - place(texCoord - vec2(px.x, 0.0));
    vec3 u = place(texCoord + vec2(0.0, px.y)) - p, d = p - place(texCoord - vec2(0.0, px.y));
    vec3 n = normalize(cross(dot(r, r) < dot(l, l) ? r : l, dot(u, u) < dot(d, d) ? u : d));
    if (dot(n, p) > 0.0) n = -n;
    // A step in depth on either side is an outline.
    float step_ = max(abs(length(r) - length(l)), abs(length(u) - length(d))) / (0.02 + far * 0.03), edge = smoothstep(0.6, 1.6, step_);
    float top = smoothstep(0.55, 0.9, n.y), fade = exp(-far * 0.018);
    vec3 tint = mix(First.rgb, Second.rgb, 0.5 + 0.5 * sin(w.x * 0.10 + w.z * 0.07 + t * 0.35));

#if defined(NEON)
    // Night rain: dark wet ground that mirrors light, and lit seams between the blocks.
    vec3 g = abs(fract(w - n * 0.01 + 0.5) - 0.5), a = abs(n);
    float seam = a.x > 0.5 ? min(g.y, g.z) : a.y > 0.5 ? min(g.x, g.z) : min(g.x, g.y);
    float width = 0.012 + far * 0.0011, line = 1.0 - smoothstep(width, width * 2.2, seam);
    float wave = pow(0.5 + 0.5 * sin(length(w.xz - Eye.xz) * 0.55 - t * 2.2), 8.0);
    float puddle = top * smoothstep(0.42, 0.62, noise(w * vec3(0.45, 0.0, 0.45)));
    vec3 v = normalize(p), m = reflect(v, normalize(n + 0.05 * (vec3(noise(w * 7.0 + t * 1.5), 0.5, noise(w * 7.0 - t * 1.3)) - 0.5)));
    vec3 lit = mix(First.rgb, Second.rgb, 0.5 + 0.5 * sin(m.x * 5.0 + m.z * 4.0)) * pow(max(0.0, 1.0 - abs(m.y - 0.25) * 1.5), 2.0);
    col = col * vec3(0.26, 0.30, 0.40) + lit * puddle * 0.65 + tint * line * fade * (0.30 + 1.3 * wave) + tint * wave * 0.05 * fade;
#elif defined(FROST)
    // Snow settles on everything that faces up; the rest freezes over.
    float snow = top * smoothstep(0.25, 0.55, noise(w * 0.8) * 0.6 + noise(w * 3.0) * 0.4), rime = smoothstep(0.10, 0.0, cracks(w * 1.6)) * (1.0 - top);
    vec3 ice = mix(vec3(grey), vec3(0.55, 0.75, 0.95), 0.45) * vec3(0.80, 0.98, 1.18);
    col = mix(ice, vec3(0.86, 0.93, 1.0) * (0.30 + 0.85 * grey + 0.10), snow * 0.85) + vec3(0.6, 0.8, 1.0) * rime * 0.25;
    float glint = pow(noise(floor(w * 14.0) + floor(t * 2.0) * 0.37), 26.0) * (snow + 0.2);
    col += glint * 5.0;
    col = mix(vec3(0.62, 0.74, 0.88) * (0.25 + grey), col, exp(-far * 0.012)) + flakes(wide, t) * 0.75;
#elif defined(EMBER)
    // Burnt ground with the fire still inside it.
    float c = cracks(w * 0.75 + noise(w * 1.5) * 0.35), heat = 0.45 + 0.55 * noise(vec3(w.xz * 0.22, t * 0.25).xzy), beat = 0.75 + 0.25 * sin(t * 1.4 + w.x * 0.4 + w.z * 0.3);
    float glowing = smoothstep(0.09, 0.0, c) * heat * beat, near = smoothstep(0.30, 0.0, c) * heat * beat;
    col = vec3(grey) * vec3(0.42, 0.34, 0.31) * (0.6 + 0.4 * noise(w * 4.0));
    col += mix(First.rgb, Second.rgb, glowing) * (glowing * 1.7 + near * 0.35) * (0.35 + 0.65 * fade);
#elif defined(INK)
    // Drawn by hand: three tones, hatching in the shadows, a line around everything.
    float tone = grey * 1.7 * (0.75 + 0.25 * n.y);
    vec2 s = gl_FragCoord.xy;
    float hatch = step(0.5, fract((s.x + s.y) / 7.0)), cross_ = step(0.5, fract((s.x - s.y) / 7.0));
    float ink = tone > 0.55 ? 0.0 : tone > 0.30 ? hatch * 0.45 : tone > 0.14 ? max(hatch, cross_) * 0.7 : 0.9;
    vec3 paper = vec3(0.94, 0.92, 0.87) - 0.04 * noise(vec3(s * 0.4, 0.0));
    col = mix(paper, vec3(0.07, 0.07, 0.09), max(ink, edge));
    col = mix(col, own.rgb * vec3(1.15, 1.10, 1.05), 0.22);
#elif defined(SCAN)
    // Contour map, with a radar sweep that runs out from you.
    float h = abs(fract(w.y * 2.0 + 0.25) - 0.5), contour = 1.0 - smoothstep(0.03, 0.08 + far * 0.004, h);
    contour *= 1.0 - top;
    vec3 g = abs(fract(w * 0.25 + 0.5) - 0.5);
    float grid = top * (1.0 - smoothstep(0.004 + far * 0.0002, 0.010 + far * 0.0007, min(g.x, g.z)));
    float ring = mod(t * 14.0, 90.0) - far, sweep = ring > 0.0 ? exp(-ring * 0.28) : 0.0;
    col = vec3(grey) * First.rgb * 0.34 + tint * (contour * 0.35 + grid * 0.8 + edge * 0.9) * (0.35 + 0.65 * fade) + Second.rgb * sweep * (0.35 + grey);
#elif defined(DEEP)
    // The sea floor: light breaking on the surface far above.
    vec3 q = vec3(w.x, t * 0.55, w.z) * vec3(0.75, 1.0, 0.75) + n * 0.4;
    float a = 1.0 - abs(noise(q) * 2.0 - 1.0), b = 1.0 - abs(noise(q * 1.9 + 4.0) * 2.0 - 1.0), caustic = pow(a * 0.65 + b * 0.35, 7.0);
    vec3 water = mix(First.rgb, Second.rgb, 0.4) * vec3(0.35, 0.55, 0.75);
    col = col * vec3(0.42, 0.74, 0.92) + Second.rgb * caustic * (0.25 + 0.75 * max(n.y, 0.0)) * 0.85;
    col = mix(water * (0.35 + 0.25 * noise(w * 0.15 + t * 0.2)), col, exp(-far * 0.035));
#elif defined(STORM)
    // Cold light, water running over everything, and lightning that throws hard shadows for a moment.
    float strike = step(0.965, hash2(vec2(floor(t * 0.55), 3.0))) * pow(max(0.0, 1.0 - fract(t * 0.55) * 3.0), 2.0) * (0.6 + 0.4 * sin(t * 70.0));
    vec3 v = normalize(p), m = reflect(v, normalize(n + 0.10 * (vec3(noise(w * 9.0 + t * 3.0), 0.5, noise(w * 9.0 - t * 2.6)) - 0.5)));
    float puddle = top * smoothstep(0.38, 0.60, noise(w * vec3(0.4, 0.0, 0.4)));
    vec2 drop = w.xz * 3.0, id = floor(drop), at = fract(drop) - 0.5;
    float age = fract(t * 1.3 + hash2(id)), ripple = smoothstep(0.05, 0.0, abs(length(at) - age * 0.45)) * (1.0 - age) * puddle;
    col = mix(vec3(grey), col, 0.45) * vec3(0.46, 0.54, 0.64);
    col += vec3(0.32, 0.38, 0.46) * puddle * pow(max(0.0, m.y), 1.5) * 0.75 + ripple * 0.30;
    col += vec3(0.7, 0.8, 1.0) * strike * (0.15 + 0.85 * max(dot(n, normalize(vec3(0.4, 0.7, 0.3))), 0.0)) * (0.3 + grey);
    col = mix(vec3(0.20, 0.24, 0.29) * (1.0 + strike * 2.0), col, exp(-far * 0.020)) + Second.rgb * rain(wide, t) * 0.24;
#elif defined(BLOOD)
    float moon = max(dot(n, normalize(vec3(0.35, 0.75, -0.45))), 0.0), haze = noise(vec3(w.xz * 0.10, t * 0.12).xzy);
    col = vec3(grey) * mix(vec3(0.16, 0.05, 0.07), vec3(1.55, 0.34, 0.30), 0.15 + 0.85 * moon);
    col += First.rgb * smoothstep(0.55, 0.85, haze) * exp(-abs(w.y - Eye.y + 1.6) * 0.8) * 0.22;
    col = mix(vec3(0.17, 0.015, 0.025), col, exp(-far * 0.022)) + First.rgb * edge * 0.10;
#elif defined(MATRIX)
    // Signs run down every wall and out along the floor.
    vec3 a = abs(n);
    vec2 q = a.y > 0.5 ? w.xz : a.x > 0.5 ? vec2(w.z, -w.y) : vec2(w.x, -w.y);
    q *= 5.0;
    vec2 id = floor(q), f = fract(q);
    float lane = hash2(vec2(id.x, 2.0)), run = fract(-id.y * 0.035 + t * (0.22 + lane * 0.4) + lane * 7.0);
    vec2 sign = floor(f * vec2(5.0, 6.0));
    float lit = step(0.52, hash(vec3(sign, hash2(id + floor(t * (1.0 + lane * 4.0))) * 50.0))) * step(0.5, sign.x + 0.5) * step(sign.x, 3.5);
    float trail = pow(run, 5.0), head = smoothstep(0.965, 0.99, run);
    col = First.rgb * (grey * 0.42 + 0.015) + (First.rgb * trail * 0.95 + Second.rgb * head * 1.2) * lit * exp(-far * 0.045) + First.rgb * edge * 0.35 * fade;
#elif defined(FILM) || defined(GAMEBOY)
    col = finish(own.rgb, grey, wide, t);
#else
    // Golden hour: long warm light from low in the west, cool shadows.
    float sun = max(dot(n, normalize(vec3(-0.75, 0.35, 0.25))), 0.0);
    col = mix(vec3(grey), col, 1.18);
    col = col * mix(vec3(0.72, 0.76, 0.98), vec3(1.42, 1.08, 0.74), 0.25 + 0.75 * sun) + vec3(1.0, 0.62, 0.28) * sun * 0.10;
    float haze = 1.0 - exp(-far * 0.010);
    col = mix(col, vec3(1.0, 0.72, 0.46) * (0.55 + 0.25 * grey), haze * 0.75);
#endif
    // What is close to you keeps its own look, so an opponent stays easy to read.
    float keep = Look.z < 0.5 ? 1.0 : smoothstep(Look.z * 0.45, Look.z * 1.4, far);
    fragColor = vec4(mix(own.rgb, col, Look.y * mix(0.25, 1.0, keep)), 1.0);
}
#endif
