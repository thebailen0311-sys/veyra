#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

// Every surface of the interface: one quad, its edge, its light and its shadow worked out per pixel.
// Mode 0 is a plain box, above it a border width, below it a shadow; 500 frosted glass, 1000 silk behind the
// menu, 1100 a panel lit by the pointer, 1200 a fill with light running through it, 1400 a letter or icon from the
// sheet, 1500 a colour as it comes.

uniform sampler2D Sampler0;
#ifdef GLASS
uniform sampler2D Sampler1;
#endif

layout(location = 5) flat in vec2 mouse;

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

// Black satin: folds that slide over each other. Only sines, so it costs less than the smoke it replaces.
float cloth(vec2 p, float t) {
    for (float i = 1.0; i < 4.0; i++) {
        p.x += 0.62 / i * cos(i * 1.7 * p.y + t * 0.9 + i);
        p.y += 0.55 / i * cos(i * 1.4 * p.x - t * 0.7 + i * 2.1);
    }
    return sin(p.x * 1.3 + p.y * 1.7);
}

// How much of the pointer's light reaches a place.
float shine(vec2 p, float reach) {
    if (mouse.x < -9000.0) return 0.0;
    vec2 to = p - mouse;
    return exp(-dot(to, to) / (reach * reach));
}

void main() {
    if (mode > 1350.0) {
        if (mode > 1450.0) fragColor = tint;
        else if (halfSize.x < 0.05) fragColor = textureLod(Sampler0, at, 0.0) * tint;
        else {
            // Out of focus, while something moves in or out.
            vec2 by = halfSize.x * 0.5 / vec2(textureSize(Sampler0, 0));
            float sum = 0.0, all = 0.0;
            for (int y = -2; y <= 2; y++) {
                for (int x = -2; x <= 2; x++) {
                    float w = exp(-0.35 * float(x * x + y * y));
                    sum += textureLod(Sampler0, at + vec2(x, y) * by, 0.0).a * w;
                    all += w;
                }
            }
            fragColor = vec4(tint.rgb, tint.a * sum / all);
        }
        if (fragColor.a == 0.0) discard;
        return;
    }
    vec2 q = abs(at) - halfSize + radius;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
    float px = max(length(vec2(dFdx(at.x), dFdy(at.x))), 1e-4);
    float time = GameTime * 1200.0;
    float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    if (mode > 950.0 && mode < 1050.0) {
        vec2 p = at / 150.0;
        float h = cloth(p, time * 0.22);
        // The slope of the cloth decides where it catches the light.
        vec2 slope = vec2(dFdx(h), dFdy(h)) / px * 95.0;
        vec3 n = normalize(vec3(-slope, 1.0));
        float key = pow(max(dot(n, normalize(vec3(0.45, 0.6, 0.62))), 0.0), 14.0), rim = pow(1.0 - n.z, 2.2);
        float near = shine(at, 170.0), far = 1.0 - 0.55 * smoothstep(0.35, 1.0, length(at / halfSize));
        vec3 lit = tint.rgb * (key * 0.34 + rim * 0.13 + near * (0.05 + key * 0.55 + rim * 0.22)) * far;
        fragColor = vec4(vec3(0.012, 0.012, 0.014) + lit + grain / 200.0, tint.a);
        return;
    }
    float a = clamp(0.5 - d / px, 0.0, 1.0);
#ifdef GLASS
    if (mode > 645.0 && mode < 755.0) {
        // Smoked: only the blurred world, darkened.
        a *= tint.a;
        if (a < 0.002) discard;
        vec3 back = texture(Sampler1, gl_FragCoord.xy / ScreenSize).rgb;
        fragColor = vec4(mix(back, vec3(0.016, 0.014, 0.017), (mode - 650.0) / 100.0) + grain / 255.0, a);
        return;
    }
    if (mode > 450.0 && mode < 645.0) {
        // Frosted: the blurred world behind it, darkened, bent a little at the rim and lit from above.
        a *= tint.a;
        if (a < 0.002) discard;
        float dark = (mode - 500.0) / 100.0, inner = smoothstep(0.0, 7.0, -d), noise = hash(gl_FragCoord.xy) - 0.5;
        vec2 away = normalize(at + 1e-3) * (1.0 - inner) * 0.006;
        vec3 back = texture(Sampler1, gl_FragCoord.xy / ScreenSize - vec2(away.x, -away.y)).rgb;
        float top = 1.0 - clamp((at.y + halfSize.y) / 26.0, 0.0, 1.0);
        float halo = shine(at, 85.0), edge = smoothstep(-1.6 - px, -0.4, d);
        vec3 pane = mix(back * 1.08 + 0.03, vec3(0.03), dark) + (1.0 - inner) * 0.045 + top * 0.022 + noise * 0.016;
        pane += tint.rgb * halo * (0.05 + edge * 0.65);
        fragColor = vec4(pane, a);
        return;
    }
#endif
    if (mode > 1150.0) {
        // Light runs through it from the left, a soft gloss sits on top.
        float band = pow(0.5 + 0.5 * sin((at.x - at.y * 0.8) * 0.045 - time * 1.7), 18.0), gloss = smoothstep(0.1, -1.0, at.y / halfSize.y);
        a *= tint.a;
        if (a < 0.002) discard;
        fragColor = vec4(tint.rgb * (0.94 + gloss * 0.10) + band * 0.20 + grain / 255.0, a);
        return;
    }
    if (mode > 1050.0) {
        // Matte black, a little lighter at the top, and a hairline that catches light.
        float up = (at.y + halfSize.y) / 26.0, halo = shine(at, 80.0), wide = shine(at, 190.0);
        float line = smoothstep(-0.9 - px, -0.5, d), bevel = exp(min(d, 0.0) * 0.55);
        vec3 body = vec3(0.041, 0.041, 0.045) + 0.022 * exp(-max(up, 0.0) * 1.1);
        body += line * mix(0.10, 0.035, clamp(at.y / halfSize.y * 0.5 + 0.5, 0.0, 1.0));
        body += tint.rgb * (halo * (0.045 + bevel * 0.16 + line * 0.75) + wide * line * 0.16);
        a *= tint.a;
        if (a < 0.002) discard;
        fragColor = vec4(body + grain / 220.0, a);
        return;
    }
    if (mode > 0.0) a *= clamp(0.5 + (d + mode) / px, 0.0, 1.0);
    if (mode < 0.0) {
        float t = clamp(1.0 + d / mode, 0.0, 1.0);
        a = t * t * clamp(0.5 + d / px, 0.0, 1.0);
    }
    a *= tint.a;
    if (a < 0.002) discard;
    // A touch of noise keeps long gradients from showing bands.
    fragColor = vec4(tint.rgb + grain / 255.0, a);
}
