#version 330
#extension GL_ARB_separate_shader_objects : require

// Shader ESP. The game draws every marked entity as a flat silhouette; these passes turn that into light.

uniform sampler2D InSampler;
#ifdef COMPOSITE
uniform sampler2D BlurSampler;
#endif

layout(std140) uniform EspInfo {
    vec4 First;
    vec4 Second;
    vec4 Look;   // outline width, glow, fill, style
    vec4 Motion; // seconds, speed, bands, how ragged the edge is
    vec4 More;   // share of the original kept (hands only)
};

layout(location = 0) in vec2 texCoord;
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
    for (int i = 0; i < 5; i++) {
        v += a * noise(p);
        p = mat2(1.6, 1.2, -1.2, 1.6) * p + 3.1;
        a *= 0.5;
    }
    return v * 1.03;
}

void main() {
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
#ifndef COMPOSITE
#ifdef ACROSS
    vec2 dir = vec2(px.x, 0.0) * 2.0;
#else
    vec2 dir = vec2(0.0, px.y);
#endif
    float sum = 0.0, total = 0.0;
    for (int i = -4; i <= 4; i++) {
        float w = exp(-float(i * i) / 5.5);
        sum += texture(InSampler, texCoord + dir * float(i) * 3.0).a * w;
        total += w;
    }
    fragColor = vec4(sum / total);
#else
    float body = texture(InSampler, texCoord).a, blur = texture(BlurSampler, texCoord).a;
    if (body < 0.004 && blur < 0.004) discard;
    float line = 0.0;
    // Deep inside a body there is no edge to look for.
    if (body < 1.0 && Look.x >= 0.01) {
    vec2 grid = vec2(texCoord.x * px.y / px.x, texCoord.y);
    // Sparks: the outline reaches further where two drifting noises agree.
    float spark = Motion.w <= 0.0 ? 0.0 : noise(grid * 34.0 + vec2(Motion.x * 1.7, -Motion.x * 2.3)) * noise(grid * 90.0 - vec2(Motion.x * 2.9, Motion.x * 1.1));
    float reach = Look.x * (1.0 + Motion.w * (spark * 14.0 - 1.2));
    float grown = 0.0;
    for (int i = 0; i < 12; i++) {
        float a = float(i) * 0.5235988;
        vec2 o = vec2(cos(a), sin(a)) * px * max(reach, 0.0);
        grown = max(grown, max(texture(InSampler, texCoord + o).a, texture(InSampler, texCoord + o * 0.5).a));
    }
    line = clamp(grown - body, 0.0, 1.0);
    }
    float aspect = px.y / px.x;
    vec2 p = vec2(texCoord.x * aspect, texCoord.y);
    float t = 0.5 + 0.5 * sin((p.x * 0.6 + p.y) * Motion.z * 6.2831853 - Motion.x * Motion.y);
    vec4 tint = mix(First, Second, t);
    float fill = Look.z, white = 0.35;
    vec3 pick = tint.rgb;
    if (body <= 0.0) {
        // Outside there is only outline and glow; the fill would be multiplied by nothing.
    } else if (Look.w > 5.5) {
        // Crystal: flat facets, each catching the light at its own moment, with bright cuts between them.
        vec2 q = p * 16.0, cell = floor(q), at = fract(q);
        float near = 9.0, next = 9.0, id = 0.0;
        for (int y = -1; y <= 1; y++) {
            for (int x = -1; x <= 1; x++) {
                vec2 c = vec2(x, y), o = c + 0.5 + 0.42 * sin(Motion.x * 0.25 + 6.283 * vec2(hash(cell + c), hash(cell + c + 17.3))) - at;
                float d = dot(o, o);
                if (d < near) { next = near; near = d; id = hash(cell + c + 3.7); }
                else next = min(next, d);
            }
        }
        float cut = 1.0 - smoothstep(0.0, 0.10, sqrt(next) - sqrt(near)), flash = pow(0.5 + 0.5 * sin(Motion.x * 1.3 + id * 40.0), 6.0);
        pick = mix(First.rgb, Second.rgb, id) * (0.35 + 0.65 * id) + vec3(cut * 0.55 + flash * 0.5);
        white = 0.0;
        fill *= 1.5;
    } else if (Look.w > 4.5) {
        // Plasma: thin bright strands where slow waves cross.
        vec2 q = p * 9.0;
        float a = noise(q + vec2(Motion.x * 0.5, 0.0)), b = noise(q * 1.7 + 7.0 - vec2(0.0, Motion.x * 0.7));
        float strand = 0.045 / (abs(sin((a * 2.0 + b) * 5.0 + Motion.x * 1.1)) + 0.05) + 0.03 / (abs(sin((b * 2.4 - a) * 6.0 - Motion.x * 0.8)) + 0.05);
        pick = mix(First.rgb, Second.rgb, a) * (0.25 + strand) + vec3(pow(clamp(strand, 0.0, 1.0), 3.0) * 0.7);
        white = 0.0;
        fill *= 1.5;
    } else if (Look.w > 3.5) {
        // Liquid metal: a slowly folding surface that mirrors a bright sky and a dark ground.
        vec2 q = p * 6.0 + vec2(Motion.x * 0.10, Motion.x * 0.16), e = vec2(0.06, 0.0);
        q += 0.9 * vec2(noise(q * 0.8 + Motion.x * 0.12), noise(q * 0.8 + 9.1));
        float h = noise(q) + 0.4 * noise(q * 2.3);
        vec2 slope = vec2(noise(q + e.xy) + 0.4 * noise((q + e.xy) * 2.3) - h, noise(q + e.yx) + 0.4 * noise((q + e.yx) * 2.3) - h) / e.x;
        vec3 n = normalize(vec3(-slope * 0.9, 1.0));
        float sky = n.y * 0.5 + 0.5, band = smoothstep(0.42, 0.52, sky) * (1.0 - 0.55 * smoothstep(0.55, 0.80, sky)) + 0.10;
        float spec = pow(max(dot(n, normalize(vec3(0.35, 0.65, 0.65))), 0.0), 40.0);
        pick = mix(tint.rgb, vec3(1.0), 0.25) * band + vec3(spec);
        white = 0.0;
        fill *= 1.6;
    } else if (Look.w > 2.5) {
        // Smoke rising through the body.
        // Folded wisps: noise bent by slower noise, drifting upward.
        vec2 s = p * 7.0 + vec2(0.0, Motion.x * 0.35), bend = vec2(wisp(s + Motion.x * 0.11), wisp(s + vec2(5.2, 1.3) - Motion.x * 0.08));
        float n = wisp(s + bend * 2.6);
        fill *= 0.12 + 1.7 * smoothstep(0.30, 0.78, n) + 0.9 * pow(max(0.0, 1.0 - abs(n - 0.5) * 9.0), 3.0);
    } else if (Look.w > 1.5) {
        fill *= 0.35 + 0.9 * smoothstep(0.35, 0.5, abs(fract(p.y * 70.0 + Motion.x * 0.7) - 0.5));
    } else if (Look.w > 0.5) {
        // Bright at the rim, clear in the middle.
        fill *= clamp(1.9 - blur * 2.0, 0.0, 1.6);
    }
    // A tight bright rim that falls off into a wide soft halo.
    float glow = (blur * blur * 2.2 + blur * 0.85) * (1.0 - body) * Look.y;
    vec3 hot = mix(tint.rgb, vec3(1.0), clamp(line * 0.75 + blur * (1.0 - body) * 0.35, 0.0, 1.0));
#ifdef HANDS
    vec4 own = texture(InSampler, texCoord);
    float f = clamp(fill, 0.0, 1.0) * body * tint.a, rim = clamp(1.6 - blur * 1.7, 0.0, 1.0) * body * 0.6 * tint.a;
    vec3 lit = own.rgb * More.x + mix(pick, vec3(1.0), f * white) * f + mix(tint.rgb, vec3(1.0), f * 0.35) * rim * step(0.02, Look.y);
    float outer = clamp(line + glow * (1.0 - line), 0.0, 1.0) * tint.a * (1.0 - body);
    fragColor = vec4(lit + hot * outer, clamp(max(body * max(More.x, f), outer), 0.0, 1.0));
#else
    float a = clamp(line + body * fill + glow * (1.0 - line), 0.0, 1.0) * tint.a;
    fragColor = vec4(mix(hot, pick, clamp(body * step(white, 0.1), 0.0, 1.0)) * a, a);
#endif
#endif
}
