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
    mat4 Forward;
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
// The eight corners share their coordinates, so each is prepared once and all hashes come out of two vectors.
float noise(vec3 x) {
    vec3 i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    vec3 a = fract(i * 0.3183099 + 0.1) * 17.0, b = fract((i + 1.0) * 0.3183099 + 0.1) * 17.0;
    vec4 u = vec4(a.x, b.x, a.x, b.x), v = vec4(a.y, a.y, b.y, b.y), uv = u * v, sum = u + v;
    vec4 c = mix(fract(uv * a.z * (sum + a.z)), fract(uv * b.z * (sum + b.z)), f.z);
    vec2 e = mix(c.xy, c.zw, f.y);
    return mix(e.x, e.y, f.x);
}
// noise(vec3(p.x, 0, p.y)) with half the corners.
float level(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    vec2 a = fract(i * 0.3183099 + 0.1) * 17.0, b = fract((i + 1.0) * 0.3183099 + 0.1) * 17.0;
    vec4 u = vec4(a.x, b.x, a.x, b.x), w = vec4(a.y, a.y, b.y, b.y), c = fract(u * 1.7 * w * (u + 1.7 + w));
    vec2 e = mix(c.xy, c.zw, f.y);
    return mix(e.x, e.y, f.x);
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
// Where this pixel looks, also for the sky, which has no place.
vec3 toward(vec2 uv) {
    vec4 p = Inverse * vec4(uv * 2.0 - 1.0, 0.5, 1.0);
    return normalize(p.xyz / p.w);
}
float flat_(vec2 x) {
    vec2 i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    vec2 a = fract(i * 0.3183099 + 0.1) * 17.0, b = fract((i + 1.0) * 0.3183099 + 0.1) * 17.0;
    float z = fract(1.7 * 0.3183099 + 0.1) * 17.0;
    vec4 u = vec4(a.x, b.x, a.x, b.x), v = vec4(a.y, a.y, b.y, b.y), c = fract(u * v * z * (u + v + z));
    vec2 e = mix(c.xy, c.zw, f.y);
    return mix(e.x, e.y, f.x);
}
float billow(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) {
        v += a * flat_(p);
        p = mat2(1.6, 1.2, -1.2, 1.6) * p;
        a *= 0.5;
    }
    return v;
}
// Streaks falling through the picture in layers. Each layer has its own distance, so walls and bodies cover it.
float rain(vec2 uv, float t, float far) {
    float sum = 0.0;
    for (int i = 0; i < 4; i++) {
        float k = float(i), size = 16.0 + k * 20.0;
        if (far <= 1.0 + k * 3.5) break;
        vec2 p = uv * vec2(size, 1.5 + k * 0.7) + vec2(uv.y * (1.6 + k), 0.0);
        // Most places lie between the streaks.
        if (abs(fract(p.x) - 0.5) >= 0.055) continue;
        p.y += t * (5.4 - k * 0.7) + hash2(vec2(floor(p.x), k)) * 9.0;
        vec2 f = fract(p);
        float line = smoothstep(0.055, 0.0, abs(f.x - 0.5)) * smoothstep(0.0, 0.45, f.y) * smoothstep(0.62, 0.55, f.y);
        sum += step(0.66, hash2(floor(p) + k * 9.0)) * line * smoothstep(1.0 + k * 3.5, 2.0 + k * 4.5, far) * (0.9 - k * 0.15);
    }
    return sum;
}
#if defined(STORM) || defined(NEON)
// What a wet surface shows: walks along the mirrored line until something on screen is in front of it.
vec4 mirror(vec3 p, vec3 m) {
    float s = 0.3, last = 0.0;
    // A straight line stays one on the screen, so its two ends are projected once.
    vec4 from = Forward * vec4(p, 1.0), along = Forward * vec4(m, 0.0);
    for (int i = 0; i < 16; i++) {
        vec3 q = p + m * s;
        vec4 c = from + along * s;
        if (c.w <= 0.05) break;
        vec2 uv = c.xy / c.w * 0.5 + 0.5;
        if (uv.x <= 0.0 || uv.x >= 1.0 || uv.y <= 0.0 || uv.y >= 1.0) break;
        float over = length(q) - length(place(uv));
        if (over > 0.0 && over < 0.5 + s * 0.4) {
            float a = last, b = s;
            for (int k = 0; k < 4; k++) {
                float h = (a + b) * 0.5;
                c = from + along * h;
                vec2 at = c.xy / c.w * 0.5 + 0.5;
                if (length(p + m * h) > length(place(at))) { b = h; uv = at; } else a = h;
            }
            vec2 rim = smoothstep(0.0, 0.12, uv) * smoothstep(0.0, 0.12, 1.0 - uv);
            return vec4(texture(InSampler, uv).rgb, rim.x * rim.y);
        }
        last = s;
        s = s * 1.34 + 0.04;
    }
    return vec4(0.0);
}
// Rings where drops land, as a tilt of the surface.
vec2 rings(vec2 w, float t) {
    vec2 sum = vec2(0.0);
    for (int i = 0; i < 2; i++) {
        vec2 q = w * (2.3 + float(i) * 1.3) + float(i) * 7.3, id = floor(q), at = fract(q) - 0.5 - 0.3 * (vec2(hash2(id), hash2(id + 3.0)) - 0.5);
        float age = fract(t * 1.1 + hash2(id + 9.0)), d = length(at), wave = sin((d - age * 0.5) * 42.0) * smoothstep(0.10, 0.0, abs(d - age * 0.45)) * (1.0 - age);
        sum += at / max(d, 0.02) * wave;
    }
    return sum;
}
#endif
#ifdef STORM
// Seconds of light after a strike, and which one it is.
vec2 strike(float t) {
    float id = floor(t * 0.42), f = fract(t * 0.42);
    float on = step(0.62, hash2(vec2(id, 3.0))) * (0.9 * exp(-f * 10.0) + 0.6 * exp(-pow((f - 0.17) * 20.0, 2.0)));
    return vec2(on, id);
}
vec3 heaven(vec3 v, float t, vec2 hit) {
    vec2 q = v.xz / (max(v.y, 0.0) + 0.22);
    float a = billow(q * 1.1 + vec2(t * 0.05, t * 0.02)), b = billow(q * 2.3 - vec2(t * 0.07, 0.0) + a * 1.6);
    float thick = smoothstep(0.25, 0.85, a * 0.55 + b * 0.55);
    vec3 c = mix(vec3(0.30, 0.35, 0.42), vec3(0.055, 0.07, 0.095), thick) * (0.75 + 0.5 * smoothstep(0.35, 0.0, abs(v.y)));
    if (hit.x < 0.00001) return c;
    // The bolt itself, jagged, with one branch, and the clouds lit from inside around it.
    float turn = (hash2(vec2(hit.y, 8.0)) - 0.5) * 6.2831, x = atan(v.x, v.z) - turn;
    x = (fract(x / 6.2831 + 0.5) - 0.5) * 6.2831;
    float jag = (flat_(vec2(v.y * 9.0, hit.y)) - 0.5) * 0.30 + (flat_(vec2(v.y * 34.0, hit.y + 4.0)) - 0.5) * 0.07;
    float bolt = 0.0035 / (abs(x - jag) + 0.0025) * smoothstep(0.75, 0.55, v.y), side = 0.0018 / (abs(x - jag * 0.4 - (0.42 - v.y) * 0.55) + 0.002) * step(v.y, 0.42);
    return c + vec3(0.72, 0.82, 1.0) * hit.x * ((bolt + side) * 1.2 + exp(-x * x * 2.2) * (0.25 + 0.6 * (1.0 - thick)));
}
#endif
float flakes(vec2 uv, float t) {
    float sum = 0.0;
    for (int i = 0; i < 3; i++) {
        float size = 9.0 + float(i) * 8.0;
        vec2 p = uv * size + vec2(sin(t * 0.5 + float(i) * 2.0) * 0.6, t * (1.5 - float(i) * 0.3));
        // A flake never gets further than this from the middle of its cell.
        vec2 c = floor(p), off = abs(fract(p) - 0.5);
        if (max(off.x, off.y) >= 0.24 || hash2(c + 11.0) < 0.45) continue;
        vec2 f = fract(p) - 0.5 - 0.3 * (vec2(hash2(c), hash2(c + 5.0)) - 0.5);
        sum += smoothstep(0.09, 0.02, length(f)) * (1.0 - float(i) * 0.22);
    }
    return sum;
}
// Distance to the nearest border between cells, on the side of the block the pixel is on.
float cracks(vec3 p, vec3 n) {
    vec3 a = abs(n);
    vec2 q = a.y > 0.5 ? p.xz : a.x > 0.5 ? p.zy : p.xy, c = floor(q), f = fract(q);
    float one = 9.0, two = 9.0;
    for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) {
        vec2 o = vec2(x, y), id = c + o, r = o + vec2(hash2(id), hash2(id + 7.7)) - f;
        float d = dot(r, r);
        if (d < one) { two = one; one = d; } else two = min(two, d);
    }
    return sqrt(two) - sqrt(one);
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
        col = heaven(toward(texCoord), t, strike(t)) + vec3(0.62, 0.72, 0.85) * rain(wide, t, 99.0) * 0.17;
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
#elif defined(NEON)
        // City light caught in low cloud.
        vec3 v = toward(texCoord);
        float cloud = billow(v.xz / (max(v.y, 0.0) + 0.25) * 1.3 + t * 0.03);
        col = mix(vec3(0.018, 0.022, 0.045), mix(First.rgb, Second.rgb, smoothstep(0.3, 0.7, cloud + 0.25 * v.x)) * 0.62, smoothstep(0.30, 0.85, cloud) * exp(-max(v.y, 0.0) * 1.6));
        fragColor = vec4(mix(own.rgb, col + vec3(0.6, 0.7, 0.9) * rain(wide, t, 99.0) * 0.15, Look.y), 1.0);
#elif defined(EMBER)
        // Smoke with the fire under it.
        vec3 v = toward(texCoord);
        float smoke = billow(v.xz / (max(v.y, 0.0) + 0.25) * 1.2 + vec2(t * 0.04, -t * 0.02));
        col = mix(vec3(0.05, 0.035, 0.035), mix(First.rgb, Second.rgb, smoke * 0.5) * 0.75, smoothstep(0.35, 0.80, smoke) * 0.55 + 0.75 * exp(-max(v.y, 0.0) * 7.0));
        fragColor = vec4(mix(own.rgb, col, Look.y), 1.0);
#elif defined(GOLD)
        vec3 v = toward(texCoord);
        float near = max(dot(v, normalize(vec3(-0.75, 0.22, 0.25))), 0.0);
        col = mix(vec3(1.0, 0.66, 0.40), vec3(0.42, 0.50, 0.74), smoothstep(-0.05, 0.75, v.y)) * (0.75 + 0.35 * grey);
        col += vec3(1.0, 0.55, 0.22) * pow(near, 5.0) * 0.40 + vec3(1.0, 0.80, 0.50) * (pow(near, 60.0) * 0.6 + smoothstep(0.9988, 0.9993, near));
        fragColor = vec4(mix(own.rgb, col, Look.y * 0.85), 1.0);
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
    // Night rain in a city: everything wet, the ground a mirror, colour hanging in the air.
    vec3 v = normalize(p);
    float wet = top * (0.35 + 0.65 * smoothstep(0.36, 0.60, level(w.xz * 0.42))) * exp(-far * 0.02);
    // Water running down the walls catches the light.
    float run = top < 1.0 && n.y >= -0.5 ? pow(noise(vec3(w.x * 7.0 + w.z * 7.0, w.y * 1.3 + t * 2.2, 2.0)), 5.0) * (1.0 - top) : 0.0;
    vec3 m = v;
    // Dry places show none of this.
    if (wet > 0.02 || run * fade > 0.002) {
        vec2 tilt = far < 28.0 ? rings(w.xz, t) * 0.055 : vec2(0.0);
        m = reflect(v, normalize(n + vec3(tilt.x, 0.0, tilt.y) + 0.018 * (vec3(noise(w * 5.0 + t), 0.5, noise(w * 5.0 - t)) - 0.5)));
    }
    float shine = 0.42 + 0.58 * pow(1.0 - max(dot(-v, n), 0.0), 3.0);
    col = mix(vec3(grey), col, 0.55);
    vec3 glow = mix(First.rgb, Second.rgb, 0.5 + 0.5 * sin(m.x * 3.0 + m.z * 2.4)), night = col * vec3(0.24, 0.28, 0.40);
    // Two big coloured lights that never move, so walls get a warm and a cold side.
    night += col * (First.rgb * max(dot(n, vec3(0.80, 0.25, 0.55)), 0.0) + Second.rgb * max(dot(n, vec3(-0.70, 0.25, -0.66)), 0.0)) * 1.55;
    // Far out the haze swallows the reflection before it reaches a single step of brightness.
    if (wet > 0.02 && wet * shine * exp(-far * 0.020) > 0.0008) {
        vec4 seen = mirror(p, m);
        vec3 back = mix(glow * 0.75 * pow(max(0.0, 1.0 - abs(m.y - 0.12) * 1.2), 2.5), seen.rgb * (0.50 + glow * 1.4), seen.a);
        night = mix(night, night * 0.45 + back, wet * shine);
    }
    col = night + glow * run * 0.55 * fade + tint * edge * 0.85 * fade;
    col = mix(mix(First.rgb, Second.rgb, 0.5 + 0.5 * sin(w.x * 0.05 + w.z * 0.04)) * 0.26, col, exp(-far * 0.020)) + vec3(0.6, 0.7, 0.9) * rain(wide, t, far) * 0.20;
#elif defined(FROST)
    // Snow settles on everything that faces up; the rest freezes over.
    float snow = top * smoothstep(0.25, 0.55, noise(w * 0.8) * 0.6 + noise(w * 3.0) * 0.4), rime = top < 1.0 ? smoothstep(0.10, 0.0, cracks(w * 1.6, n)) * (1.0 - top) * fade : 0.0;
    vec3 ice = mix(vec3(grey), vec3(0.55, 0.75, 0.95), 0.45) * vec3(0.80, 0.98, 1.18);
    col = mix(ice, vec3(0.86, 0.93, 1.0) * (0.30 + 0.85 * grey + 0.10), snow * 0.85) + vec3(0.6, 0.8, 1.0) * rime * 0.20 + vec3(0.35, 0.55, 0.85) * pow(1.0 - max(dot(normalize(-p), n), 0.0), 4.0) * 0.30;
    float glint = pow(noise(floor(w * 14.0) + floor(t * 2.0) * 0.37), 26.0) * (snow + 0.2);
    col += glint * 5.0;
    col = mix(vec3(0.62, 0.74, 0.88) * (0.25 + grey), col, exp(-far * 0.012)) + flakes(wide, t) * 0.75;
#elif defined(EMBER)
    // Burnt ground with the fire still inside it.
    float c = cracks(w * 0.75 + noise(w * 1.5) * 0.35, n), heat = 0.45 + 0.55 * noise(vec3(w.xz * 0.22, t * 0.25).xzy), beat = 0.75 + 0.25 * sin(t * 1.4 + w.x * 0.4 + w.z * 0.3);
    float glowing = smoothstep(0.09, 0.0, c) * heat * beat, near = smoothstep(0.30, 0.0, c) * heat * beat;
    col = vec3(grey) * vec3(0.42, 0.34, 0.31) * (0.6 + 0.4 * noise(w * 4.0));
    col += mix(First.rgb, Second.rgb, glowing) * (glowing * 1.7 + near * 0.35) * (0.35 + 0.65 * fade);
    // Smoke lit from below, and sparks going up.
    col = mix(First.rgb * 0.16 * (0.6 + 0.8 * noise(vec3(w.xz * 0.12, t * 0.3))), col, exp(-far * 0.016));
    vec2 fly = wide * vec2(22.0, 13.0) + vec2(sin(t * 0.8 + wide.y * 6.0) * 0.5, -t * 1.7), cell = floor(fly), at = fract(fly) - 0.2 - 0.6 * vec2(hash2(cell), hash2(cell + 4.0));
    col += mix(First.rgb, Second.rgb, 0.7) * step(0.80, hash2(cell + 2.0)) * smoothstep(0.10, 0.0, length(at)) * (0.5 + 0.5 * sin(t * 9.0 + hash2(cell) * 40.0)) * smoothstep(1.0, 4.0, far) * 1.4;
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
    // Cold light, everything soaked, puddles that mirror the world, and lightning that throws hard shadows for a moment.
    vec2 hit = strike(t);
    vec3 v = normalize(p);
    float puddle = top * smoothstep(0.40, 0.56, level(w.xz * 0.38) * 0.75 + level(w.xz * 1.5) * 0.25), damp = top * 0.22 + puddle * 0.78;
    float shine = 0.34 + 0.66 * pow(1.0 - max(dot(-v, n), 0.0), 3.0);
    col = mix(vec3(grey), col, 0.55) * vec3(0.42, 0.50, 0.61) * (1.0 - 0.35 * damp) * (0.80 + 0.35 * max(n.y, 0.0));
    if (damp > 0.02 && damp * exp(-far * 0.0165) > 0.0008) {
        vec2 tilt = far < 28.0 ? rings(w.xz, t) * (0.04 + 0.05 * puddle) : vec2(0.0);
        vec3 m = reflect(v, normalize(n + vec3(tilt.x, 0.0, tilt.y) + (0.016 + 0.05 * (1.0 - puddle)) * (vec3(noise(w * 6.0 + t * 1.4), 0.5, noise(w * 6.0 - t * 1.2)) - 0.5)));
        vec4 seen = mirror(p, m);
        vec3 above = mix(vec3(0.16, 0.20, 0.26), vec3(0.46, 0.54, 0.64), smoothstep(0.7, 0.0, m.y)) + vec3(0.7, 0.8, 1.0) * hit.x * 0.5;
        col = mix(col, mix(above, seen.rgb * vec3(0.52, 0.60, 0.70), seen.a), damp * shine);
        col += vec3(0.5, 0.6, 0.7) * puddle * max(tilt.x + tilt.y, 0.0) * 2.2;
    }
    // Water running down walls.
    if (top < 1.0 && n.y >= -0.5) col += vec3(0.5, 0.6, 0.72) * pow(noise(vec3(w.x * 7.0 + w.z * 7.0, w.y * 1.3 + t * 2.4, 2.0)), 5.0) * (1.0 - top) * fade * 0.55;
    float turn = (hash2(vec2(hit.y, 8.0)) - 0.5) * 6.2831;
    col += vec3(0.7, 0.8, 1.0) * hit.x * (0.06 + 0.85 * max(dot(n, normalize(vec3(sin(turn), 0.6, cos(turn)))), 0.0)) * (0.15 + grey);
    // Sheets of rain in the distance, drifting with the wind.
    float sheet = 0.75 + 0.5 * flat_(vec2(atan(v.x, v.z) * 7.0 + v.y * 2.0, t * 0.6));
    col = mix(vec3(0.19, 0.23, 0.28) * (1.0 + hit.x * 1.8), col, exp(-far * 0.022 * sheet)) + vec3(0.62, 0.72, 0.85) * rain(wide, t, far) * 0.22;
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
    // Golden hour: long warm light from low in the west, cool shadows, shafts through the haze.
    vec3 from = normalize(vec3(-0.75, 0.30, 0.25)), v = normalize(p);
    float sun = max(dot(n, from), 0.0), into = max(dot(v, from), 0.0);
    col = mix(vec3(grey), col, 1.18);
    col = col * mix(vec3(0.62, 0.68, 0.95), vec3(1.50, 1.10, 0.72), 0.22 + 0.78 * sun) + vec3(1.0, 0.62, 0.28) * sun * 0.10;
    // Edges turned to the sun light up from behind.
    col += vec3(1.0, 0.60, 0.25) * edge * into * 0.55 + vec3(1.0, 0.7, 0.4) * pow(1.0 - max(dot(-v, n), 0.0), 4.0) * (0.10 + 0.5 * into) * 0.6;
    float haze = 1.0 - exp(-far * (0.008 + 0.012 * into * into)), shaft = 0.0;
    vec4 c = Forward * vec4(from * 100.0, 1.0);
    if (c.w > 0.0 && into > 0.04) {
        vec2 step2 = (c.xy / c.w * 0.5 + 0.5 - texCoord) / 14.0, at = texCoord + step2 * hash2(gl_FragCoord.xy);
        for (int i = 0; i < 12; i++) {
            if (at.x > 0.0 && at.x < 1.0 && at.y > 0.0 && at.y < 1.0) shaft += min(length(place(at)), 120.0) / 120.0;
            at += step2;
        }
        shaft = shaft / 12.0 * into * into;
    }
    col = mix(col, vec3(1.0, 0.70, 0.44) * (0.50 + 0.25 * grey + 0.35 * into), haze * 0.75) + vec3(1.0, 0.66, 0.34) * shaft * 0.42;
#endif
    // What is close to you keeps its own look, so an opponent stays easy to read.
    float keep = Look.z < 0.5 ? 1.0 : smoothstep(Look.z * 0.45, Look.z * 1.4, far);
    fragColor = vec4(mix(own.rgb, col, Look.y * mix(0.25, 1.0, keep)), 1.0);
}
#endif
