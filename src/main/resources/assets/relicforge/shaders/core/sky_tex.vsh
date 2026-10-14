#version 150

in vec3 Position;
in vec2 UV0;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform float SkyOverlay;

out vec2 texCoord0;
out vec4 vertexColor;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);
    // Over a pack's picture the sky sits on the far plane (rf360): pinned here rather than by gl_FragDepth, so the
    // depth test can drop pixels hidden behind the world before they are shaded.
    if (SkyOverlay > 0.5) gl_Position.z = gl_Position.w;

    texCoord0 = UV0;
    vertexColor = Color;
}
