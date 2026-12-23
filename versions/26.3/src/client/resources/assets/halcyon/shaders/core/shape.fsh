#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// Every box, border and shadow of the interface: one quad, its edge worked out per pixel.

#ifdef GLASS
uniform sampler2D Sampler0;
#endif


layout(location = 0) in vec2 at;
layout(location = 1) in vec4 tint;
layout(location = 2) flat in vec2 halfSize;
layout(location = 3) flat in float radius;
layout(location = 4) flat in float mode;

layout(location = 0) out vec4 fragColor;

float hash(vec2 p) {
    vec3 q = fract(vec3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float hills(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1, 0)), f.x), mix(hash(i + vec2(0, 1)), hash(i + vec2(1, 1)), f.x), f.y);
}

// Layers of noise that push each other around: wisps curl, thin out and form again.
float vapor(vec2 p) {
    float t = GameTime * 1200.0;
    vec2 push = vec2(hills(p * 0.9 + vec2(t * 0.05, t * 0.07)) + 0.5 * hills(p * 2.0 + vec2(-t * 0.08, t * 0.09)), hills(p * 0.9 + vec2(31.0 - t * 0.06, 17.0 + t * 0.05)) + 0.5 * hills(p * 2.0 + vec2(9.0 + t * 0.07, t * 0.1))) - 0.75;
    vec2 q = p + push * 1.1 + vec2(0.0, t * 0.09);
    float v = 0.5 * hills(q * 1.1) + 0.28 * hills(q * 2.3 + vec2(t * 0.05, 7.0)) + 0.15 * hills(q * 4.7 - vec2(t * 0.07, 3.0)) + 0.07 * hills(q * 9.5 + vec2(5.0, t * 0.12));
    return smoothstep(0.32, 0.80, v);
}

void main() {
    vec2 q = abs(at) - halfSize + radius;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float px = max(length(vec2(dFdx(at.x), dFdy(at.x))), 1e-4);
    float a = clamp(0.5 - d / px, 0.0, 1.0);
#ifdef GLASS
    // Frosted: the blurred world behind it, darkened, bent a little at the rim and lit from above.
    a *= tint.a;
    if (a < 0.002) discard;
    float dark = (mode - 500.0) / 100.0, inner = smoothstep(0.0, 7.0, -d), noise = hash(gl_FragCoord.xy) - 0.5;
    vec2 away = normalize(at + 1e-3) * (1.0 - inner) * 0.006;
    vec3 back = texture(Sampler0, gl_FragCoord.xy / ScreenSize - vec2(away.x, -away.y)).rgb;
    float top = 1.0 - clamp((at.y + halfSize.y) / 26.0, 0.0, 1.0);
    fragColor = vec4(mix(back * 1.08 + 0.03, tint.rgb, dark) + (1.0 - inner) * 0.045 + top * 0.022 + noise * 0.016, a);
    return;
#endif
    if (mode > 900.0) a *= vapor((at + halfSize) / 190.0);
    else if (mode > 0.0) a *= clamp(0.5 + (d + mode) / px, 0.0, 1.0);
    if (mode < 0.0) {
        float t = clamp(1.0 + d / mode, 0.0, 1.0);
        a = t * t * clamp(0.5 + d / px, 0.0, 1.0);
    }
    a *= tint.a;
    if (a < 0.002) discard;
    // A touch of noise keeps long gradients from showing bands.
    float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    fragColor = vec4(tint.rgb + grain / 255.0, a);
}
