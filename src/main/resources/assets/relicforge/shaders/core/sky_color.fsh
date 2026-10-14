#version 150

// Relicforge's indoor sky: vanilla position_color, plus a curve a shader pack's sky buffer can take (rf337).

in vec4 vertexColor;

uniform vec4 ColorModulator;
uniform float SkyGamma;
uniform float SkyGain;

out vec4 fragColor;

void main() {
    vec4 color = vertexColor;
    if (color.a == 0.0) {
        discard;
    }
    fragColor = color * ColorModulator;
    fragColor.rgb = pow(max(fragColor.rgb, vec3(0.0)), vec3(SkyGamma)) * SkyGain;
}
