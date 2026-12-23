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

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    at = UV0;
    tint = Color;
    halfSize = vec2(UV1) / 16.0;
    radius = float(UV2.x) / 16.0;
    mode = float(UV2.y) / 16.0;
}
