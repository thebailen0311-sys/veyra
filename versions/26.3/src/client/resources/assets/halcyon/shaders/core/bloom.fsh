#version 330
#extension GL_ARB_separate_shader_objects : require

// Light that behaves like light: the bright shapes are spread over many scales and added back, and what
// they shine on is lit according to its distance and the way it faces.

uniform sampler2D InSampler;
#ifdef ADD
uniform sampler2D BlurSampler;
#endif

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

#ifdef LIGHTS
layout(std140) uniform LightInfo {
    mat4 Inverse;
    vec4 Count;
    vec4 Place[24]; // position from the eye, reach
    vec4 Shine[24]; // colour, power
};

vec3 place(vec2 uv) {
    vec4 p = Inverse * vec4(uv * 2.0 - 1.0, texture(InSampler, uv).r, 1.0);
    return p.xyz / p.w;
}

void main() {
    if (texture(InSampler, texCoord).r < 0.000001) discard;
    vec2 px = 1.0 / vec2(textureSize(InSampler, 0));
    vec3 p = place(texCoord);
    // Most of the screen is out of every light's reach; those pixels stop here.
    bool any = false;
    for (int i = 0; i < int(Count.x) && !any; i++) {
        vec3 to = Place[i].xyz - p;
        any = dot(to, to) < Place[i].w * Place[i].w;
    }
    if (!any) discard;
    // The nearer neighbour on each axis keeps normals clean along silhouettes.
    vec3 r = place(texCoord + vec2(px.x, 0.0)) - p, l = p - place(texCoord - vec2(px.x, 0.0));
    vec3 u = place(texCoord + vec2(0.0, px.y)) - p, d = p - place(texCoord - vec2(0.0, px.y));
    vec3 n = normalize(cross(dot(r, r) < dot(l, l) ? r : l, dot(u, u) < dot(d, d) ? u : d));
    if (dot(n, p) > 0.0) n = -n;
    vec3 sum = vec3(0.0);
    for (int i = 0; i < int(Count.x); i++) {
        vec3 to = Place[i].xyz - p;
        float far = length(to), reach = Place[i].w;
        if (far > reach) continue;
        // Inverse square, eased to nothing at the end of its reach.
        float edge = 1.0 - pow(far / reach, 4.0), fall = edge * edge / (1.0 + far * far * 0.9);
        float face = max(dot(n, to / max(far, 1e-3)) * 0.85 + 0.15, 0.0);
        sum += Shine[i].rgb * Shine[i].a * fall * face;
    }
    // Rolls off like film, so stacked lights keep their colour.
    float most = max(sum.r, max(sum.g, sum.b));
    sum *= 1.0 / (1.0 + most * 0.45);
    if (dot(sum, vec3(1.0)) < 0.004) discard;
    fragColor = vec4(sum, 0.0);
}
#else
void main() {
    vec2 h = 0.5 / vec2(textureSize(InSampler, 0));
#ifdef ADD
    vec4 own = texture(BlurSampler, texCoord);
    // Last step covers the whole screen: four reads between pixels do what eight did.
    vec4 c = (texture(InSampler, texCoord + h) + texture(InSampler, texCoord - h) + texture(InSampler, texCoord + vec2(h.x, -h.y)) + texture(InSampler, texCoord + vec2(-h.x, h.y))) * 3.0;
    if (dot(c.rgb, vec3(1.0)) + own.a + own.r + own.g + own.b < 0.01) discard;
#elif defined(DOWN)
    vec4 c = texture(InSampler, texCoord) * 4.0;
    c += texture(InSampler, texCoord - h * 2.0) + texture(InSampler, texCoord + h * 2.0);
    c += texture(InSampler, texCoord + vec2(h.x, -h.y) * 2.0) + texture(InSampler, texCoord - vec2(h.x, -h.y) * 2.0);
    fragColor = c / 8.0;
    return;
#else
    vec4 c = texture(InSampler, texCoord + vec2(-h.x * 2.0, 0.0)) + texture(InSampler, texCoord + vec2(h.x * 2.0, 0.0));
    c += texture(InSampler, texCoord + vec2(0.0, h.y * 2.0)) + texture(InSampler, texCoord - vec2(0.0, h.y * 2.0));
    c += (texture(InSampler, texCoord + h) + texture(InSampler, texCoord - h)) * 2.0;
    c += (texture(InSampler, texCoord + vec2(h.x, -h.y)) + texture(InSampler, texCoord + vec2(-h.x, h.y))) * 2.0;
#endif
#ifndef DOWN
    float grain = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
    vec3 lit = c.rgb / 12.0 * GAIN;
    lit *= 1.0 / (1.0 + max(lit.r, max(lit.g, lit.b)) * 0.55);
#ifdef ADD
    fragColor = vec4(own.rgb + max(lit + grain / 255.0, 0.0), own.a);
#else
    fragColor = vec4(max(lit + grain / 255.0, 0.0), 0.0);
#endif
#endif
}
#endif
