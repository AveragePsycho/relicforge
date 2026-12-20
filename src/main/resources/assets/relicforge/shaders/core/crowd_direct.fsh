#version 150

// Round 7c, the crowd's Direct path: rendertype_entity_cutout_no_cull's fragment with the crowd's dither cutout
// (R4, as assets/relicforge/flywheel/cutout/crowd_dither.glsl): above 0.97 drawn whole; 0.5..0.95 the "in" mask keeps
// the pixels whose 4x4 Bayer value is below (a - 0.5) / 0.45; 0.06..0.46 the "out" mask keeps those at or above
// (a - 0.06) / 0.4; below 0.04 dropped. Two tiers of one body changing detail together cover every pixel once.

#moj_import <fog.glsl>

uniform sampler2D Sampler0;

uniform vec4 ColorModulator;
uniform float FogStart;
uniform float FogEnd;
uniform vec4 FogColor;

in float vertexDistance;
in vec4 vertexColor;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;
in float maskAlpha;

out vec4 fragColor;

const float BAYER[16] = float[16](0.0, 8.0, 2.0, 10.0, 12.0, 4.0, 14.0, 6.0, 3.0, 11.0, 1.0, 9.0, 15.0, 7.0, 13.0, 5.0);

void main() {
    vec4 color = texture(Sampler0, texCoord0);
    if (color.a < 0.1) {
        discard;
    }
    float a = maskAlpha;
    if (a < 0.04) {
        discard;
    }
    if (a <= 0.97) {
        ivec2 q = ivec2(gl_FragCoord.xy) & 3;
        float d = (BAYER[q.y * 4 + q.x] + 0.5) / 16.0;
        if (a >= 0.48 ? d >= (a - 0.5) / 0.45 : d < (a - 0.06) / 0.4) {
            discard;
        }
    }
    color *= vertexColor * ColorModulator;
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    fragColor = linear_fog(vec4(color.rgb, 1.0), vertexDistance, FogStart, FogEnd, FogColor);
}
