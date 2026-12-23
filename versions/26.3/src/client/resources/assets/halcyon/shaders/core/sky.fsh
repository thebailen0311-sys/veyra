#version 330
#extension GL_ARB_separate_shader_objects : require

// Whole skies, computed per direction. The slow part runs at half size; stars are added at full size.

#ifdef FINISH
uniform sampler2D InSampler;
uniform sampler2D BlurSampler;
#endif

layout(std140) uniform SkyInfo {
    mat4 Inverse;
    vec4 First;
    vec4 Second;
    vec4 Look; // seconds, brightness, stars, turn
    vec4 Haze; // colour of far terrain, share of the sky being faded out
};

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

float hash(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.x + p.y) * p.z);
}
vec3 hash3(vec3 p) {
    p = fract(p * vec3(0.1031, 0.1030, 0.0973));
    p += dot(p, p.yxz + 33.33);
    return fract((p.xxy + p.yxx) * p.zyx);
}
float noise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    // hash() for all eight corners at once; they share their coordinates.
    vec3 a = fract(i * vec3(0.1031, 0.1030, 0.0973)), b = fract((i + 1.0) * vec3(0.1031, 0.1030, 0.0973));
    vec4 u = vec4(a.x, b.x, a.x, b.x), v = vec4(a.y, a.y, b.y, b.y), both = u * (v + 33.33) + v * (u + 33.33);
    vec4 low = both + a.z * (a.z + 33.33), high = both + b.z * (b.z + 33.33);
    vec4 c = mix(fract((u + low + v + low) * (a.z + low)), fract((u + high + v + high) * (b.z + high)), f.z);
    vec2 e = mix(c.xy, c.zw, f.y);
    return mix(e.x, e.y, f.x);
}
const mat3 SPIN = mat3(0.0, 0.8, 0.6, -0.8, 0.36, -0.48, -0.6, -0.48, 0.64);
float fbm(vec3 p, int n) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < n; i++) {
        v += a * noise(p);
        p = SPIN * p * 2.03 + 1.7;
        a *= 0.5;
    }
    return v;
}
vec3 direction() {
    vec4 far = Inverse * vec4(texCoord * 2.0 - 1.0, 0.0, 1.0);
    vec3 d = normalize(far.xyz / far.w);
    float s = sin(Look.w), c = cos(Look.w);
    return vec3(c * d.x - s * d.z, d.y, s * d.x + c * d.z);
}
vec3 stars(vec3 d, float scale, float amount, float size) {
    vec3 p = d * scale, cell = floor(p), h = hash3(cell);
    if (h.x > amount) return vec3(0.0);
    vec3 at = cell + 0.25 + 0.5 * hash3(cell + 7.7);
    float r = length(cross(at, d)), px = max(length(fwidth(p)), 0.02);
    float glow = smoothstep(max(size, px), 0.0, r) * min(1.0, size * size / (px * px) + 0.25);
    float twinkle = 0.75 + 0.25 * sin(Look.x * (1.0 + 3.0 * h.y) + h.z * 40.0);
    vec3 warm = mix(vec3(0.68, 0.79, 1.0), vec3(1.0, 0.86, 0.70), h.y);
    return warm * glow * twinkle * (0.25 + 1.6 * pow(h.z, 5.0));
}

#ifdef NEBULA
vec4 sky(vec3 d) {
    vec3 p = d * 1.9;
    float t = Look.x * 0.022;
    vec3 q = vec3(fbm(p + t, 4), fbm(p + vec3(5.2, 1.3, 2.8), 4), fbm(p + vec3(1.7, 9.2, 4.1) - t, 4));
    float gas = fbm(p * 1.25 + q * 2.3, 6);
    vec3 deep = mix(vec3(0.006, 0.008, 0.020), First.rgb * 0.07, 0.5);
    // Empty space: whatever the finer layers say, no gas is left here.
    if (gas < 0.31) return vec4(deep, 1.0);
    float fine = fbm(p * 3.4 + q * 3.1 + 11.0, 5);
    float mass = smoothstep(0.36, 0.78, gas + 0.10 * (fine - 0.5));
    if (mass <= 0.0) return vec4(deep, 1.0);
    float dust = smoothstep(0.44, 0.66, fbm(p * 2.2 + q * 1.5 + 21.0, 5));
    vec3 body = mix(First.rgb, Second.rgb, smoothstep(0.38, 0.64, q.y + 0.12 * (fine - 0.5)));
    vec3 col = deep + body * mass * (0.22 + 0.85 * fine * fine * 2.0);
    // Hot cores where the gas is thickest, dark lanes of dust in front.
    col += mix(body, vec3(1.0, 0.93, 0.86), 0.65) * pow(mass * fine * 1.5, 4.0) * 1.1;
    col *= 1.0 - 0.72 * dust * smoothstep(0.15, 0.8, mass);
    return vec4(col, 1.0 - 0.75 * mass * (0.4 + dust * 0.6));
}
#endif
#ifdef GALAXY
vec4 sky(vec3 d) {
    vec3 axis = normalize(vec3(0.42, 0.55, -0.72)), core = normalize(cross(axis, vec3(0.2, 1.0, 0.1)));
    float lat = dot(d, axis), lon = max(0.0, dot(d, core));
    float warp = fbm(d * 3.0 + Look.x * 0.010, 5) - 0.5;
    float band = exp(-pow((lat + warp * 0.16) * (3.9 - 1.5 * lon * lon), 2.0));
    // Away from the band neither its clouds nor its dust lanes can be seen, so they are not worked out.
    float dark = exp(-pow((lat + warp * 0.25) * 9.0, 2.0)), lane = 0.0;
    if (dark > 0.0005) lane = smoothstep(0.40, 0.68, fbm(d * vec3(5.0) + vec3(warp * 3.4) + 8.0, 6)) * dark;
    vec3 col = mix(vec3(0.008, 0.012, 0.028), First.rgb * 0.06, 0.4);
    vec3 dustlight = mix(mix(vec3(0.42, 0.50, 0.72), First.rgb, 0.35), mix(vec3(1.0, 0.80, 0.58), Second.rgb, 0.25), pow(lon, 3.0));
    if (band > 0.00002) {
        float cloud = fbm(d * 6.0 + warp * 2.0 - Look.x * 0.016, 6);
        col += dustlight * band * (0.10 + 0.95 * cloud * cloud * 1.9) * (0.55 + 1.3 * pow(lon, 4.0));
        col += Second.rgb * pow(max(0.0, fbm(d * 9.0 + 3.0, 4) - 0.52), 1.5) * band * 2.2;
    }
    col *= 1.0 - 0.86 * lane;
    return vec4(col, 1.0 - 0.8 * lane);
}
#endif
#ifdef AURORA
vec4 sky(vec3 d) {
    float up = max(d.y, 0.0);
    vec3 col = mix(vec3(0.020, 0.045, 0.075), vec3(0.004, 0.008, 0.024), pow(up, 0.45));
    vec3 light = vec3(0.0);
    if (d.y > 0.02) {
        float grain = hash(vec3(gl_FragCoord.xy, 1.0));
        // Walks up through the curtain: green near the foot, the second colour toward the top.
        for (int i = 0; i < 26; i++) {
            float h = (float(i) + grain) / 26.0;
            vec2 p = d.xz * (1.0 + h * 1.05) / (d.y + 0.13);
            float slow = Look.x * 0.085;
            vec2 bend = vec2(noise(vec3(p * 0.55, slow)), noise(vec3(p.yx * 0.55 + 9.0, slow))) * 2.6;
            float fold = noise(vec3(p * 0.62 + bend, slow * 1.4));
            // Between two curtains there is nothing to light.
            float curtain = max(0.0, 1.0 - abs(fold - 0.5) * 7.5);
            if (curtain <= 0.0) continue;
            curtain *= curtain;
            float rays = 0.45 + 0.55 * noise(vec3((p + bend) * 7.0, slow * 5.0));
            light += mix(First.rgb, Second.rgb, smoothstep(0.12, 0.8, h)) * curtain * rays * exp(-h * 2.6) * smoothstep(0.0, 0.06, h);
        }
        light *= 0.17 * smoothstep(0.02, 0.22, d.y);
    }
    return vec4(col + light, 1.0);
}
#endif
#ifdef SUNSET
vec4 sky(vec3 d) {
    vec3 sun = normalize(vec3(0.75, 0.10, -0.5));
    float up = d.y, near = max(0.0, dot(d, sun));
    vec3 col = mix(mix(Second.rgb, vec3(1.0, 0.74, 0.46), 0.45), mix(First.rgb, vec3(0.44, 0.24, 0.42), 0.4), smoothstep(-0.02, 0.28, up));
    col = mix(col, mix(vec3(0.05, 0.07, 0.17), First.rgb * 0.3, 0.35), smoothstep(0.10, 0.85, up));
    col += vec3(1.0, 0.62, 0.32) * (pow(near, 7.0) * 0.34 + pow(near, 60.0) * 0.5) + vec3(1.0, 0.92, 0.78) * smoothstep(0.9991, 0.9995, near) * 2.0;
    float cover = 0.0;
    if (up > 0.005) {
        vec2 p = d.xz / (up + 0.16);
        vec3 at = vec3(p * 1.15 + Look.x * 0.018, Look.x * 0.018);
        float swell = fbm(at * 1.7, 3) * 0.9, soft = fbm(at + swell, 6);
        cover = smoothstep(0.46, 0.72, soft) * smoothstep(0.0, 0.10, up);
        if (cover > 0.0) {
        float toward = fbm(at + vec3(sun.xz * 0.16, 0.0) + swell, 5);
        // Lit from below and from the side the sun is on.
        float lit = clamp(0.55 + (soft - toward) * 5.0, 0.0, 1.0);
        vec3 shade = mix(vec3(0.20, 0.13, 0.25), First.rgb * 0.35, 0.3), bright = mix(vec3(1.0, 0.60, 0.42), Second.rgb, 0.4);
        vec3 c = mix(shade, bright * (0.9 + 0.8 * pow(near, 3.0)), lit * (0.45 + 0.55 * near));
        col = mix(col, c, cover * 0.92);
        }
    }
    return vec4(col, (1.0 - cover) * smoothstep(0.25, 0.7, up) * 0.6);
}
#endif
#ifdef MOON
vec4 sky(vec3 d) {
    vec3 m = normalize(vec3(-0.45, 0.42, 0.75)), side = normalize(cross(m, vec3(0, 1, 0))), top = cross(side, m);
    vec2 uv = vec2(dot(d, side), dot(d, top)) / 0.23;
    float r = length(uv), front = step(0.0, dot(d, m));
    vec3 col = mix(First.rgb * 0.16 + vec3(0.012, 0.006, 0.014), vec3(0.006, 0.006, 0.014), smoothstep(0.0, 0.75, d.y));
    float disc = smoothstep(1.0, 0.985, r) * front;
    if (disc > 0.0) {
        vec3 n = vec3(uv, sqrt(max(0.0, 1.0 - r * r)));
        float seas = smoothstep(0.40, 0.64, fbm(n * 1.9 + 3.0, 5)), rough = fbm(n * 9.0, 5);
        float pits = 0.0;
        for (int i = 0; i < 3; i++) {
            float k = 4.0 + float(i) * 5.0;
            vec3 c = floor(n * k), h = hash3(c + 3.0);
            float e = length(fract(n * k) - 0.3 - 0.4 * h) / (0.16 + 0.16 * h.x);
            pits += (smoothstep(1.0, 0.86, e) * 0.5 - smoothstep(0.22, 0.0, abs(e - 1.0)) * 0.5) / (1.0 + float(i));
        }
        float light = clamp(dot(n, normalize(vec3(0.45, 0.35, 0.8))), 0.0, 1.0);
        vec3 rock = mix(mix(Second.rgb, vec3(0.90, 0.80, 0.72), 0.45), First.rgb * 0.5, seas * 0.72) * (0.62 + 0.62 * rough - pits * 0.42);
        col = mix(col, rock * (0.10 + 1.05 * pow(light, 0.75)), disc);
    }
    float halo = exp(-max(0.0, r - 1.0) * 1.7) * front;
    col += Second.rgb * halo * (1.0 - disc) * 0.24;
    float veil = 0.0;
    if (d.y > 0.0) {
        vec3 p = vec3(d.xz / (d.y + 0.22) * 1.1 + Look.x * 0.022, 2.0);
        veil = smoothstep(0.44, 0.78, fbm(p + fbm(p * 2.0, 3), 6)) * smoothstep(0.0, 0.12, d.y);
        col = mix(col, Second.rgb * (0.05 + 0.40 * halo) + First.rgb * 0.05, veil * 0.8);
    }
    return vec4(col, (1.0 - disc) * (1.0 - veil) * 0.8);
}
#endif
#ifdef HOLE
vec4 sky(vec3 d) {
    vec3 c = normalize(vec3(0.5, 0.42, -0.75)), side = normalize(cross(c, vec3(0.25, 1, 0))), top = cross(side, c);
    vec2 uv = vec2(dot(d, side), dot(d, top)) / 0.15;
    float r = length(uv), front = step(0.0, dot(d, c));
    // Light passing close by is bent around the shadow.
    vec3 bent = normalize(d + (side * uv.x + top * uv.y) / max(r, 0.2) * -0.16 / max(r * r, 0.35) * front);
    vec3 q = bent * 2.2 + Look.x * 0.012, col = vec3(0.004, 0.005, 0.012);
    float shadow = smoothstep(1.08, 1.02, r) * front;
    // Nothing behind the shadow gets through it.
    float gas = shadow < 1.0 ? fbm(q + fbm(q * 1.6, 4) * 1.4, 6) : 0.0;
    if (gas > 0.38) col += mix(First.rgb, Second.rgb, fbm(q * 1.4 + 4.0, 3)) * pow(smoothstep(0.38, 0.85, gas), 1.6) * 0.30;
    if (front > 0.0 && r < 8.0) {
        float ring = 0.0;
        vec3 fire = vec3(0.0);
        // The disc seen nearly edge on, and the far half of it lifted over and under the shadow.
        for (int i = 0; i < 2; i++) {
            float flat_ = i == 0 ? 5.2 : 1.06;
            vec2 e = vec2(uv.x, uv.y * flat_);
            float rr = length(e), a = atan(e.y, e.x);
            float span = i == 0 ? smoothstep(1.5, 1.9, rr) * smoothstep(5.6, 2.2, rr) : smoothstep(1.06, 1.16, rr) * smoothstep(1.75, 1.18, rr);
            if (span <= 0.0) continue;
            float swirl = fbm(vec3(cos(a - Look.x * 1.1 / rr) * rr * 1.3, sin(a - Look.x * 1.1 / rr) * rr * 1.3, rr * 3.4), 5);
            float beam = pow(1.0 - 0.52 * clamp(uv.x / 3.5, -1.0, 1.0), 2.2);
            vec3 heat = mix(mix(vec3(1.0, 0.94, 0.84), Second.rgb, smoothstep(1.4, 3.0, rr)), First.rgb, smoothstep(2.6, 5.2, rr));
            fire += heat * span * (0.25 + 1.5 * swirl * swirl * 1.7) * beam * (i == 0 ? 1.0 : 0.62);
            if (i == 0) ring = span * step(uv.y, 0.12);
        }
        col *= 1.0 - shadow;
        col += fire * (1.0 - shadow * (1.0 - ring));
        col += vec3(1.0, 0.9, 0.78) * exp(-abs(r - 1.09) * 38.0) * 0.8;
        return vec4(col, (1.0 - shadow) * smoothstep(1.2, 3.0, r));
    }
    return vec4(col, 1.0);
}
#endif

void main() {
    vec3 d = direction();
    // Ground covers this part almost always; plain haze is all it needs.
    if (d.y < -0.16) {
#ifdef FINISH
        fragColor = vec4(Haze.rgb, 1.0);
#else
        fragColor = vec4(0.0);
#endif
        return;
    }
#ifdef FINISH
    vec4 base = texture(InSampler, texCoord);
    if (Haze.a > 0.001) base = mix(base, texture(BlurSampler, texCoord), Haze.a);
    vec3 col = base.rgb * base.rgb;
    float open = base.a * Look.z * smoothstep(-0.12, 0.10, d.y);
    if (open > 0.01) col += (stars(d, 64.0, 0.10, 0.11) * 1.5 + stars(d, 130.0, 0.16, 0.13) * 0.8 + stars(d, 240.0, 0.22, 0.17) * 0.4) * open;
    col *= Look.y;
    col = col * (1.0 + col * 0.10) / (1.0 + col * 0.55);
    float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    col = pow(max(col, 0.0), vec3(0.80));
    // Far terrain fades into this colour, so the sky meets it at the horizon without a seam.
    float low = smoothstep(0.16, -0.015, d.y);
    fragColor = vec4(mix(col, Haze.rgb, low * low) + grain / 200.0, 1.0);
#else
    vec4 s = sky(d);
    // Below the horizon everything settles into the haze that the fog uses.
    s.rgb = mix(s.rgb, s.rgb * 0.55 + First.rgb * 0.02, smoothstep(0.0, -0.25, d.y));
    fragColor = vec4(sqrt(clamp(s.rgb, 0.0, 1.0)), clamp(s.a, 0.0, 1.0));
#endif
}
