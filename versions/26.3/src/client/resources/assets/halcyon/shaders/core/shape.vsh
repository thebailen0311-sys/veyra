#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec4 Color;
layout(location = 2) in vec2 UV0;
layout(location = 3) in ivec2 UV1;
layout(location = 4) in ivec2 UV2;

layout(location = 0) out vec2 at;
layout(location = 1) out vec4 tint;
layout(location = 2) flat out vec2 halfSize;
layout(location = 3) flat out float radius;
layout(location = 4) flat out float mode;
layout(location = 5) flat out vec2 mouse;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position.xy, 0.0, 1.0);
    at = UV0;
    tint = Color;
    halfSize = vec2(UV1) / 16.0;
    radius = float(UV2.x) / 16.0;
    mode = float(UV2.y) / 16.0;
    // The unused depth carries where the pointer is, seen from the middle of the box; 0 is nowhere.
    float spot = Position.z, row = floor(spot / 4096.0);
    mouse = spot < 0.5 ? vec2(-9999.0) : vec2(spot - row * 4096.0, row) - 2048.0;
}
