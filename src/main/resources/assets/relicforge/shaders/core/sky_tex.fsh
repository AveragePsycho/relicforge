#version 150

// Relicforge's indoor sky: vanilla position_tex_color, plus a curve a shader pack's sky buffer can take (rf337).

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float SkyGamma;
uniform float SkyGain;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    if (color.a < 0.1) {
        discard;
    }
    fragColor = color * ColorModulator;
    fragColor.rgb = pow(max(fragColor.rgb, vec3(0.0)), vec3(SkyGamma)) * SkyGain;
}
