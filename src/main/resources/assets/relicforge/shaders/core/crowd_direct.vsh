#version 150

// Round 7c, the crowd's Direct path (client/crowd/direct): one vertex buffer of every body model, one draw for the
// whole crowd. A vertex carries its part (Tag, low 5 bits; 32 a stump box, 64 mould, 128 a face decal); Row picks its
// body's row in Bodies (core.crowd.gpu.DirectPack): 36 palette rows (part matrices, camera-relative, blocks), then
// (fold point, lift), (hidden, stumps, dither mask), (light, overlay). The rest is rendertype_entity_cutout_no_cull's:
// ViewMat is the camera's rotation the batched path bakes into its vertices; ModelViewMat and fog are as vanilla's.

#moj_import <light.glsl>
#moj_import <fog.glsl>

in vec3 Position;
in vec2 UV0;
in vec4 Color;
in vec3 Normal;
in uint Tag;
in uint Row;

uniform samplerBuffer Bodies;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

uniform mat4 ModelViewMat;
uniform mat4 ViewMat;
uniform mat4 ProjMat;
uniform int FogShape;

uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;

out float vertexDistance;
out vec4 vertexColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;
out float maskAlpha;

void main() {
    int base = int(Row) * 39;
    int tag = int(Tag);
    int part = tag & 31;
    vec4 fold = texelFetch(Bodies, base + 36);
    vec4 masks = texelFetch(Bodies, base + 37);
    vec4 lo = texelFetch(Bodies, base + 38);
    int bit = 1 << part;
    bool show = (tag & 32) != 0 ? (int(masks.y) & bit) != 0 : (int(masks.x) & bit) == 0;
    vec4 r0 = texelFetch(Bodies, base + part * 3);
    vec4 r1 = texelFetch(Bodies, base + part * 3 + 1);
    vec4 r2 = texelFetch(Bodies, base + part * 3 + 2);
    vec4 p = vec4(Position, 1.0);
    // Mould and face decals sit lifted off their face in the mesh, enough for the far range; close by they come back
    // in toward it by the body's lift scale (core.bake.BodyBaker.liftBack).
    if ((tag & 64) != 0) {
        float lift = (tag & 128) != 0 ? 0.25 : 0.15;
        p.xyz -= Normal * (lift * (1.0 - fold.w));
    }
    // A part that isn't drawn folds into one point: its triangles have no area.
    vec3 pos = show ? vec3(dot(r0, p), dot(r1, p), dot(r2, p)) : fold.xyz;
    vec3 n = vec3(dot(r0.xyz, Normal), dot(r1.xyz, Normal), dot(r2.xyz, Normal));

    gl_Position = ProjMat * ModelViewMat * ViewMat * vec4(pos, 1.0);
    vertexDistance = fog_distance(ModelViewMat, pos, FogShape);
    vec3 viewNormal = normalize(mat3(ViewMat) * n);
    vertexColor = minecraft_mix_light(Light0_Direction, Light1_Direction, viewNormal, vec4(Color.rgb, 1.0));
    // Glow quads (colour alpha 0) take full light; the rest the body's.
    ivec2 light = Color.a < 0.5 ? ivec2(240, 240) : ivec2(lo.xy);
    lightMapColor = texelFetch(Sampler2, light / 16, 0);
    overlayColor = texelFetch(Sampler1, ivec2(lo.zw), 0);
    texCoord0 = UV0;
    maskAlpha = masks.z;
}
