#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;

out vec2 at;
out vec4 tint;
flat out vec2 halfSize;
flat out float radius;
flat out float mode;
flat out vec2 mouse;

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
