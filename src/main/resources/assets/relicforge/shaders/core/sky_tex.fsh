#version 150

// Relicforge's indoor sky under a shader pack (rf338). Oculus masks out a mod's own shaders while the pack draws the
// world, so the sky is drawn after the pack has finished, over the finished picture: its depth is pinned to the far
// plane (in the vertex shader since rf360, so hidden pixels are dropped before shading) so it only lands where
// nothing else was drawn (depth test LEQUAL), and, with Distant Horizons, not where an LOD was drawn either (DhDepth).
// Without a pack this is vanilla's shader with SkyOverlay 0.

uniform sampler2D Sampler0;
uniform sampler2D DhDepth;

uniform vec4 ColorModulator;
uniform float SkyGamma;
uniform float SkyGain;
uniform float SkyOverlay;
uniform float UseDh;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main() {
    vec4 color = texture(Sampler0, texCoord0) * vertexColor;
    if (color.a < 0.1) {
        discard;
    }
    if (UseDh > 0.5) {
        float lod = texelFetch(DhDepth, ivec2(gl_FragCoord.xy), 0).r;
        if (lod > 0.0 && lod < 1.0) discard;
    }
    fragColor = color * ColorModulator;
    fragColor.rgb = pow(max(fragColor.rgb, vec3(0.0)), vec3(SkyGamma)) * SkyGain;
}
