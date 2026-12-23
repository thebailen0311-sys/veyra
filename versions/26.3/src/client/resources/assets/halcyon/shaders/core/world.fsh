#version 330
#extension GL_ARB_separate_shader_objects : require

// Turns the world into another place, from the picture and its depth. LOOK runs on a small picture; UP brings
// it back to full size along the edges of things and mixes it with the real one. Patterns are fixed to the
// ground, so they stay where they are while you move.

uniform sampler2D InSampler;
#ifndef COPY
#ifndef BEND
uniform sampler2D BlurSampler;
#endif

layout(std140) uniform WorldInfo {
    mat4 Inverse;
    vec4 First;
    vec4 Second;
    vec4 Look; // seconds, strength, clear distance, sky share
    vec4 Eye;  // where the camera is, wrapped
    vec4 Wave; // radius of the sphere (0: everywhere), outside instead, wall, rim
    vec4 Center; // of the sphere, seen from the camera; how far the sky has changed
    vec4 ShellA;
    vec4 ShellB;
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
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
float hash2(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float noise(vec3 x) {
    vec3 i = floor(x), f = fract(x);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(mix(hash(i), hash(i + vec3(1, 0, 0)), f.x), mix(hash(i + vec3(0, 1, 0)), hash(i + vec3(1, 1, 0)), f.x), f.y),
        mix(mix(hash(i + vec3(0, 0, 1)), hash(i + vec3(1, 0, 1)), f.x), mix(hash(i + vec3(0, 1, 1)), hash(i + vec3(1, 1, 1)), f.x), f.y), f.z);
}
float cloud(vec3 p) {
    return noise(p) * 0.55 + noise(p * 2.03 + 5.1) * 0.28 + noise(p * 4.1 + 9.7) * 0.17;
}
// Thin bright lines where noise passes its middle.
float vein(vec3 p, float thin) {
    return pow(1.0 - abs(noise(p) * 2.0 - 1.0), thin);
}
#ifndef BEND
float depth(vec2 uv) {
    return texture(BlurSampler, uv).r;
}
vec3 place(vec2 uv) {
    vec4 p = Inverse * vec4(uv * 2.0 - 1.0, depth(uv), 1.0);
    return p.xyz / p.w;
}
vec3 ray() {
    vec4 q = Inverse * vec4(texCoord * 2.0 - 1.0, 0.5, 1.0);
    return normalize(q.xyz / q.w);
}
#endif

#ifdef BEND
// First, Second and Look are rings: place, radius, strength. Eye is a black hole in the same way.
// Wave: aspect, colour split, punch, speed lines. Center: inked frame, seconds.
vec2 lens(vec4 c) {
    if (c.w <= 0.001) return vec2(0.0);
    vec2 d = (texCoord - c.xy) * vec2(Wave.x, 1.0);
    float r = length(d), x = (r - c.z) / (0.03 + c.z * 0.20);
    return -d / max(r, 0.001) * exp(-x * x) * c.w * 0.075;
}
void main() {
    vec2 aspect = vec2(Wave.x, 1.0), off = lens(First) + lens(Second) + lens(Look);
    vec2 h = (texCoord - Eye.xy) * aspect;
    float r = length(h), dark = 0.0, halo = 0.0;
    if (Eye.w > 0.001 && Eye.z > 0.001) {
        // Light is pulled around it; close in, nothing comes back.
        float pull = Eye.z * Eye.z / max(r, 0.0005) * exp(-r / (Eye.z * 5.0));
        float turn = 1.6 * exp(-r / (Eye.z * 1.6)), s = sin(turn), c = cos(turn);
        vec2 to = mat2(c, s, -s, c) * h * max(0.0, 1.0 - pull / max(r, 0.0005));
        off += to - h;
        dark = smoothstep(Eye.z * 0.78, Eye.z * 0.70, r);
        float a = atan(h.y, h.x), disc = noise(vec3(a * 2.5 + Center.y * 3.0, r / Eye.z * 9.0, Center.y));
        halo = exp(-pow((r / Eye.z - 0.92) * 6.0, 2.0)) * (0.7 + 0.6 * disc);
        vec2 e = h * vec2(1.0, 4.2);
        halo += exp(-pow((length(e) / Eye.z - 1.55) * 2.4, 2.0)) * (0.35 + disc) * smoothstep(0.55, 1.0, length(e) / Eye.z);
    }
    vec2 uv = texCoord + off / aspect, mid = texCoord - 0.5;
    vec2 split = mid * Wave.y + off / aspect * 0.18;
    vec3 col = vec3(0.0);
    if (Wave.z > 0.001) {
        for (int i = 0; i < 8; i++) {
            vec2 q = uv - mid * Wave.z * float(i) / 8.0;
            col += vec3(texture(InSampler, q + split).r, texture(InSampler, q).g, texture(InSampler, q - split).b) / 8.0;
        }
    } else {
        col = vec3(texture(InSampler, uv + split).r, texture(InSampler, uv).g, texture(InSampler, uv - split).b);
    }
    col += vec3(0.75, 0.88, 1.0) * dot(off, off) * 45.0 * (1.0 - step(0.001, Eye.w));
    col = mix(col, vec3(0.0), dark) + mix(vec3(1.0, 0.45, 0.12), vec3(1.0, 0.93, 0.80), clamp(halo, 0.0, 1.0)) * halo * 1.15 * Eye.w;
    float out_ = length(mid * vec2(1.15, 1.0));
    if (Wave.w > 0.0) {
        float a = atan(mid.y, mid.x) * 28.0, step_ = floor(Center.y * 22.0), lane = floor(a), k = hash2(vec2(lane, step_));
        float line = step(0.72, k) * smoothstep(0.5, 0.1, abs(fract(a) - 0.5)) * smoothstep(0.70 - 0.34 * Wave.w * k, 0.78, out_);
        col += vec3(0.9, 0.96, 1.0) * line * 0.55 * Wave.w;
    }
    if (Center.x != 0.0) {
        float g = dot(col, vec3(0.30, 0.59, 0.11)), a = atan(mid.y, mid.x) * 40.0;
        float ink = smoothstep(0.22, 0.30, g + 0.25 * step(0.6, hash2(vec2(floor(a), floor(Center.y * 30.0)))) * smoothstep(0.25, 0.6, out_));
        col = vec3(Center.x > 0.0 ? 1.0 - ink : ink);
    }
    fragColor = vec4(col, 1.0);
}
#elif defined(UP)
void main() {
    vec2 small = vec2(textureSize(InSampler, 0)), at = texCoord * small - 0.5, base = floor(at), f = at - base;
    bool sky = false;
    if (depth(texCoord) < 0.000001) sky = true;
    vec3 here = place(texCoord), dir = ray();
    float far = sky ? 1.0E5 : length(here), sum = 0.0;
    vec3 look = vec3(0.0);
    // Only take over what lies at the same distance, so outlines stay sharp.
    for (int i = 0; i < 4; i++) {
        vec2 o = vec2(i & 1, i >> 1), q = (base + o + 0.5) / small;
        vec2 w2 = mix(1.0 - f, f, o);
        float d = length(place(q)), w = w2.x * w2.y * (sky ? step(500.0, d) : exp(-abs(d - far) / (0.04 + far * 0.03) * 3.0)) + 0.0001;
        look += texture(InSampler, q).rgb * w;
        sum += w;
    }
    look /= sum;
    float keep = Look.z < 0.5 || sky ? 1.0 : smoothstep(Look.z * 0.45, Look.z * 1.4, far);
    float a = Look.y * mix(0.25, 1.0, keep) * (sky ? Look.w : 1.0);
    if (Wave.x > 0.0) {
        vec3 c = Center.xyz;
        float R = Wave.x, dist = length(dir * far - c), inside = sky ? Center.w : 1.0 - smoothstep(R - 0.04, R + 0.04, dist);
        a *= Wave.y > 0.5 ? 1.0 - inside : inside;
        vec3 over = vec3(0.0);
        // Where the sphere cuts the ground it burns.
        float rim = sky || Wave.y > 0.5 ? 0.0 : exp(-abs(dist - R) * (Wave.z > 0.0 ? 5.0 : 0.9)) * Wave.w;
        over = mix(ShellB.rgb, vec3(1.0), rim * rim * 0.6) * rim;
        if (Wave.z > 0.0) {
            float b = dot(dir, c), h = b * b - dot(c, c) + R * R;
            if (h > 0.0) {
                h = sqrt(h);
                bool within = length(c) < R;
                for (int i = 0; i < 2; i++) {
                    float t = i == 0 ? b + h : b - h;
                    if (t < 0.05 || t > far) continue;
                    vec3 s = (dir * t - c) / R;
                    float side = pow(1.0 - abs(dot(s, dir)), 2.5), flow = noise(s * 4.0 + vec3(0.0, Look.x * 0.25, 0.0));
                    float line = vein(s * 5.0 + flow * 1.2 + vec3(0.0, Look.x * 0.12, 0.0), 14.0);
                    float star = smoothstep(0.985, 1.0, hash(floor(s * 70.0))) * (0.5 + 0.5 * sin(Look.x * 3.0 + s.x * 40.0));
                    vec3 lit = mix(ShellA.rgb, ShellB.rgb, 0.5 + 0.5 * s.y);
                    float wall = Wave.z * (within ? 1.0 : 0.45 + 0.4 * side);
                    look = mix(look, lit * (0.03 + 0.10 * flow) + star, a > 0.0 ? wall / max(wall + a * (1.0 - wall), 0.001) : 1.0);
                    a = wall + a * (1.0 - wall);
                    over = over * (1.0 - wall) + lit * (line * 0.7 + side * (within ? 0.0 : 0.9)) * (0.35 + 0.65 * Wave.z);
                }
            }
        }
        // Already multiplied; the pipeline adds it on top.
        fragColor = vec4(look * a + over, a);
        return;
    }
    fragColor = vec4(look * a, a);
}
#else
#if defined(PAINT)
// Oil paint: the calmest of four neighbourhoods wins, which leaves flat strokes with hard borders.
vec3 paint(vec2 uv) {
    vec2 px = 1.6 / vec2(textureSize(InSampler, 0)).yy * vec2(float(textureSize(InSampler, 0).y) / float(textureSize(InSampler, 0).x), 1.0) * float(textureSize(InSampler, 0).y) / 540.0;
    vec3 best = vec3(0.0);
    float least = 9.0;
    for (int k = 0; k < 4; k++) {
        vec2 way = vec2(k & 1, k >> 1) * 2.0 - 1.0;
        vec3 m = vec3(0.0), v = vec3(0.0);
        for (int i = 0; i < 9; i++) {
            vec3 c = texture(InSampler, uv + way * vec2(i % 3, i / 3) * px * 1.5).rgb;
            m += c;
            v += c * c;
        }
        m /= 9.0;
        v = abs(v / 9.0 - m * m);
        float s = v.r + v.g + v.b;
        if (s < least) {
            least = s;
            best = m;
        }
    }
    return best;
}
#endif
#if defined(SPACE) || defined(VOID)
float stars(vec3 d, float size) {
    vec3 q = d * size, id = floor(q), f = fract(q) - 0.5;
    float k = hash(id);
    return step(0.965, k) * smoothstep(0.35, 0.0, length(f)) * (0.55 + 0.45 * sin(Look.x * 2.0 + k * 900.0));
}
vec3 space(vec3 d) {
    float a = cloud(d * 2.2 + Look.x * 0.010), b = noise(d * 4.5 + a * 2.0 + 3.0);
    vec3 c = vec3(0.004, 0.006, 0.014) + First.rgb * pow(a, 3.2) * 1.7 + Second.rgb * pow(a * b * 1.7, 3.0) * 1.5;
    return c + stars(d, 46.0) + stars(d + 3.0, 90.0) * 0.6;
}
#endif

void main() {
    vec3 own = texture(InSampler, texCoord).rgb, col = own, v = ray();
    float t = Look.x, grey = dot(own, vec3(0.30, 0.59, 0.11));
    bool sky = false;
    if (depth(texCoord) < 0.000001) sky = true;
    // Nothing to work out where the sphere does not reach.
    if (Wave.x > 0.0) {
        float reach = sky ? (Center.w > 0.0 ? Wave.x : 1.0E5) : length(place(texCoord) - Center.xyz);
        if (Wave.y > 0.5 ? reach < Wave.x - 0.5 : reach > Wave.x + 0.5) {
            fragColor = vec4(own, 1.0);
            return;
        }
    }
    if (sky) {
#if defined(DEEP)
        col = mix(vec3(grey), own, 0.7) * mix(vec3(1.0), First.rgb * 1.3, 0.35);
#elif defined(SPACE)
        col = space(v);
#elif defined(VOID)
        col = vec3(0.0) + stars(v, 60.0) * 0.8 + First.rgb * exp(-abs(v.y) * 14.0) * 0.22;
#elif defined(ECLIPSE)
        // A black sun low over the horizon.
        vec3 s = normalize(vec3(0.30, 0.30, 0.90));
        float a = acos(clamp(dot(v, s), -1.0, 1.0)), ring = exp(-abs(a - 0.13) * 55.0), ray_ = noise(vec3(atan(dot(v, vec3(0.95, 0.0, -0.32)), v.y - s.y) * 4.0, t * 0.15, 0.0));
        col = mix(Second.rgb * 0.55, vec3(0.05, 0.0, 0.01), smoothstep(-0.05, 0.55, v.y)) + First.rgb * exp(-a * 3.2) * 0.75;
        col += (ring * 2.0 + exp(-max(a - 0.13, 0.0) * 9.0) * ray_ * 0.9) * vec3(1.0, 0.72, 0.5) * step(0.128, a);
        col *= smoothstep(0.122, 0.130, a);
#elif defined(ALIEN)
        float a = cloud(vec3(v.xz / (abs(v.y) + 0.25) * 1.2, t * 0.03));
        col = mix(vec3(0.0, 0.03, 0.05), First.rgb * 0.5, pow(a, 2.2) * smoothstep(0.0, 0.5, v.y)) + Second.rgb * 0.10 * exp(-abs(v.y) * 6.0) + smoothstep(0.992, 1.0, hash(floor(v * 90.0))) * 0.8;
#elif defined(CHROME)
        col = mix(Second.rgb * 0.62, vec3(0.03, 0.035, 0.05), smoothstep(0.0, 0.55, v.y)) + First.rgb * pow(cloud(vec3(v.xz * 2.0 / (abs(v.y) + 0.35), t * 0.04)), 4.0) * 0.7;
#elif defined(PRISM)
        float a = cloud(v * 1.6 + t * 0.02);
        col = 0.55 + 0.45 * cos(6.2832 * (v.y * 0.7 + a * 0.9 + vec3(0.0, 0.30, 0.62)));
        col = mix(mix(vec3(0.62, 0.70, 0.86), vec3(0.10, 0.12, 0.24), smoothstep(0.0, 0.7, v.y)), col, 0.45 * smoothstep(0.30, 0.75, a));
#elif defined(CORE)
        col = mix(Second.rgb * 0.50, vec3(0.03, 0.01, 0.01), smoothstep(-0.1, 0.5, v.y + cloud(v * 2.0 + vec3(0.0, -t * 0.05, 0.0)) * 0.35));
#elif defined(ICE)
        float a = noise(vec3(v.x * 5.0 / (abs(v.y) + 0.3), t * 0.10, v.z * 2.0));
        col = mix(vec3(0.55, 0.75, 0.92), vec3(0.03, 0.09, 0.20), smoothstep(0.0, 0.6, v.y)) + mix(First.rgb, Second.rgb, a) * pow(a, 4.0) * smoothstep(0.05, 0.4, v.y) * 0.8;
#elif defined(PAINT)
        // Starry night.
        float field = noise(v * vec3(3.2, 5.5, 3.2) + vec3(t * 0.02, 0.0, 0.0)) + 0.4 * noise(v * 8.0 + 4.0), lane = field * 20.0 - t * 0.25, id = floor(lane), pick = hash2(vec2(id, 1.0));
        col = mix(vec3(0.30, 0.50, 0.78), vec3(0.05, 0.12, 0.38), smoothstep(0.0, 0.65, v.y)) * (0.70 + 0.65 * pick);
        col = mix(col, Second.rgb * 1.25, step(0.72, pick) * 0.6) * (1.12 - 0.45 * smoothstep(0.5, 1.0, abs(fract(lane) - 0.5) * 2.0));
        vec3 g = v * 5.0, c = floor(g);
        float k = hash(c + 2.0), d = length(fract(g) - 0.5);
        if (k > 0.80) col = mix(col, mix(First.rgb, vec3(1.0, 0.95, 0.75), smoothstep(0.16, 0.05, d)) * (0.75 + 0.35 * sin(d * 60.0 - t * 2.0)), smoothstep(0.48, 0.12, d));
#else
        col = First.rgb * 0.05 + First.rgb * (1.0 - smoothstep(0.0, 0.06, abs(fract(v.y * 12.0) - 0.5))) * 0.12;
#endif
        fragColor = vec4(col, 1.0);
        return;
    }
    vec2 px = 1.0 / vec2(textureSize(BlurSampler, 0));
    vec3 p = place(texCoord), w = p + Eye.xyz;
    float far = length(p);
    vec3 r = place(texCoord + vec2(px.x, 0.0)) - p, l = p - place(texCoord - vec2(px.x, 0.0));
    vec3 u = place(texCoord + vec2(0.0, px.y)) - p, d = p - place(texCoord - vec2(0.0, px.y));
    vec3 n = normalize(cross(dot(r, r) < dot(l, l) ? r : l, dot(u, u) < dot(d, d) ? u : d));
    if (dot(n, p) > 0.0) n = -n;
    float edge = smoothstep(0.6, 1.6, max(abs(length(r) - length(l)), abs(length(u) - length(d))) / (0.02 + far * 0.03));
    float top = smoothstep(0.55, 0.9, n.y), fade = exp(-far * 0.018), side = pow(1.0 - max(dot(n, -v), 0.0), 3.0);
    // The game's light without the pixels of its textures.
    float soft = 0.0;
    for (int i = 0; i < 4; i++) soft += dot(texture(InSampler, texCoord + (vec2(i & 1, i >> 1) - 0.5) * 9.0 / (1.0 + far * 0.25) / vec2(textureSize(InSampler, 0)) * float(textureSize(InSampler, 0).y) / 540.0).rgb, vec3(0.075, 0.147, 0.028));
    float lamp = 0.25 + 1.5 * soft;
    vec3 tint = mix(First.rgb, Second.rgb, 0.5 + 0.5 * sin(w.x * 0.10 + w.z * 0.07 + t * 0.35));

#if defined(DEEP)
    // The sea floor: light breaking on the surface far above.
    vec3 q = vec3(w.x, t * 0.55, w.z) * vec3(0.75, 1.0, 0.75) + n * 0.4;
    float a = 1.0 - abs(noise(q) * 2.0 - 1.0), b = 1.0 - abs(noise(q * 1.9 + 4.0) * 2.0 - 1.0), caustic = pow(a * 0.65 + b * 0.35, 7.0);
    vec3 water = mix(First.rgb, Second.rgb, 0.4) * vec3(0.35, 0.55, 0.75);
    col = own * vec3(0.42, 0.74, 0.92) + Second.rgb * caustic * (0.25 + 0.75 * max(n.y, 0.0)) * 0.85;
    col = mix(water * (0.35 + 0.25 * noise(w * 0.15 + t * 0.2)), col, exp(-far * 0.035));
#elif defined(ALIEN)
    // A living world at night: roots of light grow over everything, and a pulse runs through them.
    vec3 q = w * 0.42 + (noise(w * 0.5) - 0.5) * 1.8;
    float big = vein(q, 18.0), fine = vein(q * 2.6 + 4.0, 14.0), pulse = pow(0.5 + 0.5 * sin(far * 0.45 - t * 2.4 + noise(w * 0.3) * 5.0), 6.0);
    float moss = smoothstep(0.35, 0.75, noise(w * 0.30 + 7.0)), glowing = pow(noise(w * 0.8 + vec3(0.0, t * 0.15, 0.0)), 3.0);
    vec3 skin = mix(vec3(0.008, 0.030, 0.050), vec3(0.015, 0.085, 0.090), moss) * (0.45 + lamp) * (0.65 + 0.35 * n.y);
    col = skin + mix(First.rgb, Second.rgb, moss) * (big * (0.40 + 1.6 * pulse) + vein(q, 4.0) * 0.10 * (0.4 + pulse)) * fade;
    col += First.rgb * fine * 0.22 * moss * fade + Second.rgb * (glowing * 0.35 + side * 0.40) * fade;
    col = mix(vec3(0.0, 0.050, 0.080), col, exp(-far * 0.026));
#elif defined(CHROME)
    // Poured metal that mirrors a dark studio with one long lamp and a bright horizon.
    vec3 q = w * 0.38, wob = vec3(noise(q + t * 0.10), noise(q + 9.0 - t * 0.08), noise(q + 21.0 + t * 0.07)) - 0.5;
    wob += 0.35 * (vec3(noise(q * 3.0 + 3.0), noise(q * 3.0 + 14.0), noise(q * 3.0 + 31.0)) - 0.5);
    vec3 b = normalize(n + wob * 0.42), m = reflect(v, b);
    float horizon = exp(-abs(m.y - 0.04) * 5.0), above = smoothstep(0.0, 1.0, m.y), strip = smoothstep(0.10, 0.02, abs(m.x * 0.8 + m.y * 0.6 - 0.42)), under = smoothstep(0.0, -0.9, m.y);
    vec3 cold = mix(First.rgb, Second.rgb, above);
    col = vec3(0.020, 0.024, 0.032) + cold * (horizon * 0.85 + above * 0.20 + under * 0.16) + strip * vec3(0.95, 0.98, 1.0) * 0.75;
    col = col * (0.50 + 0.70 * min(lamp, 1.2)) + cold * side * 0.25;
    col = mix(Second.rgb * 0.62, col, exp(-far * 0.014));
#elif defined(PRISM)
    // Smoked crystal; the colours only wake up where light grazes it.
    vec3 wob = vec3(noise(w * 0.5), noise(w * 0.5 + 9.0), noise(w * 0.5 + 17.0)) - 0.5, b = normalize(n + wob * 0.45), m = reflect(v, b);
    float face = max(dot(b, -v), 0.0), film = face * 1.1 + cloud(w * 0.16 + t * 0.03) * 1.1 + far * 0.01;
    vec3 rainbow = 0.58 + 0.42 * cos(6.2832 * (film + vec3(0.0, 0.30, 0.62)));
    float graze = pow(1.0 - face, 2.2), glint = pow(max(dot(m, normalize(vec3(0.35, 0.55, 0.75))), 0.0), 50.0), bright = smoothstep(-0.1, 0.9, m.y);
    float facet = vein(w * 0.45 + wob, 30.0);
    col = vec3(0.035, 0.045, 0.075) * (0.6 + lamp) + rainbow * (0.10 + 0.95 * graze) * (0.35 + 0.65 * min(lamp, 1.0)) + Second.rgb * bright * 0.16;
    col += rainbow.gbr * facet * 0.55 * fade + glint * 1.1 + edge * 0.35 * rainbow * fade;
    col = mix(vec3(0.62, 0.70, 0.86), col, exp(-far * 0.013));
#elif defined(CORE)
    // Black glass over a river of fire: the crust breaks along bright cracks.
    vec3 q = w * 0.36;
    float warp = noise(q * 1.3 + t * 0.04), plates = abs(noise(q + warp * 0.9) * 2.0 - 1.0), small = abs(noise(q * 2.9 + 7.0 + warp) * 2.0 - 1.0);
    float pool = smoothstep(0.62, 0.80, noise(q * 0.45 + 3.0)) * top, breath = 0.75 + 0.35 * sin(t * 0.9 + warp * 8.0);
    float crack = pow(1.0 - plates, 13.0) + 0.45 * pow(1.0 - small, 16.0) * smoothstep(0.5, 0.0, plates), heat = pow(1.0 - plates, 3.5);
    float flow = cloud(q * 1.6 + vec3(t * 0.12, 0.0, t * 0.09) + warp);
    vec3 fire = mix(First.rgb * 0.85, Second.rgb * 1.25, smoothstep(0.35, 0.65, flow)) + pow(flow, 6.0) * 1.5;
    float shine = pow(max(dot(reflect(v, normalize(n + (small - 0.5) * 0.25)), normalize(vec3(0.3, 0.35, 0.85))), 0.0), 16.0);
    col = vec3(0.020, 0.015, 0.017) * (0.5 + lamp) + First.rgb * heat * 0.22 * breath + shine * vec3(1.0, 0.50, 0.28) * 0.45;
    col = mix(col, fire, clamp(crack * breath * 1.2 + pool, 0.0, 1.0)) + First.rgb * side * 0.18;
    col = mix(vec3(0.20, 0.045, 0.015), col, exp(-far * 0.022));
#elif defined(ICE)
    // Deep ice: cracks at three depths move against each other as you walk past.
    vec3 in_ = v - n * dot(v, n);
    float c0 = vein(w * 0.8, 26.0), c1 = vein((w + in_ * 0.35) * 0.6 + 5.0, 20.0), c2 = vein((w + in_ * 0.9) * 0.42 + 11.0, 13.0);
    float body = cloud((w + in_ * 0.6) * 0.5), glint = smoothstep(0.985, 1.0, hash(floor(w * 22.0) + floor(t * 2.0))) * top;
    col = mix(vec3(0.02, 0.10, 0.22), vec3(0.28, 0.66, 0.86), body * 0.75 + 0.25 * n.y) * (0.40 + 0.85 * lamp);
    col += vec3(0.80, 0.95, 1.0) * (c0 * 0.50 + c1 * 0.30 + c2 * 0.18) + Second.rgb * side * 0.75 + glint;
    float shine = pow(max(dot(reflect(v, n), normalize(vec3(0.4, 0.7, 0.3))), 0.0), 24.0);
    col = mix(vec3(0.50, 0.70, 0.88), col + shine * 0.8, exp(-far * 0.016));
#elif defined(SPACE)
    // Everything is black glass in open space: it mirrors the stars, and only rims and a slow wave of light show where it is.
    vec3 m = reflect(v, normalize(n + (vec3(noise(w * 0.7), noise(w * 0.7 + 9.0), noise(w * 0.7 + 21.0)) - 0.5) * 0.10));
    col = space(m) * (0.35 + 0.75 * pow(1.0 - max(dot(n, -v), 0.0), 1.2));
    vec3 g = abs(fract(w * 0.25) - 0.5) * step(abs(n), vec3(0.5));
    float grid = smoothstep(0.488, 0.499, max(g.x, max(g.y, g.z))) * exp(-far * 0.06), wave = pow(0.5 + 0.5 * sin(far * 0.30 - t * 1.6), 10.0);
    col += tint * (side * 0.35 + edge * 0.9 * fade + grid * (0.22 + 0.9 * wave) + wave * 0.05 * fade);
#elif defined(VOID)
    // Nothing left but edges, and light that runs through the cracks.
    float beat = pow(0.5 + 0.5 * sin(far * 0.32 - t * 2.0), 9.0), line = vein(w * 0.42 + noise(w * 0.6) * 0.9, 30.0);
    col = vec3(0.008) * lamp + First.rgb * (edge * 0.95 + side * 0.22) * fade + mix(First.rgb, Second.rgb, 0.35 + 0.65 * beat) * line * (0.10 + 1.6 * beat) * fade;
    col += Second.rgb * beat * 0.025 * fade;
#elif defined(ECLIPSE)
    // Black shapes against the last light of a dead sun.
    vec3 s = normalize(vec3(0.30, 0.30, 0.90));
    float back = pow(max(dot(v, s), 0.0), 4.0), lit = pow(max(dot(n, s), 0.0), 1.3), rough = noise(w * 2.5) * 0.7 + noise(w * 7.0) * 0.3;
    float skim = pow(max(dot(reflect(v, normalize(n + (rough - 0.5) * 0.5)), s), 0.0), 9.0);
    float drift = cloud(vec3(w.xz * 0.12, w.y * 0.30).xzy + vec3(t * 0.06, 0.0, t * 0.03)), low = exp(-max(w.y - Eye.y + 2.5, 0.0) * 0.28), haze = (1.0 - exp(-far * 0.045)) * (0.25 + 0.75 * low * smoothstep(0.25, 0.75, drift));
    col = vec3(0.030, 0.010, 0.014) * (0.4 + lamp) * (0.6 + 0.6 * rough) + First.rgb * lit * 0.30 * lamp + mix(First.rgb, vec3(1.0, 0.75, 0.5), 0.5) * skim * 1.1;
    col += First.rgb * edge * (0.15 + 0.8 * back);
    col = mix(col, mix(Second.rgb * 0.40, First.rgb * 1.0 + 0.08, back), haze);
#elif defined(PAINT)
    // Thick strokes that swirl over everything, the way van Gogh would have it.
    col = paint(texCoord);
    float field = noise(w * 0.33 + n * 3.0) * 1.0 + 0.35 * noise(w * 0.9 + 5.0), lane = field * 26.0, id = floor(lane), ridge = abs(fract(lane) - 0.5) * 2.0;
    float near = exp(-far * 0.03), pick = hash2(vec2(id, 3.0)), g = dot(col, vec3(0.30, 0.59, 0.11)), broken = noise(w * 1.6 + id * 7.0);
    col = mix(vec3(g), col, 1.75) * (0.95 + (pick - 0.5) * 0.55 * near);
    col = mix(col, (pick > 0.55 ? First.rgb : Second.rgb) * (0.35 + g), step(0.62, broken) * 0.38 * near);
    col *= 1.10 - 0.42 * smoothstep(0.55, 1.0, ridge) * near;
    col += 0.14 * smoothstep(0.35, 0.0, abs(ridge - 0.35)) * near * (0.4 + g);
#else
    // The world as a cloud of points, read out by a plane of light.
    vec3 g = fract(w * 4.0 - n * 0.02) - 0.5, a = abs(n);
    vec2 q = a.x > 0.5 ? g.yz : a.y > 0.5 ? g.xz : g.xy;
    float dots = smoothstep(0.36, 0.20, length(q)) * smoothstep(34.0, 10.0, far) + smoothstep(10.0, 34.0, far) * 0.35;
    float plane = exp(-abs(mod(w.y + t * 2.2, 14.0) - 7.0) * 2.5), band = 0.5 + 0.5 * sin(w.y * 1.6 - t * 1.5);
    col = First.rgb * 0.025 + mix(First.rgb, Second.rgb, band) * dots * (lamp * 0.75 + 0.06) + mix(First.rgb, Second.rgb, 0.6) * (edge * 0.9 * fade + side * 0.5 + plane * 0.6);
#endif
    fragColor = vec4(col, 1.0);
}
#endif
#endif
